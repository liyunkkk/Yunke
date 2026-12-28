package io.github.mangi.eta.ui

import android.app.ActivityManager
import android.content.Intent
import android.os.Parcelable
import android.os.Trace
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.mcp.server.EtaMcpServerHost
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.AgentAppRoot
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.AppIconManager
import io.github.mangi.eta.ui.app.PredictiveBackController
import io.github.mangi.eta.ui.screens.mcp.McpHostTouchGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var assistantConversationKey by mutableStateOf<String?>(null)
    private var archivedConversationRequest by mutableStateOf<ArchivedConversationLaunchRequest?>(null)
    private var openScheduledTaskId by mutableStateOf<String?>(null)
    private var openMcpServerHost by mutableStateOf(false)
    private var inboundShareUris by mutableStateOf<List<String>>(emptyList())
    private var appliedPredictiveBackEnabled = true
    private var refreshRateWindowResumed = false
    private var previousPreferredRefreshRate: Float? = null
    private var requestedPreferredRefreshRate: Float? = null
    private val refreshRateRequest = Runnable { applyPreferredRefreshRate() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        @Suppress("DEPRECATION")
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED,
        )
        updateAssistantHandoff(intent)
        consumeShareIntent(intent)
        lifecycleScope.launch {
            val initialAppearance = AppearanceSettingsRepository.settings()
            appliedPredictiveBackEnabled = initialAppearance.predictiveBackEnabled
            setContent {
                val appearance by AppearanceSettingsRepository.settingsFlow()
                    .collectAsState(initial = initialAppearance)

                LaunchedEffect(appearance.predictiveBackEnabled) {
                    val enabled = appearance.predictiveBackEnabled
                    if (enabled != appliedPredictiveBackEnabled &&
                        PredictiveBackController.apply(applicationInfo, enabled)
                    ) {
                        appliedPredictiveBackEnabled = enabled
                        recreateWithoutTransition()
                    }
                }

                LaunchedEffect(appearance.appIcon) {
                    runCatching {
                        val launcherIcon = AppIconManager.currentIcon(this@MainActivity)
                        if (launcherIcon != appearance.appIcon) {
                            AppearanceSettingsRepository.update { current ->
                                if (current.appIcon == appearance.appIcon) {
                                    current.copy(appIcon = launcherIcon)
                                } else {
                                    current
                                }
                            }
                        }
                        val taskDesc = ActivityManager.TaskDescription.Builder()
                            .setLabel(getString(R.string.app_name))
                            .setIcon(AppIconManager.mipmapRes(launcherIcon))
                            .build()
                        setTaskDescription(taskDesc)
                    }
                }

                AgentAppTheme(
                    appearance = appearance,
                    applyInterfaceScale = true,
                    provideGlassHost = true,
                    onResolvedDarkModeChange = ::updateSystemBars,
                ) {
                    AgentAppRoot(
                        assistantConversationKey = assistantConversationKey,
                        requestedScheduledTaskId = openScheduledTaskId,
                        onScheduledTaskOpened = { openScheduledTaskId = null },
                        openMcpServerHost = openMcpServerHost,
                        onMcpServerHostOpened = { openMcpServerHost = false },
                        archivedConversationRequest = archivedConversationRequest,
                        onArchivedConversationOpened = { archivedConversationRequest = null },
                        inboundShareUris = inboundShareUris,
                        onAssistantConversationOpened = { opened ->
                            assistantConversationKey = null
                            if (opened) {
                                EtaAssistantOverlayService.notifyHandoffReady(this@MainActivity)
                            }
                        },
                        onInboundShareConsumed = { inboundShareUris = emptyList() },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 已启用的本地 MCP 服务在进程重建后于前台恢复；前台服务不能从后台启动
        lifecycleScope.launch(Dispatchers.IO) {
            EtaMcpServerHost.applySettings(applicationContext)
        }
        refreshRateWindowResumed = true
        applyPreferredRefreshRate()
        // Retry when the decor is attached; never leave a request queued after pause.
        window.decorView.post(refreshRateRequest)
        isForeground = true
    }

    override fun onPause() {
        isForeground = false
        refreshRateWindowResumed = false
        window.decorView.removeCallbacks(refreshRateRequest)
        val previous = previousPreferredRefreshRate
        if (previous != null && window.attributes.preferredRefreshRate == requestedPreferredRefreshRate) {
            val attributes = window.attributes
            attributes.preferredRefreshRate = previous
            window.attributes = attributes
        }
        previousPreferredRefreshRate = null
        requestedPreferredRefreshRate = null
        super.onPause()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean =
        McpHostTouchGuard.blocks(ev) || super.dispatchTouchEvent(ev)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateAssistantHandoff(intent)
        consumeShareIntent(intent)
    }

    private fun applyPreferredRefreshRate() {
        if (!refreshRateWindowResumed || isFinishing || isDestroyed) return
        val preferredRefreshRate = highestSupportedRefreshRate(
            window.decorView.display?.supportedModes
                ?.map { mode -> mode.refreshRate }
                .orEmpty(),
        )
        if (preferredRefreshRate <= 0f) return

        val attributes = window.attributes
        if (attributes.preferredRefreshRate == preferredRefreshRate) return
        if (previousPreferredRefreshRate == null) {
            previousPreferredRefreshRate = attributes.preferredRefreshRate
        }
        requestedPreferredRefreshRate = preferredRefreshRate
        Trace.beginSection("Eta.refresh.request hz=$preferredRefreshRate")
        try {
            attributes.preferredRefreshRate = preferredRefreshRate
            window.attributes = attributes
        } finally {
            Trace.endSection()
        }
    }

    private fun consumeShareIntent(intent: Intent?) {
        val uris = inboundUris(intent)
        if (uris.isEmpty()) return
        uris.forEach { uri ->
            val flags = intent?.flags ?: 0
            if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
        }
        inboundShareUris = uris.map { it.toString() }
        intent?.removeExtra(Intent.EXTRA_STREAM)
        intent?.data = null
    }

    private fun inboundUris(intent: Intent?): List<android.net.Uri> {
        if (intent == null) return emptyList()
        val fromStream = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.shareUriExtra())
            Intent.ACTION_SEND_MULTIPLE -> intent.shareUriListExtra()
            else -> emptyList()
        }
        val fromData = intent.data?.takeIf {
            intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEND
        }
        return (fromStream + listOfNotNull(fromData)).distinct()
    }

    private fun Intent.shareUriExtra(): android.net.Uri? {
        return if (android.os.Build.VERSION.SDK_INT >= 33) {
            getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(Intent.EXTRA_STREAM) as? android.net.Uri
        }
    }

    @Suppress("DEPRECATION")
    private fun Intent.shareUriListExtra(): List<android.net.Uri> {
        val values: ArrayList<out Parcelable>? = if (android.os.Build.VERSION.SDK_INT >= 33) {
            getParcelableArrayListExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        } else {
            getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM)
        }
        return values.orEmpty().mapNotNull { it as? android.net.Uri }
    }

    private fun updateAssistantHandoff(intent: Intent?) {
        when (intent?.action) {
            EtaAssistantOverlayService.ACTION_OPEN_CONVERSATION -> {
                assistantConversationKey = intent.getStringExtra(
                    EtaAssistantOverlayService.EXTRA_CONVERSATION_KEY,
                )?.takeIf(String::isNotBlank)
            }
            ACTION_OPEN_ARCHIVED_CONVERSATION -> {
                archivedConversationRequest = MainActivityLaunchRequests.parseArchivedConversationRequest(intent)
                intent.action = null
            }
            ACTION_OPEN_SCHEDULED_TASK_DETAIL -> {
                openScheduledTaskId = MainActivityLaunchRequests.parseScheduledTaskDetailId(intent)
                intent.action = null
            }
            ACTION_OPEN_MCP_SERVER_HOST -> {
                openMcpServerHost = MainActivityLaunchRequests.parseMcpServerHostRequest(intent)
                intent.action = null
            }
        }
    }

    private fun updateSystemBars(isDark: Boolean) {
        val style = if (isDark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                scrim = android.graphics.Color.TRANSPARENT,
                darkScrim = android.graphics.Color.TRANSPARENT,
            )
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        window.decorView.post {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }


    @Suppress("DEPRECATION")
    private fun recreateWithoutTransition() {
        overridePendingTransition(0, 0)
        recreate()
        overridePendingTransition(0, 0)
    }

    companion object {
        @Volatile
        var isForeground = false
            private set

        internal val isInForeground: Boolean
            get() = isForeground

        const val ACTION_OPEN_ARCHIVED_CONVERSATION = "io.github.mangi.eta.action.OPEN_ARCHIVED_CONVERSATION"
        const val EXTRA_HANDOFF_SOURCE = "io.github.mangi.eta.extra.HANDOFF_SOURCE"
        const val EXTRA_CONVERSATION_KEY = "io.github.mangi.eta.extra.CONVERSATION_KEY"
        const val ACTION_OPEN_SCHEDULED_TASK_DETAIL = "io.github.mangi.eta.action.OPEN_SCHEDULED_TASK_DETAIL"
        const val ACTION_OPEN_MCP_SERVER_HOST = "io.github.mangi.eta.action.OPEN_MCP_SERVER_HOST"
        const val EXTRA_SCHEDULED_TASK_ID = "io.github.mangi.eta.extra.SCHEDULED_TASK_ID"
    }
}

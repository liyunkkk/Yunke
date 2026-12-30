package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.toDomain
import io.github.mangi.eta.data.db.toEntity
import io.github.mangi.eta.data.model.McpAuthorizationType
import io.github.mangi.eta.data.model.McpOAuthCredential
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.model.withToolSelection
import io.github.mangi.eta.data.model.withDiscoveredTools
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal object McpServerRepository {
    @Volatile
    private lateinit var applicationContext: Context

    fun init(context: Context) {
        if (!::applicationContext.isInitialized) {
            applicationContext = context.applicationContext
        }
    }

    fun serversFlow(): Flow<List<McpServerSetting>> = dao().serversFlow().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun servers(): List<McpServerSetting> = dao().servers().map { it.toDomain() }

    suspend fun enabledServers(): List<McpServerSetting> = servers().filter(McpServerSetting::enabled)

    suspend fun serverById(id: String): McpServerSetting? = dao().serverById(id)?.toDomain()

    suspend fun add(
        server: McpServerSetting,
        bearerToken: String = "",
        oauthCredential: McpOAuthCredential? = null,
    ): McpServerSetting {
        val added = server.copy(
            id = server.id.ifBlank { UUID.randomUUID().toString() },
            sortOrder = (servers().maxOfOrNull { it.sortOrder } ?: -1) + 1,
        )
        val secretStore = secrets()
        updateSecret(secretStore, added, bearerToken, oauthCredential)
        try {
            dao().insert(added.toEntity())
        } catch (failure: Throwable) {
            runCatching { secretStore.clear(added.id) }
            throw failure
        }
        return added
    }

    suspend fun update(
        server: McpServerSetting,
        bearerToken: String? = null,
        oauthCredential: McpOAuthCredential? = null,
    ) {
        val previous = requireNotNull(serverById(server.id)) {
            AppStrings.get(R.string.repo_err_mcp_server_not_found, "MCP 服务器不存在")
        }
        val authModeChanged = previous.authorizationType != server.authorizationType
        val changesSecret = bearerToken != null || oauthCredential != null || authModeChanged
        val secretStore = if (changesSecret) secrets() else null
        val previousToken = secretStore?.bearerToken(server.id)
        val previousOAuth = secretStore?.oauthCredential(server.id)
        val updated = if (changesSecret) {
            server.copy(lastProtocolVersion = null, toolsExpireAt = null)
        } else {
            server
        }
        if (changesSecret && secretStore != null) {
            updateSecret(secretStore, updated, bearerToken.orEmpty(), oauthCredential)
        }
        try {
            require(dao().update(updated.toEntity()) == 1) { "MCP 服务器不存在" }
        } catch (failure: Throwable) {
            if (changesSecret && secretStore != null) runCatching {
                restoreSecrets(secretStore, previous.id, previousToken, previousOAuth)
            }
            throw failure
        }
    }

    private val switchMutex = Mutex()

    suspend fun setServerEnabled(serverId: String, enabled: Boolean) = switchMutex.withLock {
        val server = requireNotNull(serverById(serverId)) { "MCP 服务器不存在" }
        update(server.copy(enabled = enabled))
    }

    suspend fun setToolEnabled(serverId: String, toolName: String, enabled: Boolean) =
        setToolsEnabled(serverId, listOf(toolName), enabled)

    suspend fun setToolsEnabled(serverId: String, toolNames: Collection<String>, enabled: Boolean) = switchMutex.withLock {
        val server = requireNotNull(serverById(serverId)) { "MCP 服务器不存在" }
        update(server.withToolSelection(toolNames, enabled))
    }

    suspend fun updateDiscoveredTools(discovered: McpServerSetting): McpServerSetting = switchMutex.withLock {
        val current = requireNotNull(serverById(discovered.id)) { "MCP 服务器不存在" }
        val merged = current.withDiscoveredTools(discovered)
        update(merged)
        merged
    }

    suspend fun delete(serverId: String) {
        val previous = requireNotNull(serverById(serverId)) { "MCP 服务器不存在" }
        val secretStore = secrets()
        val previousToken = secretStore.bearerToken(serverId)
        val previousOAuth = secretStore.oauthCredential(serverId)
        secretStore.clear(serverId)
        try {
            require(dao().delete(serverId) == 1) { "MCP 服务器不存在" }
        } catch (failure: Throwable) {
            runCatching { restoreSecrets(secretStore, previous.id, previousToken, previousOAuth) }
            throw failure
        }
    }

    fun bearerToken(serverId: String): String? = secrets().bearerToken(serverId)

    fun oauthCredential(serverId: String): McpOAuthCredential? = secrets().oauthCredential(serverId)

    fun saveOAuthCredential(serverId: String, credential: McpOAuthCredential) {
        secrets().setOAuthCredential(serverId, credential)
    }

    fun clearOAuthCredential(serverId: String) {
        secrets().clearOAuthCredential(serverId)
    }

    private fun updateSecret(
        secretStore: McpSecretStore,
        server: McpServerSetting,
        bearerToken: String,
        oauthCredential: McpOAuthCredential?,
    ) {
        when (server.authorizationType) {
            McpAuthorizationType.BEARER -> {
                secretStore.clearOAuthCredential(server.id)
                secretStore.setBearerToken(server.id, bearerToken)
            }
            McpAuthorizationType.OAUTH -> {
                secretStore.clearBearerToken(server.id)
                if (oauthCredential != null) {
                    secretStore.setOAuthCredential(server.id, oauthCredential)
                }
            }
            else -> secretStore.clear(server.id)
        }
    }

    private fun restoreSecrets(
        secretStore: McpSecretStore,
        serverId: String,
        previousToken: String?,
        previousOAuth: McpOAuthCredential?,
    ) {
        secretStore.clear(serverId)
        if (!previousToken.isNullOrBlank()) secretStore.setBearerToken(serverId, previousToken)
        if (previousOAuth != null) secretStore.setOAuthCredential(serverId, previousOAuth)
    }

    private fun dao() = EtaDatabase.get(context()).mcpServerDao()

    private fun secrets() = McpSecretStore(context())

    private fun context(): Context {
        check(::applicationContext.isInitialized) {
            "McpServerRepository.init(context) must be called in Application.onCreate()"
        }
        return applicationContext
    }
}

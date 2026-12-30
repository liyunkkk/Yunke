package io.github.mangi.eta.ui

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MainActivityLaunchRequestsTest {
    @Test
    fun mcpServerHostRequestOnlyMatchesItsAction() {
        assertTrue(
            MainActivityLaunchRequests.parseMcpServerHostRequest(
                Intent(MainActivity.ACTION_OPEN_MCP_SERVER_HOST),
            ),
        )
        assertFalse(MainActivityLaunchRequests.parseMcpServerHostRequest(Intent(Intent.ACTION_MAIN)))
        assertFalse(MainActivityLaunchRequests.parseMcpServerHostRequest(null))
    }
}

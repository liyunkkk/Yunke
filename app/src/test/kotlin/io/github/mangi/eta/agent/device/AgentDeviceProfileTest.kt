package io.github.mangi.eta.agent.device

import org.junit.Assert.assertEquals
import org.junit.Test

/** ee1cffec 设备画像子件：恒定字段格式化与品牌/机型去重。 */
class AgentDeviceProfileTest {
    @Test
    fun formatSummaryJoinsDeviceAndroidAndSoc() {
        val profile = AgentDeviceProfile(
            brand = "Xiaomi",
            manufacturer = "Xiaomi",
            model = "2211133C",
            androidRelease = "16",
            sdkInt = 36,
            socModel = "SM8550",
        )
        assertEquals("Xiaomi 2211133C | Android 16 (API 36) | SoC SM8550", profile.formatSummary())
    }

    @Test
    fun formatSummaryDeduplicatesBrandPrefixInModel() {
        val profile = AgentDeviceProfile(
            brand = "Google",
            manufacturer = "Google",
            model = "Google Pixel 9",
            androidRelease = "",
            sdkInt = 0,
        )
        assertEquals("Google Pixel 9", profile.formatSummary())
    }

    @Test
    fun formatSummaryIsEmptyWhenNothingKnown() {
        val profile = AgentDeviceProfile(
            brand = "",
            manufacturer = "",
            model = "",
            androidRelease = "",
            sdkInt = 0,
        )
        assertEquals("", profile.formatSummary())
    }
}

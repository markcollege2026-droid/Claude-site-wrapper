package app.claudewrapper.locked.lock

import app.claudewrapper.locked.lock.AppLockDecider.Gate
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLockDeciderTest {
    private val d = AppLockDecider(graceMs = 60_000L)

    @Test
    fun disabledOrInsecureDeviceNeverLocksUserOut() {
        assertEquals(Gate.SHOW_CONTENT, d.gateOnStart(false, true, true, false, null, 0L, true))
        assertEquals(Gate.SHOW_CONTENT, d.gateOnStart(true, false, true, false, null, 0L, true))
    }

    @Test
    fun coldStartAndScreenOffAlwaysRequireDeviceCredential() {
        assertEquals(Gate.REQUIRE_UNLOCK, d.gateOnStart(true, true, coldStart = true, unlockedThisSession = false, backgroundedAtMs = null, nowMs = 0L, screenOffSinceUnlock = false))
        assertEquals(Gate.REQUIRE_UNLOCK, d.gateOnStart(true, true, coldStart = false, unlockedThisSession = true, backgroundedAtMs = 100L, nowMs = 1_000L, screenOffSinceUnlock = true))
    }

    @Test
    fun shortBackgroundWithinGraceStaysUnlockedButExpiryLocks() {
        assertEquals(Gate.SHOW_CONTENT, d.gateOnStart(true, true, false, true, 10_000L, 69_999L, false))
        assertEquals(Gate.REQUIRE_UNLOCK, d.gateOnStart(true, true, false, true, 10_000L, 70_000L, false))
    }
}

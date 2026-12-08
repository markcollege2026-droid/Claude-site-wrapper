package app.claudewrapper.locked.lock

/**
 * Pure state machine for optional background locking using Android's device credential (no local PIN).
 */
class AppLockDecider(
    val graceMs: Long = 60_000L,
) {
    enum class Gate { SHOW_CONTENT, REQUIRE_UNLOCK }

    fun gateOnStart(
        enabled: Boolean,
        deviceSecure: Boolean,
        coldStart: Boolean,
        unlockedThisSession: Boolean,
        backgroundedAtMs: Long?,
        nowMs: Long,
        screenOffSinceUnlock: Boolean,
    ): Gate {
        if (!enabled || !deviceSecure) return Gate.SHOW_CONTENT
        if (coldStart || !unlockedThisSession) return Gate.REQUIRE_UNLOCK
        if (screenOffSinceUnlock) return Gate.REQUIRE_UNLOCK
        val bg = backgroundedAtMs ?: return Gate.SHOW_CONTENT
        return if (nowMs - bg >= graceMs) Gate.REQUIRE_UNLOCK else Gate.SHOW_CONTENT
    }
}

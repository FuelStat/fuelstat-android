package org.fuelstat.android.lock

/** How long the app may stay in the background before it locks. */
enum class LockDelay(val millis: Long) {
    IMMEDIATELY(0),
    ONE_MINUTE(60_000),
    FIVE_MINUTES(5 * 60_000),
    FIFTEEN_MINUTES(15 * 60_000),
}

/** Lock settings of this device; off unless the user turns the lock on. */
data class LockSettings(val enabled: Boolean = false, val delay: LockDelay = LockDelay.ONE_MINUTE)

/**
 * State of the app lock without any Android types. Times come from a clock that cannot be set by the user
 * (`SystemClock.elapsedRealtime`).
 *
 * [active] is null until settings and session are loaded; the content stays covered during that time, so that it does
 * not flash up at the start.
 */
data class LockState(
    val active: Boolean? = null,
    val delay: LockDelay = LockDelay.ONE_MINUTE,
    val locked: Boolean = false,
    val backgroundSince: Long? = null,
) {
    /** Content is hidden: locked, not yet known, or in the background (nothing flashes up on return). */
    val covered: Boolean get() = active == null || locked || backgroundSince != null

    /** No screenshots and no preview in the list of recent apps. */
    val secure: Boolean get() = active != false

    /**
     * Settings or sign-in changed. Only the first known value locks (start of the app): someone who has just turned
     * the lock on or signed in has already shown who they are.
     */
    fun configured(active: Boolean, delay: LockDelay): LockState = when {
        !active -> LockState(active = false, delay = delay)
        this.active == null -> copy(active = true, delay = delay, locked = true)
        else -> copy(active = true, delay = delay)
    }

    /** While locked nothing is timed, because the PIN screen of older Android versions also sends the app to the background. */
    fun toBackground(now: Long): LockState =
        if (active != true || locked || backgroundSince != null) this else copy(backgroundSince = now)

    fun toForeground(now: Long): LockState {
        val since = backgroundSince ?: return this
        return copy(backgroundSince = null, locked = now - since >= delay.millis)
    }

    fun unlocked(): LockState = copy(locked = false, backgroundSince = null)
}

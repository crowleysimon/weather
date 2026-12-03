package com.crowleysimon.weather.testing

import android.app.Activity
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Sends a key press through the REAL `Activity.dispatchKeyEvent` path.
 *
 * Returns whether the app CONSUMED the ACTION_DOWN, which is the family's
 * global-key contract: Call, `*` and `#` are consumed so the platform never acts
 * on them. Ignoring the result is allowed, but a test that *claims* consumption
 * must assert it.
 *
 * Do NOT read this as "the app handled it": `Activity.onKeyDown` reports
 * KEYCODE_BACK consumed for every activity (it starts key tracking), so Back's
 * value is always true whatever the app does. Back's consequence, not its
 * consumption, is what a test can assert.
 */
fun Activity.dispatchKey(keyCode: Int, repeatCount: Int = 0): Boolean {
    val consumed = dispatchKeyDown(keyCode, repeatCount)
    dispatchKeyUp(keyCode, repeatCount)
    return consumed
}

/**
 * One `ACTION_DOWN` of a held key, returning whether the app consumed it. The
 * single release that ends the hold is [dispatchKeyUp].
 */
fun Activity.dispatchKeyDown(keyCode: Int, repeatCount: Int): Boolean {
    val downTime = SystemClock.uptimeMillis()
    return dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, repeatCount))
}

/** The one `ACTION_UP` that ends a held key. */
fun Activity.dispatchKeyUp(keyCode: Int, repeatCount: Int) {
    val downTime = SystemClock.uptimeMillis()
    dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_UP, keyCode, repeatCount))
}

/** The press must be consumed, so the platform does not act on it. */
fun assertConsumed(consumed: Boolean, what: String) {
    org.junit.Assert.assertTrue("$what must be consumed", consumed)
}

/**
 * A genuinely held key: `DOWN(0), DOWN(1), …, DOWN(repeats)`, then a **single**
 * `UP(repeats)` — the stream Android actually delivers. A press helper that sent
 * down *and* up per call would instead produce `DOWN(0),UP(0),DOWN(1),UP(1),…`,
 * an `UP` between repeats that no device emits.
 *
 * `dispatchKey(code, repeatCount)` on its own delivers *one* event that merely
 * claims to be a repeat, so it proves a guard rejects a repeat but says nothing
 * about how many actions a real hold collapses to. Android delivers a hold as
 * `KeyDown(0), KeyDown(1), KeyDown(2), ...` and every one of them reaches the app's
 * key handler, so a hold is modelled the same way here: one initial press, then
 * [repeats] more.
 *
 * [between] runs after every event, and the choice of whether to supply it is the
 * point:
 *
 *  - Leave it unset for an *action* key, and the hold replays as tightly as the
 *    harness allows. Nothing recomposes mid-hold, so a second activation could not
 *    hide behind a navigation, and the resulting count is unflinching.
 *  - Supply `waitForIdle` when the handler reads composition state. A real handset
 *    draws a frame between repeats ~30 ms apart; without one, a repeat is handled
 *    against the state the *first* event left behind, which is not what a device
 *    does.
 *
 * [between] is called with 0 after the initial press, 1..[repeats] after the
 * repeats, and [repeats] once more after the closing UP.
 */
fun Activity.holdKey(keyCode: Int, repeats: Int = 3, between: (Int) -> Unit = {}) {
    dispatchKeyDown(keyCode, 0)
    between(0)
    for (repeat in 1..repeats) {
        dispatchKeyDown(keyCode, repeat)
        between(repeat)
    }
    dispatchKeyUp(keyCode, repeats)
    between(repeats)
}

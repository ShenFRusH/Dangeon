package com.example.game

import android.os.SystemClock

class InputState {
    private val bufferWindowMs = 170L

    @Volatile
    var moveScreenX: Float = 0f

    @Volatile
    var moveScreenY: Float = 0f

    @Volatile
    var attackHeld: Boolean = false

    @Volatile
    private var attackPressedAt: Long = 0L

    @Volatile
    private var dashPressedAt: Long = 0L

    @Volatile
    private var skillPressedAt: Long = 0L

    @Volatile
    private var cryPressedAt: Long = 0L

    @Volatile
    private var flaskPressedAt: Long = 0L

    fun setMove(sx: Float, sy: Float) {
        moveScreenX = sx.coerceIn(-1f, 1f)
        moveScreenY = sy.coerceIn(-1f, 1f)
    }

    fun triggerAttack() {
        attackPressedAt = SystemClock.uptimeMillis()
    }

    fun triggerDash() {
        dashPressedAt = SystemClock.uptimeMillis()
    }

    fun triggerSkill() {
        skillPressedAt = SystemClock.uptimeMillis()
    }

    fun triggerCry() {
        cryPressedAt = SystemClock.uptimeMillis()
    }

    fun triggerFlask() {
        flaskPressedAt = SystemClock.uptimeMillis()
    }

    fun consumeAttack(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (attackHeld || now - attackPressedAt <= bufferWindowMs) {
            attackPressedAt = 0L
            return true
        }
        return false
    }

    fun consumeDash(): Boolean = consume(dashPressedAt) { dashPressedAt = 0L }
    fun consumeSkill(): Boolean = consume(skillPressedAt) { skillPressedAt = 0L }
    fun consumeCry(): Boolean = consume(cryPressedAt) { cryPressedAt = 0L }
    fun consumeFlask(): Boolean = consume(flaskPressedAt) { flaskPressedAt = 0L }

    private inline fun consume(ts: Long, clear: () -> Unit): Boolean {
        if (ts == 0L) return false
        val ok = SystemClock.uptimeMillis() - ts <= bufferWindowMs
        if (ok) clear()
        return ok
    }

    fun clearAll() {
        moveScreenX = 0f
        moveScreenY = 0f
        attackHeld = false
        attackPressedAt = 0L
        dashPressedAt = 0L
        skillPressedAt = 0L
        cryPressedAt = 0L
        flaskPressedAt = 0L
    }
}

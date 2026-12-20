package com.thisara.arduel

import kotlin.math.hypot
import kotlin.math.max

/**
 * A person found in a camera frame. Coordinates have their origin at the crosshair
 * (the centre of the frame) and use the frame height as unit, so they do not depend on resolution.
 * Indexes follow the 33 landmarks of ML Kit pose detection.
 */
class Body(private val x: FloatArray, private val y: FloatArray, private val sure: FloatArray, val at: Long, val aspect: Float) {
    private fun d(a: Int, b: Int) = hypot(x[a] - x[b], y[a] - y[b])

    /** Shoulder-to-hip length; never less than what the shoulders suggest, for people bending over. */
    val torso: Float = max(
        hypot((x[11] + x[12] - x[23] - x[24]) / 2, (y[11] + y[12] - y[23] - y[24]) / 2), d(11, 12) * 1.1f)
    val headX = (x[0] + x[7] + x[8]) / 3
    val headY = (y[0] + y[7] + y[8]) / 3
    private val headR = max(d(7, 8) * .75f, torso * .24f)
    val topY = headY - headR * 1.25f

    val real: Boolean get() = torso > .03f && (sure[11] + sure[12]) / 2 > .5f

    /** What a round fired straight at (px, py) hits, or null for a miss. */
    fun zoneAt(px: Float = 0f, py: Float = 0f): Zone? {
        if (!real) return null
        if (hypot(px - headX, (py - headY) * .85f) <= headR) return Zone.HEAD
        val pad = torso * .17f
        if (inTorso(px, py) || seg(px, py, 11, 12) < pad || seg(px, py, 12, 24) < pad || seg(px, py, 24, 23) < pad || seg(px, py, 23, 11) < pad) return Zone.BODY
        val r = torso * .16f
        for ((a, b) in LIMBS) if (sure[a] > .5f && sure[b] > .5f && seg(px, py, a, b) < r) return Zone.LIMB
        return null
    }

    private fun inTorso(px: Float, py: Float): Boolean {
        val q = TORSO; var inside = false; var j = 3
        for (i in 0..3) {
            val a = q[i]; val b = q[j]
            if ((y[a] > py) != (y[b] > py) && px < (x[b] - x[a]) * (py - y[a]) / (y[b] - y[a]) + x[a]) inside = !inside
            j = i
        }
        return inside
    }

    private fun seg(px: Float, py: Float, a: Int, b: Int): Float {
        val dx = x[b] - x[a]; val dy = y[b] - y[a]; val l = dx * dx + dy * dy
        val t = if (l == 0f) 0f else (((px - x[a]) * dx + (py - y[a]) * dy) / l).coerceIn(0f, 1f)
        return hypot(px - x[a] - t * dx, py - y[a] - t * dy)
    }

    private companion object {
        val TORSO = intArrayOf(11, 12, 24, 23)
        val LIMBS = listOf(11 to 13, 13 to 15, 12 to 14, 14 to 16, 23 to 25, 25 to 27, 24 to 26, 26 to 28)
    }
}

/**
 * Matches trigger pulls with what the camera saw at that moment. Finding a person takes a few
 * frames' time, so a shot waits briefly for the frame that belongs to it.
 */
class ShotJudge(private val hit: (Zone) -> Unit) {
    private val waiting = ArrayDeque<Long>()
    private var last: Body? = null

    fun shot(t: Long) {
        val b = last
        val z = if (b != null && t - b.at <= BEFORE) b.zoneAt() else null
        if (z != null) hit(z) else waiting.add(t)
    }

    fun seen(b: Body?, now: Long) {
        if (b != null) {
            last = b
            val z = b.zoneAt()
            if (z != null) waiting.filter { b.at - it in -BEFORE..AFTER }.forEach { waiting.remove(it); hit(z) }
        }
        while (waiting.isNotEmpty() && now - waiting.first() > 900) waiting.removeFirst()
    }

    fun clear() { waiting.clear(); last = null }

    private companion object { const val BEFORE = 250L; const val AFTER = 160L }
}

package com.thisara.arduel
import org.junit.Assert.*
import org.junit.Test

/** A standing figure, one frame height tall, centred on its own middle, moved by (dx, dy). */
fun figure(dx: Float, dy: Float, at: Long, k: Float = 1f): Body {
    val x = FloatArray(33); val y = FloatArray(33); val s = FloatArray(33) { .9f }
    fun p(i: Int, px: Float, py: Float) { x[i] = px * k + dx; y[i] = py * k + dy }
    for (i in 0..10) p(i, 0f, -.42f); p(7, .04f, -.43f); p(8, -.04f, -.43f)
    p(11, .11f, -.31f); p(12, -.11f, -.31f); p(13, .17f, -.15f); p(14, -.17f, -.15f); p(15, .2f, 0f); p(16, -.2f, 0f)
    for (i in 17..22) p(i, x[if (i % 2 == 1) 15 else 16], 0f)
    p(23, .07f, 0f); p(24, -.07f, 0f); p(25, .08f, .23f); p(26, -.08f, .23f); p(27, .08f, .45f); p(28, -.08f, .45f)
    for (i in 29..32) p(i, if (i % 2 == 1) .08f else -.08f, .48f)
    return Body(x, y, s, at, 16f / 9)
}

class BodyTest {
    @Test fun zones() {
        val b = figure(0f, 0f, 0)
        assertEquals(Zone.HEAD, b.zoneAt(0f, -.43f)); assertEquals(Zone.BODY, b.zoneAt(0f, -.15f)); assertEquals(Zone.BODY, b.zoneAt(.1f, -.2f))
        assertEquals(Zone.LIMB, b.zoneAt(.08f, .35f)); assertEquals(Zone.LIMB, b.zoneAt(-.2f, -.02f))
        assertNull(b.zoneAt(0f, .35f)); assertNull(b.zoneAt(.4f, 0f)); assertNull(b.zoneAt(0f, -.6f))
    }
    @Test fun farAwayStillWorks() { val b = figure(0f, 0f, 0, .15f); assertEquals(Zone.BODY, b.zoneAt()); assertNull(b.zoneAt(.1f, 0f)) }
    @Test fun judge() {
        val got = mutableListOf<Zone>(); val j = ShotJudge { got.add(it) }
        j.shot(1000); j.seen(null, 1050); j.seen(figure(0f, .15f, 1080), 1200); assertEquals(1, got.size)          // answer arrives after the shot
        j.seen(figure(0f, .15f, 1110), 1230); assertEquals("one hit per shot", 1, got.size)
        j.shot(1200); assertEquals(2, got.size)                                                                       // already on target
        j.seen(figure(.6f, .15f, 1300), 1400); j.shot(1350); j.seen(figure(.6f, .15f, 1360), 1450); assertEquals("miss", 2, got.size)
        j.seen(figure(0f, .15f, 1900), 2000); assertEquals("too late", 2, got.size)
    }
}

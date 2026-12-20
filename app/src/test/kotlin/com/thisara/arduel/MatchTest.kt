package com.thisara.arduel
import org.junit.Assert.*
import org.junit.Test

class MatchTest {
    private var t = 1000L
    private val toB = ArrayDeque<String>(); private val toA = ArrayDeque<String>(); private val fxA = mutableListOf<Fx>()
    private val a = Match({ t }, { toB.add(it) }, { fxA.add(it) }); private val b = Match({ t }, { toA.add(it) }, {})
    private fun run(ms: Long) { val end = t + ms; while (t < end) { t += 30; a.tick(); b.tick(); mail() } }
    private fun mail() { while (toA.isNotEmpty() || toB.isNotEmpty()) { toA.removeFirstOrNull()?.let(a::receive); toB.removeFirstOrNull()?.let(b::receive) } }

    @Test fun hitsTakeHealthOnTheOtherPhone() {
        a.landed(Zone.HEAD); mail(); assertEquals("no damage in the countdown", 100, b.hp)
        run(3100); a.landed(Zone.BODY); mail()
        assertEquals(75, b.hp); assertEquals(75, a.foeHp); assertEquals(100, a.hp)
        a.landed(Zone.LIMB); mail(); assertEquals(60, b.hp)
    }
    @Test fun downThenBackWithShield() {
        run(3100); repeat(2) { a.landed(Zone.HEAD); mail() }
        assertFalse(b.alive); assertEquals(1, a.kills); assertEquals(1, b.deaths); assertEquals(0, a.foeHp); assertFalse(b.fire())
        run(4100); assertTrue(b.alive); assertEquals(100, a.foeHp)
        a.landed(Zone.HEAD); mail(); assertEquals("shielded", 100, b.hp)
        run(2100); a.landed(Zone.HEAD); mail(); assertEquals(50, b.hp)
    }
    @Test fun magazineAndReload() {
        run(3100); repeat(12) { assertTrue(a.fire()); assertFalse("too fast", a.fire()); run(210) }
        assertEquals(0, a.ammo); assertFalse(a.fire()); assertTrue("empty gun reloads", a.reloading); assertFalse(a.fire())
        run(1800); assertEquals(12, a.ammo); assertTrue(a.fire())
    }
    private fun winA() = repeat(5) { repeat(2) { a.landed(Zone.HEAD); mail() }; run(6200) }
    @Test fun fiveWinsThenRematch() {
        run(3100); winA()
        assertEquals(Phase.OVER, a.phase); assertEquals(Phase.OVER, b.phase); assertEquals(5, a.kills); assertEquals(5, b.deaths); assertTrue(Fx.WIN in fxA)
        a.rematch(); mail(); assertEquals(Phase.OVER, a.phase); b.rematch(); mail()
        assertEquals(Phase.COUNTDOWN, a.phase); assertEquals(Phase.COUNTDOWN, b.phase); run(3100)
        a.landed(Zone.BODY); mail(); assertEquals(75, b.hp)
    }
    @Test fun bothDownAtOnceIsTheSameOnBothPhones() {
        run(3100); repeat(4) { repeat(2) { a.landed(Zone.HEAD); b.landed(Zone.HEAD); mail() }; run(6200) }
        repeat(2) { a.landed(Zone.HEAD); b.landed(Zone.HEAD); val x = toB.toList(); val y = toA.toList(); toA.clear(); toB.clear(); x.forEach(b::receive); y.forEach(a::receive); mail() }
        assertEquals(5, a.kills); assertEquals(5, a.deaths); assertEquals(5, b.kills); assertEquals(5, b.deaths); assertEquals(Phase.OVER, a.phase); assertEquals(Phase.OVER, b.phase)
    }
    @Test fun rubbishIsIgnored() { run(3100); listOf("", "HIT", "HIT X", "HP", "HP x", "DOWN 99", "??").forEach(a::receive); assertEquals(100, a.hp); assertEquals(100, a.foeHp); assertEquals(0, a.kills) }
    @Test fun practiceTarget() {
        lateinit var m: Match; lateinit var d: Dummy; val q = ArrayDeque<String>()
        d = Dummy({ t }) { q.add(it) }; m = Match({ t }, { d.receive(it) }, {})
        fun go(ms: Long) { val e = t + ms; while (t < e) { t += 30; m.tick(); d.tick(); while (q.isNotEmpty()) m.receive(q.removeFirst()) } }
        go(3100); repeat(5) { repeat(2) { m.landed(Zone.HEAD); go(30) }; go(2600) }
        assertEquals(Phase.OVER, m.phase); m.rematch(); go(30); assertEquals(Phase.COUNTDOWN, m.phase); go(3100); m.landed(Zone.BODY); go(30); assertEquals(75, m.foeHp)
    }
}

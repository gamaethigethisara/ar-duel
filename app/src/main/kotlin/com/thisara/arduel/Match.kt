package com.thisara.arduel

enum class Zone(val damage: Int, val code: String) { HEAD(50, "H"), BODY(25, "B"), LIMB(15, "L") }
enum class Phase { COUNTDOWN, PLAY, OVER }
enum class Fx { SHOT, DRY, RELOAD, HIT, KILL, HURT, DOWN, BACK, BEEP, GO, WIN, LOSE }

/**
 * The rules of one duel, as one phone sees it. Each phone owns its own health:
 * the shooter says "I hit your head" and the phone that was hit answers with the health left.
 * Plain Kotlin, driven from one thread.
 */
class Match(private val now: () -> Long, private val send: (String) -> Unit, private val fx: (Fx) -> Unit) {
    companion object {
        const val MAX_HP = 100; const val MAG = 12; const val WIN = 5
        const val RELOAD_MS = 1750L; const val SHOT_GAP_MS = 190L
        const val DOWN_MS = 4000L; const val SHIELD_MS = 2000L; const val COUNT_MS = 3000L
    }
    var phase = Phase.COUNTDOWN; private set
    var startsAt = 0L; private set
    var hp = MAX_HP; private set
    var foeHp = MAX_HP; private set
    var kills = 0; private set
    var deaths = 0; private set
    var ammo = MAG; private set
    var backAt = 0L; private set
    var shieldUntil = 0L; private set
    var reloadFrom = -1L; private set
    var shotAt = -10_000L; private set
    var iWantRematch = false; private set
    var foeWantsRematch = false; private set
    private var lastBeep = 0

    val alive get() = hp > 0
    val reloading get() = reloadFrom >= 0

    init { begin() }

    private fun begin() {
        phase = Phase.COUNTDOWN; startsAt = now() + COUNT_MS; lastBeep = 0
        hp = MAX_HP; foeHp = MAX_HP; kills = 0; deaths = 0; ammo = MAG
        backAt = 0; shieldUntil = 0; reloadFrom = -1; iWantRematch = false; foeWantsRematch = false
    }

    fun tick() {
        val t = now()
        if (phase == Phase.COUNTDOWN) {
            val left = ((startsAt - t + 999) / 1000).toInt()
            if (t >= startsAt) { phase = Phase.PLAY; fx(Fx.GO) }
            else if (left != lastBeep) { lastBeep = left; fx(Fx.BEEP) }
        }
        if (reloading && t - reloadFrom >= RELOAD_MS) { reloadFrom = -1; ammo = MAG }
        if (phase == Phase.PLAY && !alive && t >= backAt) {
            hp = MAX_HP; ammo = MAG; reloadFrom = -1; shieldUntil = t + SHIELD_MS
            send("UP"); fx(Fx.BACK)
        }
    }

    /** Pulls the trigger. True when a round really left the gun. */
    fun fire(): Boolean {
        val t = now()
        if (phase != Phase.PLAY || !alive || reloading || t - shotAt < SHOT_GAP_MS) return false
        if (ammo == 0) { fx(Fx.DRY); reload(); return false }
        ammo--; shotAt = t; fx(Fx.SHOT)
        return true
    }

    fun reload() {
        if (phase != Phase.PLAY || !alive || reloading || ammo == MAG) return
        reloadFrom = now(); fx(Fx.RELOAD)
    }

    /** The camera saw one of our rounds land on the other player. */
    fun landed(zone: Zone) {
        if (phase != Phase.PLAY || foeHp <= 0) return
        send("HIT ${zone.code}"); fx(Fx.HIT)
    }

    fun rematch() {
        if (phase != Phase.OVER || iWantRematch) return
        iWantRematch = true; send("AGAIN")
        if (foeWantsRematch) begin()
    }

    fun receive(msg: String) {
        val p = msg.split(' ')
        when (p[0]) {
            "HIT" -> {
                val z = Zone.entries.find { it.code == p.getOrNull(1) } ?: return
                if (phase != Phase.PLAY || !alive || now() < shieldUntil) return
                hp = (hp - z.damage).coerceAtLeast(0)
                send("HP $hp")
                if (hp > 0) { fx(Fx.HURT); return }
                deaths++; backAt = now() + DOWN_MS; reloadFrom = -1
                send("DOWN $deaths"); fx(Fx.DOWN); checkOver()
            }
            "HP" -> p.getOrNull(1)?.toIntOrNull()?.let { foeHp = it.coerceIn(0, MAX_HP) }
            "DOWN" -> {
                val n = p.getOrNull(1)?.toIntOrNull() ?: return
                if (n != kills + 1) return
                kills = n; foeHp = 0; fx(Fx.KILL); checkOver()
            }
            "UP" -> foeHp = MAX_HP
            "AGAIN" -> { foeWantsRematch = true; if (iWantRematch) begin() }
        }
    }

    private fun checkOver() {
        if (phase != Phase.PLAY || (kills < WIN && deaths < WIN)) return
        phase = Phase.OVER; reloadFrom = -1
        fx(if (kills > deaths) Fx.WIN else Fx.LOSE)
    }
}

/** Stands in for the other phone in practice mode: takes hits, goes down, gets up again. */
class Dummy(private val now: () -> Long, private val reply: (String) -> Unit) {
    private var hp = Match.MAX_HP; private var downs = 0; private var upAt = 0L
    fun receive(msg: String) {
        val p = msg.split(' ')
        if (p[0] == "AGAIN") { hp = Match.MAX_HP; downs = 0; reply("AGAIN"); return }
        val z = Zone.entries.find { p[0] == "HIT" && it.code == p.getOrNull(1) } ?: return
        if (hp <= 0) return
        hp = (hp - z.damage).coerceAtLeast(0); reply("HP $hp")
        if (hp == 0) { upAt = now() + 2500; downs++; reply("DOWN $downs") }
    }
    fun tick() { if (hp <= 0 && now() >= upAt) { hp = Match.MAX_HP; reply("UP") } }
}

package com.thisara.arduel

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** The gun, crosshair, health and buttons drawn over the camera picture. */
class GameView(context: Context) : View(context) {
    var match: Match? = null
    var myName = ""; var foeName = ""
    var body: Body? = null
    var onFire: () -> Unit = {}
    var onReload: () -> Unit = {}
    var safeLeft = 0; var safeRight = 0

    private val gun = arrayOfNulls<Bitmap>(FRAMES)
    private val dp = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val rect = RectF(); private val path = Path()
    private var hitAt = -9999L; private var killAt = -9999L; private var hurtAt = -9999L
    private var firePtr = -1; private var tagX = 0f; private var tagY = 0f; private var tagShown = 0f
    private var tilt = 0f; private var flashSpin = 0f
    private var edge: Shader? = null

    private val paper = Color.rgb(242, 240, 234); private val hot = Color.rgb(240, 89, 42)
    private val sight = Color.rgb(90, 235, 130); private val ink = Color.rgb(14, 17, 20)

    init {
        isHapticFeedbackEnabled = false
        Thread {
            for (i in 0 until FRAMES) {
                val id = resources.getIdentifier("gun_%02d".format(i), "drawable", context.packageName)
                gun[i] = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
            }
            postInvalidate()
        }.start()
    }

    fun show(fx: Fx) {
        val t = SystemClock.elapsedRealtime()
        when (fx) { Fx.HIT -> hitAt = t; Fx.KILL -> killAt = t; Fx.HURT, Fx.DOWN -> hurtAt = t; Fx.SHOT -> flashSpin = (Math.random() * 360).toFloat(); else -> {} }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        edge = RadialGradient(w / 2f, h / 2f, hypot(w / 2f, h / 2f), intArrayOf(0, 0, Color.rgb(200, 20, 10)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    }

    private fun fireX() = width - safeRight - 78 * dp
    private fun fireY() = height - 82 * dp
    private fun reloadX() = safeLeft + 64 * dp
    private fun reloadY() = height - 66 * dp

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex; val x = e.getX(i); val y = e.getY(i)
                if (hypot(x - reloadX(), y - reloadY()) < 62 * dp) onReload()
                else if (x > width * .5f && y > height * .25f) { firePtr = e.getPointerId(i); onFire() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> firePtr = -1
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == firePtr) firePtr = -1
        }
        return true
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, alpha: Int = 255) {
        p.reset(); p.isAntiAlias = true; p.typeface = bold; p.textSize = size * dp; p.textAlign = align; p.color = color; p.alpha = alpha
        p.setShadowLayer(3 * dp, 0f, dp, Color.argb(alpha * 2 / 3, 0, 0, 0))
        c.drawText(s, x, y, p); p.clearShadowLayer()
    }
    private fun fill(color: Int, alpha: Int = 255) { p.reset(); p.isAntiAlias = true; p.color = color; p.alpha = alpha }
    private fun line(color: Int, w: Float, alpha: Int = 255) { fill(color, alpha); p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND }

    override fun onDraw(c: Canvas) {
        val m = match ?: return
        val t = SystemClock.elapsedRealtime()
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2
        val since = (t - m.shotAt).toFloat()
        val kick = if (since < 260) (if (since < 35) since / 35 else 1 - (since - 35) / 225).pow(1.6f) else 0f

        foeTag(c, m, t, cx, cy)
        if (m.alive && m.phase != Phase.OVER) { drawGun(c, m, t, since, kick); crosshair(c, m, t, cx, cy, kick) }

        val hurt = 1 - (t - hurtAt) / 600f
        val low = if (m.alive && m.hp <= 30) .35f + .15f * sin(t / 160f) else 0f
        val red = max(hurt, low)
        if (red > 0) { p.reset(); p.shader = edge; p.alpha = (red.coerceIn(0f, 1f) * 255).toInt(); c.drawRect(0f, 0f, w, h, p) }

        bars(c, m, w)
        if (m.phase != Phase.OVER) buttons(c, m, t)
        when {
            m.phase == Phase.COUNTDOWN -> {
                text(c, "${max(1, ((m.startsAt - t + 999) / 1000).toInt())}", cx, cy - 34 * dp, 84f, paper, Paint.Align.CENTER)
                text(c, "First to ${Match.WIN} wins", cx, cy + 62 * dp, 18f, paper, Paint.Align.CENTER)
            }
            m.phase == Phase.PLAY && !m.alive -> {
                c.drawColor(Color.argb(150, 40, 4, 2))
                text(c, "You're down", cx, cy - 6 * dp, 44f, paper, Paint.Align.CENTER)
                text(c, "Back in ${max(1, ((m.backAt - t + 999) / 1000).toInt())}", cx, cy + 28 * dp, 20f, paper, Paint.Align.CENTER)
            }
            m.phase == Phase.PLAY && t < m.shieldUntil -> text(c, "Shielded", cx, h - 24 * dp, 18f, sight, Paint.Align.CENTER)
        }
        if (t - killAt < 1500 && m.phase == Phase.PLAY && m.alive) text(c, "$foeName is down", cx, cy - 66 * dp, 26f, hot, Paint.Align.CENTER)
        postInvalidateOnAnimation()
    }

    private fun foeTag(c: Canvas, m: Match, t: Long, cx: Float, cy: Float) {
        val b = body?.takeIf { t - it.at < 500 }
        val unit = b?.let { max(width / it.aspect, height.toFloat()) } ?: 0f
        if (b != null) {
            val x = cx + b.headX * unit; val y = cy + b.topY * unit
            val k = if (tagShown <= .02f) 1f else .35f
            tagX += (x - tagX) * k; tagY += (y - tagY) * k
        }
        tagShown += ((if (b != null) 1f else 0f) - tagShown) * .2f
        if (tagShown < .03f || m.phase == Phase.OVER) return
        val a = (tagShown * 255).toInt(); val y = max(tagY - 12 * dp, 74 * dp); val hw = 34 * dp
        text(c, if (m.foeHp > 0) foeName else "Down", tagX, y - 7 * dp, 13f, paper, Paint.Align.CENTER, a)
        fill(Color.BLACK, a / 2); c.drawRoundRect(tagX - hw, y, tagX + hw, y + 5 * dp, 3 * dp, 3 * dp, p)
        fill(hot, a); c.drawRoundRect(tagX - hw, y, tagX - hw + 2 * hw * m.foeHp / Match.MAX_HP, y + 5 * dp, 3 * dp, 3 * dp, p)
    }

    private fun drawGun(c: Canvas, m: Match, t: Long, since: Float, kick: Float) {
        val rel = if (m.reloading) ((t - m.reloadFrom) / Match.RELOAD_MS.toFloat()).coerceIn(0f, 1f) else -1f
        val i = when {
            rel >= 0 -> 5 + (rel * (FRAMES - 6)).roundToInt()
            since < 30 -> 1; since < 60 -> 2; m.ammo == 0 -> 4; since < 95 -> 3
            else -> 0
        }
        val b = gun[i] ?: return
        val s = height * 1.02f / SIDE                       // SIDE px of render = about one screen height
        val ox = width * .635f - 460 * s; val oy = height * .43f
        val sway = sin(t / 900f) * 2.2f * dp; val bob = sin(t / 640f) * 1.6f * dp
        val mx = ox + MUZZLE_X * s + sway; val my = oy + MUZZLE_Y * s + bob
        if (since < 55 && m.ammo < Match.MAG) flash(c, mx, my, s, since)
        c.save()
        c.translate(sway + kick * 10 * dp, bob - kick * 14 * dp)
        c.rotate(kick * 7f, ox + 760 * s, oy + 700 * s)
        c.translate(ox + CROP_X * s, oy + CROP_Y * s); c.scale(s, s)
        c.drawBitmap(b, 0f, 0f, pic)
        c.restore()
    }

    private fun flash(c: Canvas, x: Float, y: Float, s: Float, since: Float) {
        val cx = width / 2f; val cy = height / 2f
        line(Color.rgb(255, 225, 150), 2.2f * dp, 150); val k = since / 55
        c.drawLine(x + (cx - x) * k * .7f, y + (cy - y) * k * .7f, x + (cx - x) * min(1f, k + .4f), y + (cy - y) * min(1f, k + .4f), p)
        val r = 150 * s
        p.reset(); p.shader = RadialGradient(x, y, r * 1.5f, intArrayOf(Color.argb(230, 255, 214, 120), Color.argb(90, 255, 130, 30), 0), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r * 1.5f, p)
        path.reset()
        for (i in 0 until 14) {
            val a = Math.toRadians((flashSpin + i * 360 / 14f).toDouble()); val q = if (i % 2 == 0) r * (.55f + .4f * ((i * 37) % 10) / 10f) else r * .2f
            val px = x + cos(a).toFloat() * q; val py = y + sin(a).toFloat() * q
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close(); fill(Color.rgb(255, 248, 220)); c.drawPath(path, p)
    }

    private fun crosshair(c: Canvas, m: Match, t: Long, cx: Float, cy: Float, kick: Float) {
        val on = body?.let { t - it.at < 350 && it.zoneAt() != null } == true && m.foeHp > 0
        val color = if (on) hot else paper
        val gap = (7 + kick * 12) * dp; val len = 9 * dp
        for (pass in 0..1) {
            if (pass == 0) line(Color.BLACK, 4 * dp, 110) else line(color, 2 * dp)
            c.drawLine(cx - gap - len, cy, cx - gap, cy, p); c.drawLine(cx + gap, cy, cx + gap + len, cy, p)
            c.drawLine(cx, cy - gap - len, cx, cy - gap, p); c.drawLine(cx, cy + gap, cx, cy + gap + len, p)
        }
        fill(color); c.drawCircle(cx, cy, 1.6f * dp, p)
        val k = (t - hitAt) / 260f
        if (k < 1) {
            line(hot, 3 * dp, ((1 - k) * 255).toInt()); val a = (9 + 5 * k) * dp; val b = a + 10 * dp
            for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) c.drawLine(cx + sx * a, cy + sy * a, cx + sx * b, cy + sy * b, p)
        }
    }

    private fun bars(c: Canvas, m: Match, w: Float) {
        val top = 34 * dp; val bw = min(w * .27f, 240 * dp); val l = safeLeft + 22 * dp; val r = w - safeRight - 22 * dp
        text(c, myName, l, top - 8 * dp, 15f, paper); text(c, "${m.hp}", l + bw, top - 8 * dp, 15f, paper, Paint.Align.RIGHT)
        text(c, foeName, r, top - 8 * dp, 15f, paper, Paint.Align.RIGHT)
        bar(c, l, top, bw, m.hp, if (m.hp > 30) sight else hot, false); bar(c, r - bw, top, bw, m.foeHp, hot, true)
        text(c, "${m.kills}", w / 2 - 20 * dp, top + 10 * dp, 36f, paper, Paint.Align.RIGHT)
        text(c, "${m.deaths}", w / 2 + 20 * dp, top + 10 * dp, 36f, paper)
        fill(paper, 180); c.drawRect(w / 2 - 6 * dp, top - 4 * dp, w / 2 + 6 * dp, top - 1 * dp, p)
    }
    private fun bar(c: Canvas, x: Float, y: Float, w: Float, hp: Int, color: Int, fromRight: Boolean) {
        fill(Color.BLACK, 120); c.drawRoundRect(x, y, x + w, y + 9 * dp, 4.5f * dp, 4.5f * dp, p)
        val v = w * hp / Match.MAX_HP
        if (hp > 0) { fill(color); val a = if (fromRight) x + w - v else x; c.drawRoundRect(a, y, a + v, y + 9 * dp, 4.5f * dp, 4.5f * dp, p) }
    }

    private fun buttons(c: Canvas, m: Match, t: Long) {
        val a = if (m.alive && m.phase == Phase.PLAY) 255 else 110
        val fx = fireX(); val fy = fireY(); val r = (if (firePtr >= 0) 42 else 46) * dp
        fill(hot, a * 215 / 255); c.drawCircle(fx, fy, r, p); line(paper, 2.5f * dp, a); c.drawCircle(fx, fy, r + 5 * dp, p)
        text(c, "SHOOT", fx, fy + 6 * dp, 18f, paper, Paint.Align.CENTER, a)
        val x = reloadX(); val y = reloadY(); val q = 38 * dp
        fill(ink, a * 170 / 255); c.drawCircle(x, y, q, p)
        line(paper, 3 * dp, a / 4); c.drawCircle(x, y, q, p)
        rect.set(x - q, y - q, x + q, y + q)
        val part = if (m.reloading) ((t - m.reloadFrom) / Match.RELOAD_MS.toFloat()).coerceIn(0f, 1f) else m.ammo / Match.MAG.toFloat()
        line(if (m.ammo <= 3 || m.reloading) hot else paper, 3 * dp, a); c.drawArc(rect, -90f, 360 * part, false, p)
        text(c, if (m.reloading) "…" else "RELOAD", x, y + 5 * dp, 14f, paper, Paint.Align.CENTER, a)
        val n = if (m.reloading) "–" else "${m.ammo}"
        text(c, n, x + q + 18 * dp, y + 12 * dp, 40f, if (m.ammo <= 3) hot else paper, Paint.Align.LEFT, a)
        val nw = p.measureText(n)
        text(c, "/ ${Match.MAG}", x + q + 24 * dp + nw, y + 12 * dp, 17f, paper, Paint.Align.LEFT, a * 3 / 4)
    }

    companion object {
        const val FRAMES = 25; const val SIDE = 960f
        const val CROP_X = 321f; const val CROP_Y = 0f     // written by art/pack.py
        const val MUZZLE_X = 548f; const val MUZZLE_Y = 215f
    }
}

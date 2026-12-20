package com.thisara.arduel

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.Vibrator

/** Sound and vibration. */
class Feel(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = listOf(R.raw.shot, R.raw.dry, R.raw.reload, R.raw.hitmark, R.raw.hurt, R.raw.down, R.raw.beep, R.raw.win)
        .associateWith { pool.load(context, it, 1) }
    private val vib = context.getSystemService(Vibrator::class.java)

    private fun play(id: Int, vol: Float = 1f, rate: Float = 1f) { pool.play(ids.getValue(id), vol, vol, 1, 0, rate) }
    private fun buzz(vararg ms: Long) {
        try { if (ms.size == 1) vib?.vibrate(VibrationEffect.createOneShot(ms[0], 255)) else vib?.vibrate(VibrationEffect.createWaveform(ms, -1)) } catch (_: Exception) {}
    }

    fun play(fx: Fx) {
        when (fx) {
            Fx.SHOT -> { play(R.raw.shot, .9f, .97f + Math.random().toFloat() * .06f); buzz(28) }
            Fx.DRY -> play(R.raw.dry)
            Fx.RELOAD -> play(R.raw.reload, .8f)
            Fx.HIT -> play(R.raw.hitmark, .8f)
            Fx.KILL -> play(R.raw.win, .7f, 1.3f)
            Fx.HURT -> { play(R.raw.hurt); buzz(140) }
            Fx.DOWN -> { play(R.raw.down); buzz(0, 250, 80, 350) }
            Fx.BACK -> play(R.raw.beep, .8f, 1.4f)
            Fx.BEEP -> play(R.raw.beep, .7f)
            Fx.GO -> play(R.raw.beep, 1f, 1.8f)
            Fx.WIN -> play(R.raw.win)
            Fx.LOSE -> play(R.raw.down, 1f, .8f)
        }
    }
    fun close() = pool.release()
}

package com.vchess.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.vchess.app.R
import com.vchess.app.data.Prefs

enum class Sfx(val res: Int) {
    MOVE(R.raw.move), CAPTURE(R.raw.capture), CASTLE(R.raw.castle), CHECK(R.raw.check), PROMOTE(R.raw.promote),
    START(R.raw.start), WIN(R.raw.win), LOSE(R.raw.lose), DRAW(R.raw.draw), LOW_TIME(R.raw.lowtime),
    ILLEGAL(R.raw.illegal), CORRECT(R.raw.correct)
}

object SoundFx {
    private var pool: SoundPool? = null
    private val ids = mutableMapOf<Sfx, Int>()
    private var vibrator: Vibrator? = null

    fun init(context: Context) {
        val p = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        Sfx.entries.forEach { ids[it] = p.load(context, it.res, 1) }
        pool = p
        vibrator = if (Build.VERSION.SDK_INT >= 31) (context.getSystemService(VibratorManager::class.java))?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    }

    fun play(s: Sfx) {
        if (!Prefs.settings.value.sound) return
        ids[s]?.let { pool?.play(it, 1f, 1f, 1, 0, 1f) }
    }

    fun haptic(strong: Boolean = false) {
        if (!Prefs.settings.value.haptics) return
        val v = vibrator ?: return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(if (strong) 40 else 12, if (strong) 200 else 80))
        }
    }
}

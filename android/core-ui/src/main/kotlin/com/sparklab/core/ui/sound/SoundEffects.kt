package com.sparklab.core.ui.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.annotation.RawRes
import com.sparklab.core.ui.R
import java.util.concurrent.ConcurrentHashMap

/** The web's AudioEngine sounds (app/src/lib/audio.ts), minus uiHover (no hover on touch). */
enum class Sfx(@param:RawRes val res: Int) {
    ATOM_SPAWN(R.raw.sfx_atom_spawn),
    BOND_FORM(R.raw.sfx_bond_form),
    BOND_IONIC(R.raw.sfx_bond_ionic),
    INVALID_ACTION(R.raw.sfx_invalid_action),
    MISSION_COMPLETE(R.raw.sfx_mission_complete),
    STAR_AWARD(R.raw.sfx_star_award),
    UI_CLICK(R.raw.sfx_ui_click),
}

/**
 * Plays SparkLab's sound effects. The WAVs are rendered from the web's
 * Web Audio recipes by android/tools/generate_sfx.py, so both apps sound
 * the same.
 *
 * Mirrors the web engine's two switches: [enabled] (Settings → Sound) and
 * [reducedMotion], which on the web scales every sound to 30% volume.
 * The app keeps them in step with the current player's settings.
 *
 * One instance per app (provided as a singleton). Sounds requested before
 * SoundPool has finished loading are silently skipped, like the web before
 * its AudioContext exists.
 */
class SoundEffects(context: Context) {

    @Volatile var enabled: Boolean = true
    @Volatile var reducedMotion: Boolean = false

    private val pool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val loaded = ConcurrentHashMap.newKeySet<Int>()
    private val ids: Map<Sfx, Int>

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) loaded += sampleId }
        val app = context.applicationContext
        ids = Sfx.entries.associateWith { pool.load(app, it.res, 1) }
    }

    fun play(sfx: Sfx) {
        if (!enabled) return
        val id = ids.getValue(sfx)
        if (id !in loaded) return
        val volume = if (reducedMotion) REDUCED_VOLUME else 1f
        pool.play(id, volume, volume, 1, 0, 1f)
    }

    companion object {
        private const val MAX_STREAMS = 6
        /** audio.ts: `gain = reducedMotion ? volume * 0.3 : volume` (0.5 → 0.15 for the chimes, also ×0.3). */
        const val REDUCED_VOLUME = 0.3f
        /** audio.ts completeMission: one star ding every 200 ms, the first with the fanfare. */
        const val STAR_STAGGER_MS = 200L
    }
}

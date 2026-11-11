package com.autonoumus.ai.aitutormathhelpertimeline.core.util

import android.speech.tts.TextToSpeech
import androidx.annotation.DrawableRes
import com.autonoumus.ai.aitutormathhelpertimeline.R

/**
 * The five reading voices in Settings > Change Voice (Figma 2192:12065). Answers are read by the
 * phone's own text-to-speech; each voice sets its own pitch and pace on it.
 */
object Voices {

    data class Voice(val id: String, val name: String, @DrawableRes val image: Int, val pitch: Float, val rate: Float)

    val ALL = listOf(
        Voice("elena", "Elena", R.drawable.img_voice_elena, pitch = 1.15f, rate = 1.0f),
        Voice("mike", "Mike", R.drawable.img_voice_mike, pitch = 0.8f, rate = 0.95f),
        Voice("dan", "Dan", R.drawable.img_voice_dan, pitch = 0.92f, rate = 1.05f),
        Voice("selena", "Selena", R.drawable.img_voice_selena, pitch = 1.3f, rate = 1.05f),
        Voice("mary", "Mary", R.drawable.img_voice_mary, pitch = 1.05f, rate = 0.9f),
    )

    fun byId(id: String?): Voice = ALL.firstOrNull { it.id == id } ?: ALL.first()

    /** Sets the voice's pitch and pace; [speed] multiplies the pace (Listen Your Text). */
    fun apply(tts: TextToSpeech, id: String?, speed: Float = 1f) {
        val voice = byId(id)
        tts.setPitch(voice.pitch)
        tts.setSpeechRate(voice.rate * speed)
    }
}

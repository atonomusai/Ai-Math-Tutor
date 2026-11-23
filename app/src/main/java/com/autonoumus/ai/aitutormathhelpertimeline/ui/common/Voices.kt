package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.speech.tts.TextToSpeech
import androidx.annotation.DrawableRes
import java.util.Locale
import com.autonoumus.ai.aitutormathhelpertimeline.R

/**
 * The five reading voices in Settings > Change Voice (Figma 2192:12065). Answers are read by the
 * phone's own text-to-speech. Each person gets a different installed voice of the reading
 * language when the phone has several (women: Elena, Selena, Mary; men: Mike, Dan), plus its own
 * pitch and pace, so the five never sound alike. Phones with a single voice still differ by
 * pitch and pace.
 */
object Voices {

    data class Voice(
        val id: String,
        val name: String,
        @DrawableRes val image: Int,
        val female: Boolean,
        /** Which of the female or male voices this person uses (0 = first). */
        val slot: Int,
        val pitch: Float,
        val rate: Float,
    )

    val ALL = listOf(
        Voice("elena", "Elena", R.drawable.img_voice_elena, female = true, slot = 0, pitch = 1.1f, rate = 1.0f),
        Voice("mike", "Mike", R.drawable.img_voice_mike, female = false, slot = 0, pitch = 0.85f, rate = 0.95f),
        Voice("dan", "Dan", R.drawable.img_voice_dan, female = false, slot = 1, pitch = 1.0f, rate = 1.08f),
        Voice("selena", "Selena", R.drawable.img_voice_selena, female = true, slot = 1, pitch = 1.25f, rate = 1.05f),
        Voice("mary", "Mary", R.drawable.img_voice_mary, female = true, slot = 2, pitch = 0.95f, rate = 0.9f),
    )

    fun byId(id: String?): Voice = ALL.firstOrNull { it.id == id } ?: ALL.first()

    // Google text-to-speech voice codes ("en-us-x-sfg-local" -> "sfg") by gender.
    private val FEMALE_CODES = setOf(
        "sfg", "tpc", "tpf", "iob", "iog", "gba", "gbc", "gbg", "aua", "auc", "ahp", "cxx", "ene",
        "esc", "esd", "eea", "frc", "frd", "fra", "deb", "dea", "itb", "ita", "rua", "ruc", "pte", "ptd",
        "jab", "jac", "hia", "hic", "arc", "ard", "cmn", "cma", "kob", "koc", "trc", "trd", "ida", "idd",
    )
    private val MALE_CODES = setOf(
        "iol", "iom", "tpd", "gbb", "gbd", "rjs", "aub", "aud", "end", "ahv", "esf", "ese", "eef",
        "frb", "fre", "deg", "ded", "itc", "itd", "rud", "rue", "ptf", "pmj", "jad", "jtc", "hie", "hid",
        "are", "arz", "cmb", "cmd", "koa", "kod", "tre", "tra", "idc", "dfz",
    )

    private fun code(voice: android.speech.tts.Voice): String? =
        Regex("-x-([a-z]{3})").find(voice.name)?.groupValues?.get(1)

    /**
     * Picks this person's voice for [locale] (the reading language; defaults to the engine's) and
     * sets pitch and pace. [speed] multiplies the pace (Listen Your Text).
     */
    fun apply(tts: TextToSpeech, id: String?, speed: Float = 1f, locale: Locale? = null) {
        val person = byId(id)
        val language = (locale ?: runCatching { tts.voice?.locale }.getOrNull() ?: Locale.getDefault()).language
        val installed = runCatching { tts.voices }.getOrNull().orEmpty()
            .filter { v ->
                v.locale.language == language &&
                    !v.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features
            }
            .sortedBy { it.name }
        val women = installed.filter { code(it) in FEMALE_CODES }
        val men = installed.filter { code(it) in MALE_CODES }
        val unknown = installed - women.toSet() - men.toSet()
        val pool = (if (person.female) women else men).ifEmpty { unknown }.ifEmpty { installed }
        if (pool.isNotEmpty()) {
            // Different people land on different voices even when the phone's voices have no known gender.
            val index = if (pool === installed || pool === unknown) ALL.indexOf(person) else person.slot
            runCatching { tts.voice = pool[index % pool.size] }
        }
        tts.setPitch(person.pitch)
        tts.setSpeechRate(person.rate * speed)
    }
}

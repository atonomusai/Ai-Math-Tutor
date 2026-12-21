package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.autonoumus.ai.aitutormathhelpertimeline.R
import java.util.Locale

/**
 * Languages in Settings > Change Language (Figma 2192:12482). The choice sets the app's language
 * on Android and tells the AI which language to reply in.
 */
object AppLanguages {

    data class Language(val code: String, val name: String, @DrawableRes val flag: Int)

    val ALL = listOf(
        Language("en", "English", R.drawable.img_flag_en),
        Language("es", "Spanish", R.drawable.img_flag_es),
        Language("de", "German", R.drawable.img_flag_de),
        Language("fr", "French", R.drawable.img_flag_fr),
        Language("it", "Italian", R.drawable.img_flag_it),
        Language("ru", "Russian", R.drawable.img_flag_ru),
        Language("pt", "Portuguese", R.drawable.img_flag_pt),
        Language("ja", "Japanese", R.drawable.img_flag_ja),
    )

    /**
     * Flag shown next to each language name in every language list: the country most associated
     * with the language (Arabic: Saudi Arabia, Urdu: Pakistan, Hindi: India ...).
     */
    val FLAGS: Map<String, Int> = ALL.associate { it.name to it.flag } + mapOf(
        "Arabic" to R.drawable.img_flag_ar,
        "Urdu" to R.drawable.img_flag_ur,
        "Hindi" to R.drawable.img_flag_hi,
        "Bengali" to R.drawable.img_flag_bn,
        "Chinese" to R.drawable.img_flag_zh,
        "Korean" to R.drawable.img_flag_ko,
        "Turkish" to R.drawable.img_flag_tr,
        "Indonesian" to R.drawable.img_flag_id,
        "Persian" to R.drawable.img_flag_fa,
        "Dutch" to R.drawable.img_flag_nl,
        "Polish" to R.drawable.img_flag_pl,
        "Swedish" to R.drawable.img_flag_sv,
        "Vietnamese" to R.drawable.img_flag_vi,
        "Thai" to R.drawable.img_flag_th,
    )

    /** Language tags of the names used in the language lists. */
    private val TAGS = mapOf(
        "English" to "en", "Spanish" to "es", "German" to "de", "French" to "fr", "Italian" to "it",
        "Russian" to "ru", "Portuguese" to "pt", "Arabic" to "ar", "Urdu" to "ur", "Hindi" to "hi",
        "Bengali" to "bn", "Chinese" to "zh", "Japanese" to "ja", "Korean" to "ko", "Turkish" to "tr",
        "Indonesian" to "id", "Persian" to "fa", "Dutch" to "nl", "Polish" to "pl", "Swedish" to "sv",
        "Vietnamese" to "vi", "Thai" to "th",
    )

    /**
     * "Español (Spanish)": the language's own name first, so people recognise it in any app
     * language; just "English" when both are the same.
     */
    fun nativeLabel(englishName: String): String {
        val tag = TAGS[englishName] ?: return englishName
        val locale = Locale.forLanguageTag(tag)
        val native = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
        return if (native.isBlank() || native.equals(englishName, ignoreCase = true)) englishName else "$native ($englishName)"
    }

    /** The phone's language first in a list of English language names. */
    fun deviceFirst(names: List<String>): List<String> {
        val device = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
        return if (device in names) listOf(device) + (names - device) else names
    }

    /** The chosen language code, or the phone's language when none was chosen. */
    fun currentCode(): String =
        AppCompatDelegate.getApplicationLocales()[0]?.language ?: Locale.getDefault().language

    /** English name of the reply language, e.g. "Spanish" (sent to the backend). */
    fun replyLanguage(): String =
        Locale.forLanguageTag(currentCode()).getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }

    /** Switches the app language; Android restarts the screen and remembers the choice. */
    fun set(code: String) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
    }
}

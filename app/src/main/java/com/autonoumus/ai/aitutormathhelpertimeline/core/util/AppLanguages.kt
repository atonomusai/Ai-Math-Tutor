package com.autonoumus.ai.aitutormathhelpertimeline.core.util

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

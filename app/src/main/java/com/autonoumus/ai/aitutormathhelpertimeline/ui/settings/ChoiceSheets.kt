package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import android.content.Context
import android.graphics.Color
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.AppLanguages
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Voices
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChoiceBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetChoiceBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Change Voice and Change Language sheets (Figma 2192:12065, 2192:12482). */
object ChoiceSheets {

    private class Option(val id: String, val name: String, val image: Int)

    /** Tapping a voice plays a short sample in it; Save keeps the choice. */
    fun voices(context: Context, current: String?, onSave: (String) -> Unit) {
        var tts: TextToSpeech? = null
        var ready = false
        tts = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }
        show(
            context = context,
            title = context.getString(R.string.settings_change_voice),
            button = R.string.settings_save,
            options = Voices.ALL.map { Option(it.id, it.name, it.image) },
            selected = Voices.byId(current).id,
            imageDp = 48,
            showWave = true,
            searchable = false,
            onTap = { id ->
                val engine = tts
                if (ready && engine != null) {
                    Voices.apply(engine, id, locale = androidx.core.os.ConfigurationCompat.getLocales(context.resources.configuration)[0])
                    engine.speak(context.getString(R.string.settings_voice_sample, Voices.byId(id).name), TextToSpeech.QUEUE_FLUSH, null, "sample")
                }
            },
            onDone = onSave,
            onClosed = {
                tts?.shutdown()
                tts = null
            },
        )
    }

    fun languages(context: Context, current: String, onDone: (String) -> Unit) = show(
        context = context,
        title = context.getString(R.string.settings_change_language),
        button = R.string.settings_done,
        // Own names ("Español (Spanish)"), the phone's language first.
        options = AppLanguages.ALL.sortedByDescending { it.code == java.util.Locale.getDefault().language }
            .map { Option(it.code, AppLanguages.nativeLabel(it.name), it.flag) },
        selected = AppLanguages.ALL.firstOrNull { it.code == current }?.code ?: "en",
        imageDp = 36,
        showWave = false,
        searchable = true,
        onTap = {},
        onDone = onDone,
        onClosed = {},
    )

    /**
     * "Select Language" sheet (Figma 2132:10445) for any list of language names: flag when we have
     * one, search, radio rows, Done.
     */
    fun languageList(context: Context, title: String, options: List<String>, selected: String?, onDone: (String) -> Unit) {
        val flags = AppLanguages.FLAGS
        show(
            context = context,
            title = title,
            button = R.string.settings_done,
            options = AppLanguages.deviceFirst(options).map { Option(it, AppLanguages.nativeLabel(it), flags[it] ?: 0) },
            selected = selected ?: options.first(),
            imageDp = 36,
            showWave = false,
            searchable = true,
            onTap = {},
            onDone = onDone,
            onClosed = {},
        )
    }

    private fun show(
        context: Context,
        title: CharSequence,
        button: Int,
        options: List<Option>,
        selected: String,
        imageDp: Int,
        showWave: Boolean,
        searchable: Boolean,
        onTap: (String) -> Unit,
        onDone: (String) -> Unit,
        onClosed: () -> Unit,
    ) {
        val dialog = BottomSheetDialog(context)
        val b = SheetChoiceBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(b.root)
        (b.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        b.title.text = title
        b.done.setText(button)
        b.searchBox.isVisible = searchable

        // Long lists scroll inside the sheet instead of pushing the button off screen.
        val maxListHeight = (context.resources.displayMetrics.heightPixels * 0.55f).toInt()
        b.scroll.post {
            if (b.scroll.height > maxListHeight) b.scroll.updateLayoutParams { height = maxListHeight }
        }

        var choice = selected
        val density = context.resources.displayMetrics.density
        fun render(filter: String) {
            b.list.removeAllViews()
            options.filter { it.name.contains(filter, ignoreCase = true) }.forEach { option ->
                val row = ItemChoiceBinding.inflate(LayoutInflater.from(context), b.list, false)
                val on = option.id == choice
                row.root.setBackgroundResource(if (on) R.drawable.bg_choice_selected else 0)
                // Languages without a flag keep the same text position.
                row.image.visibility = if (option.image == 0) View.INVISIBLE else View.VISIBLE
                if (option.image != 0) row.image.setImageResource(option.image)
                row.image.clipToOutline = true
                row.image.updateLayoutParams { width = (imageDp * density).toInt(); height = (imageDp * density).toInt() }
                row.name.text = option.name
                row.name.setTextColor(context.getColor(if (on) R.color.text_selected else R.color.text_title))
                row.wave.isVisible = showWave
                row.radio.setImageResource(if (on) R.drawable.ic_radio_on else R.drawable.ic_radio_off)
                row.root.setOnClickListener {
                    choice = option.id
                    onTap(option.id)
                    render(b.search.text?.toString().orEmpty())
                }
                b.list.addView(row.root)
            }
        }
        render("")
        b.search.doAfterTextChanged { render(it?.toString().orEmpty()) }
        b.done.setOnClickListener {
            dialog.dismiss()
            onDone(choice)
        }
        dialog.setOnDismissListener { onClosed() }
        dialog.show()
    }
}

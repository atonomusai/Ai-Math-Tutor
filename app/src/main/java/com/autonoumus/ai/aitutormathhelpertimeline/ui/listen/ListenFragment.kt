package com.autonoumus.ai.aitutormathhelpertimeline.ui.listen

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentToolFormBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormParamBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Voices
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.OptionsSheet
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.ToolConfigs
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale

/**
 * Listen Your Text (Elite tool). Figma has only its tile, so it uses the tool form layout:
 * text card, Language and Speed, and a Listen / Stop button. Reading aloud happens on the
 * phone (Android text-to-speech), free and offline-capable.
 */
@AndroidEntryPoint
class ListenFragment : Fragment() {

    private var _binding: FragmentToolFormBinding? = null
    private val binding get() = _binding!!
    private var tts: TextToSpeech? = null
    private var speaking = false
    private var language = "English"
    private var speed = "1x"
    private val viewModel: ListenViewModel by viewModels()

    private val languageTags = mapOf(
        "English" to "en", "Spanish" to "es", "German" to "de", "French" to "fr", "Italian" to "it",
        "Russian" to "ru", "Portuguese" to "pt", "Arabic" to "ar", "Urdu" to "ur", "Hindi" to "hi",
        "Bengali" to "bn", "Chinese" to "zh", "Japanese" to "ja", "Korean" to "ko", "Turkish" to "tr",
        "Indonesian" to "id", "Persian" to "fa", "Dutch" to "nl", "Polish" to "pl", "Swedish" to "sv",
        "Vietnamese" to "vi", "Thai" to "th",
    )
    private val speeds = listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x")

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentToolFormBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.title.setText(R.string.tool_listen_title_one_line)
        binding.back.setOnClickListener { findNavController().navigateUp() }
        (binding.chips.parent as View).isVisible = false
        binding.inputLabel.setText(R.string.form_text)
        binding.input.setHint(R.string.listen_hint)
        binding.input.filters = arrayOf(InputFilter.LengthFilter(MAX))
        binding.addFromPhoto.isVisible = false
        binding.generate.setText(R.string.listen_play)
        binding.input.doAfterTextChanged { if (!speaking) updateButton() }
        binding.clear.setOnClickListener { stop(); binding.input.text = null }
        com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Links.widenTouch(binding.clear)
        binding.generate.setOnClickListener { if (speaking) stop() else speak() }
        renderParams()
        updateButton()

        tts = TextToSpeech(requireContext()) { status ->
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = setSpeaking(true)
                // Done when the last part finishes (long text is read in several parts).
                override fun onDone(id: String?) { if (id == lastPartId || id == SAMPLE_ID) setSpeaking(false) }
                /** The word being read: highlighted in the text, and how far along it is. */
                override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                    val part = id?.removePrefix("listen_")?.toIntOrNull() ?: return
                    val offset = partStarts.getOrNull(part) ?: return
                    activity?.runOnUiThread { highlight(offset + start, offset + end) }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = setSpeaking(false)
            })
        }
    }

    private fun renderParams() {
        binding.params.removeAllViews()
        addParam(getString(R.string.listen_language), language, ToolConfigs.LANGUAGES, searchable = true) { language = it }
        addParam(getString(R.string.listen_speed), speed, speeds, searchable = false) { speed = it; if (!speaking) previewSpeed(it) }
    }

    private fun addParam(label: String, value: String, options: List<String>, searchable: Boolean, onPick: (String) -> Unit) {
        val row = ItemFormParamBinding.inflate(layoutInflater, binding.params, false)
        row.label.text = label
        row.value.text = value
        row.root.setOnClickListener {
            OptionsSheet.show(requireContext(), label, options, value, searchable, allowOther = false) {
                onPick(it)
                renderParams()
            }
        }
        binding.params.addView(row.root)
    }

    /** Where each spoken part starts in the text, and the id of the last part. */
    private var partStarts: List<Int> = emptyList()
    private var lastPartId: String? = null
    private val wordHighlight by lazy { android.text.style.BackgroundColorSpan(0x66AB58F4) }

    private fun highlight(start: Int, end: Int) {
        val text = _binding?.input?.text ?: return
        if (start < 0 || end > text.length || start >= end) return
        text.removeSpan(wordHighlight)
        text.setSpan(wordHighlight, start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        binding.counter.text = getString(R.string.listen_progress, end * 100 / text.length.coerceAtLeast(1))
    }

    private fun speak() {
        val engine = tts ?: return
        val text = binding.input.text?.toString().orEmpty()
        if (text.isBlank()) return
        // The keyboard would cover half the screen while listening.
        androidx.core.view.WindowCompat.getInsetsController(requireActivity().window, binding.input)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        binding.input.clearFocus()
        val locale = Locale.forLanguageTag(languageTags[language] ?: "en")
        engine.language = locale
        Voices.apply(engine, viewModel.voiceId.value, speed.removeSuffix("x").toFloatOrNull() ?: 1f, locale)
        // Long text is split into chunks the engine accepts.
        val parts = text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1)
        partStarts = parts.runningFold(0) { at, part -> at + part.length }.dropLast(1)
        lastPartId = "listen_${parts.lastIndex}"
        parts.forEachIndexed { i, part ->
            engine.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "listen_$i")
        }
    }

    private fun stop() {
        tts?.stop()
        setSpeaking(false)
    }

    /** A short sample at the chosen speed, so the student hears the difference before listening. */
    private fun previewSpeed(value: String) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(languageTags[language] ?: "en")
        engine.language = locale
        Voices.apply(engine, viewModel.voiceId.value, value.removeSuffix("x").toFloatOrNull() ?: 1f, locale)
        engine.speak(getString(R.string.listen_speed_sample), TextToSpeech.QUEUE_FLUSH, null, SAMPLE_ID)
    }

    private fun setSpeaking(value: Boolean) {
        activity?.runOnUiThread {
            speaking = value
            _binding?.generate?.setText(if (value) R.string.listen_stop else R.string.listen_play)
            if (!value) {
                _binding?.input?.text?.removeSpan(wordHighlight)
                if (_binding != null) updateButton()
            }
        }
    }

    private fun updateButton() {
        val counterText = getString(R.string.form_counter, binding.input.text?.length ?: 0, MAX)
        binding.counter.text = counterText
        binding.clear.isVisible = !binding.input.text.isNullOrEmpty()
        val enabled = binding.input.text?.isNotBlank() == true
        binding.generate.isEnabled = enabled
        binding.generate.setBackgroundResource(if (enabled) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.generate.setTextColor(requireContext().getColor(if (enabled) R.color.black else R.color.cta_disabled_text))
    }

    override fun onDestroyView() {
        tts?.shutdown()
        tts = null
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        /** Read on the phone (no AI cost), so the same 5000 for everyone. */
        const val MAX = 5000
        const val SAMPLE_ID = "speed_sample"
    }
}

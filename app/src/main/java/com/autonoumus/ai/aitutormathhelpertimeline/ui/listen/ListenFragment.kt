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
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentToolFormBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormParamBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.OptionsSheet
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.ToolConfigs
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject
import androidx.lifecycle.lifecycleScope
import com.autonoumus.ai.aitutormathhelpertimeline.core.datastore.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.Voices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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
    @Inject lateinit var preferences: AppPreferences
    private var voiceId: String? = null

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
        binding.input.doAfterTextChanged { updateButton() }
        binding.generate.setOnClickListener { if (speaking) stop() else speak() }
        renderParams()
        updateButton()
        viewLifecycleOwner.lifecycleScope.launch { voiceId = preferences.defaultVoice.first() }

        tts = TextToSpeech(requireContext()) { status ->
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = setSpeaking(true)
                override fun onDone(id: String?) = setSpeaking(false)
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = setSpeaking(false)
            })
        }
    }

    private fun renderParams() {
        binding.params.removeAllViews()
        addParam(getString(R.string.listen_language), language, ToolConfigs.LANGUAGES, searchable = true) { language = it }
        addParam(getString(R.string.listen_speed), speed, speeds, searchable = false) { speed = it }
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

    private fun speak() {
        val engine = tts ?: return
        val text = binding.input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val locale = Locale.forLanguageTag(languageTags[language] ?: "en")
        engine.language = locale
        Voices.apply(engine, voiceId, speed.removeSuffix("x").toFloatOrNull() ?: 1f, locale)
        // Long text is split into chunks the engine accepts.
        text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1).forEachIndexed { i, part ->
            engine.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "listen_$i")
        }
    }

    private fun stop() {
        tts?.stop()
        setSpeaking(false)
    }

    private fun setSpeaking(value: Boolean) {
        activity?.runOnUiThread {
            speaking = value
            _binding?.generate?.setText(if (value) R.string.listen_stop else R.string.listen_play)
        }
    }

    private fun updateButton() {
        val counterText = getString(R.string.form_counter, binding.input.text?.length ?: 0, MAX)
        binding.counter.text = counterText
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
        const val MAX = 5000
    }
}

package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.PendingInput
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentToolFormBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormChipBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormParamBinding
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import javax.inject.Inject

/**
 * Form for Learning Assistant, Content Generator, Language, Essay Helper, Summarizer and
 * Code Enhancer. Generate opens the chat, which sends the text, sub-task and parameters.
 */
@AndroidEntryPoint
class ToolFormFragment : Fragment() {

    @Inject lateinit var pending: PendingInput

    private var _binding: FragmentToolFormBinding? = null
    private val binding get() = _binding!!
    private lateinit var config: ToolConfig
    private var chipIndex = 0
    /** Chosen parameter values per chip: chipIndex -> (key -> value). */
    private val values = mutableMapOf<Int, MutableMap<String, String>>()
    private var photoUri: Uri? = null

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) recognize(uri)
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) photoUri?.let { recognize(it) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentToolFormBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val feature = Feature.fromId(arguments?.getString("featureId").orEmpty()) ?: Feature.LEARNING
        config = ToolConfigs.ALL[feature] ?: ToolConfigs.ALL.getValue(Feature.LEARNING)
        chipIndex = savedInstanceState?.getInt("chip") ?: 0

        binding.title.text = feature.title
        binding.back.setOnClickListener { findNavController().navigateUp() }
        binding.input.filters = arrayOf(InputFilter.LengthFilter(config.maxChars))
        binding.input.doAfterTextChanged { updateCounter() }
        binding.addFromPhoto.setOnClickListener { choosePhotoSource() }
        binding.generate.setOnClickListener { generate(feature) }

        buildChips()
        selectChip(chipIndex)
        updateCounter()
    }

    private fun buildChips() {
        binding.chips.removeAllViews()
        config.chips.forEachIndexed { index, chip ->
            val b = ItemFormChipBinding.inflate(layoutInflater, binding.chips, false)
            b.icon.setImageResource(chip.icon)
            b.label.text = chip.label
            b.root.setOnClickListener { selectChip(index) }
            binding.chips.addView(b.root)
        }
    }

    private fun selectChip(index: Int) {
        chipIndex = index
        val chip = config.chips[index]
        for (i in 0 until binding.chips.childCount) {
            val b = ItemFormChipBinding.bind(binding.chips.getChildAt(i))
            val color = requireContext().getColor(if (i == index) R.color.text_selected else R.color.text_sub)
            b.label.setTextColor(color)
            b.icon.setColorFilter(color)
        }
        binding.inputLabel.setText(chip.inputLabel)
        binding.input.setHint(chip.hint)
        renderParams()
    }

    private fun renderParams() {
        val chip = config.chips[chipIndex]
        val chosen = values.getOrPut(chipIndex) { mutableMapOf() }
        binding.paramsCard.isVisible = chip.params.isNotEmpty()
        binding.params.removeAllViews()
        chip.params.forEach { param ->
            val value = chosen.getOrPut(param.key) { param.options.first() }
            val row = ItemFormParamBinding.inflate(layoutInflater, binding.params, false)
            row.label.text = param.label
            row.value.text = value
            row.root.setOnClickListener {
                OptionsSheet.show(requireContext(), param.label, param.options, value, param.searchable, param.allowOther) { picked ->
                    chosen[param.key] = picked
                    renderParams()
                }
            }
            binding.params.addView(row.root)
        }
    }

    private fun updateCounter() {
        val length = binding.input.text?.length ?: 0
        binding.counter.text = getString(R.string.form_counter, length, config.maxChars)
        val enabled = binding.input.text?.isNotBlank() == true
        binding.generate.isEnabled = enabled
        binding.generate.setBackgroundResource(if (enabled) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.generate.setTextColor(requireContext().getColor(if (enabled) R.color.black else R.color.cta_disabled_text))
    }

    private fun choosePhotoSource() {
        OptionsSheet.show(
            requireContext(),
            getString(R.string.form_scan_photo),
            listOf(getString(R.string.form_take_photo), getString(R.string.form_photo_library)),
            selected = null,
            searchable = false,
            allowOther = false,
        ) { picked ->
            if (picked == getString(R.string.form_take_photo)) {
                val file = File(requireContext().cacheDir, "form_photo_${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.files", file)
                photoUri = uri
                takePhoto.launch(uri)
            } else {
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }

    /** Reads the text in the photo on the phone (ML Kit) and adds it to the input. */
    private fun recognize(uri: Uri) {
        val image = runCatching { InputImage.fromFilePath(requireContext(), uri) }.getOrNull() ?: return
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
            .addOnSuccessListener { result ->
                val b = _binding ?: return@addOnSuccessListener
                val text = result.text.trim()
                if (text.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.form_no_text_found, Toast.LENGTH_SHORT).show()
                } else {
                    val current = b.input.text?.toString().orEmpty()
                    b.input.setText(if (current.isBlank()) text else "$current\n$text")
                    b.input.setSelection(b.input.text?.length ?: 0)
                }
            }
    }

    private fun generate(feature: Feature) {
        val text = binding.input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val chip = config.chips[chipIndex]
        val options = values[chipIndex].orEmpty()
        pending.put(options = options.filterKeys { it != "target_language" })
        findNavController().navigate(
            R.id.chatFragment,
            bundleOf(
                "featureId" to feature.id,
                "subtask" to chip.subtask,
                "prompt" to text,
                "targetLanguage" to options["target_language"],
            ),
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("chip", chipIndex)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

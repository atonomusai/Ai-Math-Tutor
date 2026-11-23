package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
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
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.DocumentReader
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.DialogCropPhotoBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentToolFormBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormChipBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormParamBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemParamOptionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetScanPhotoBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import kotlinx.coroutines.launch

/**
 * Form for Learning Assistant, Content Generator, Language, Essay Helper, Summarizer and
 * Code Enhancer. Generate opens the chat, which sends the text, sub-task and parameters.
 */
@AndroidEntryPoint
class ToolFormFragment : Fragment() {

    private val viewModel: ToolFormViewModel by viewModels()

    private var _binding: FragmentToolFormBinding? = null
    private val binding get() = _binding!!
    private lateinit var config: ToolConfig
    private var chipIndex = 0
    /** Chosen parameter values per chip: chipIndex -> (key -> value). */
    private val values = mutableMapOf<Int, MutableMap<String, String>>()
    private var photoUri: Uri? = null
    /** Key of the Advance Parameters row whose choices are open. */
    private var openParam: String? = null
    private var fileName: String? = null
    private var cropDialog: Dialog? = null
    private var cropBinding: DialogCropPhotoBinding? = null

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readFile(uri)
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.photoChosen(uri)
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) photoUri?.let { viewModel.photoChosen(it) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentToolFormBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val feature = Feature.fromId(arguments?.getString("featureId").orEmpty()) ?: Feature.LEARNING
        config = ToolConfigs.ALL[feature] ?: ToolConfigs.ALL.getValue(Feature.LEARNING)
        val startChip = config.chips.indexOfFirst { it.subtask == arguments?.getString("subtask") }.coerceAtLeast(0)
        chipIndex = savedInstanceState?.getInt("chip") ?: startChip

        binding.title.text = feature.title
        binding.back.setOnClickListener { findNavController().navigateUp() }
        binding.input.filters = arrayOf(InputFilter.LengthFilter(config.maxChars))
        binding.input.doAfterTextChanged { updateCounter() }
        binding.clear.setOnClickListener { binding.input.text = null }
        binding.addFile.setOnClickListener { pickFile.launch(DocumentReader.PICKER_TYPES) }
        binding.addFromPhoto.setOnClickListener { choosePhotoSource() }
        binding.generate.setOnClickListener { generate(feature) }

        buildChips()
        selectChip(chipIndex)
        updateCounter()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.events.collect { onEvent(it) } }
                launch { viewModel.cropPhoto.collect { showCrop(it) } }
                launch { viewModel.recognizing.collect { binding.addFromPhoto.isEnabled = !it } }
            }
        }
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
        binding.addFile.isVisible = chip.allowFile
        openParam = null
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
            val open = openParam == param.key
            row.label.text = param.label
            row.value.text = value
            row.arrow.rotation = if (open) 180f else 0f
            row.row.setOnClickListener {
                openParam = if (open) null else param.key
                renderParams()
            }
            row.options.isVisible = open
            if (open) {
                val pick = { picked: String ->
                    chosen[param.key] = picked
                    openParam = null
                    renderParams()
                }
                // Long lists (languages) show the first few; Search opens the full list.
                val shown = if (param.searchable) {
                    (param.options.take(LANGUAGE_CHIPS) + value).distinct()
                } else {
                    (param.options + value).distinct()
                }
                shown.forEach { option -> row.options.addView(optionChip(option, option == value) { pick(option) }) }
                when {
                    param.searchable -> row.options.addView(optionChip(getString(R.string.form_search), false, search = true) {
                        OptionsSheet.show(requireContext(), param.label, param.options, value, true, param.allowOther) { pick(it) }
                    })
                    param.allowOther -> row.options.addView(optionChip(getString(R.string.form_other), false) {
                        OptionsSheet.askOther(requireContext(), param.label) { pick(it) }
                    })
                }
            }
            binding.params.addView(row.root)
        }
    }

    private fun optionChip(text: String, selected: Boolean, search: Boolean = false, onClick: () -> Unit): View {
        val b = ItemParamOptionBinding.inflate(layoutInflater, null, false)
        b.text.text = text
        b.text.setTextColor(requireContext().getColor(if (selected) R.color.text_selected else R.color.text_transparent))
        b.root.setBackgroundResource(if (selected) R.drawable.bg_param_option_selected else R.drawable.bg_param_option)
        b.icon.isVisible = search
        b.root.setOnClickListener { onClick() }
        return b.root
    }

    /** Explain Concept: the document's text is added to the question box. */
    private fun readFile(uri: Uri) {
        binding.addFileText.setText(R.string.form_reading_file)
        viewModel.readFile(uri)
    }

    private fun onEvent(event: ToolFormEvent) {
        val b = _binding ?: return
        when (event) {
            is ToolFormEvent.FileText -> {
                fileName = event.name
                b.addFileText.text = event.name
                append(event.text, separator = "\n\n")
            }
            ToolFormEvent.FileUnreadable -> {
                b.addFileText.text = fileName ?: getString(R.string.prompt_add_file)
                Toast.makeText(requireContext(), R.string.prompt_file_unreadable, Toast.LENGTH_SHORT).show()
            }
            is ToolFormEvent.PhotoText -> append(event.text, separator = "\n")
            ToolFormEvent.NoTextFound -> Toast.makeText(requireContext(), R.string.form_no_text_found, Toast.LENGTH_SHORT).show()
        }
    }

    private fun append(text: String, separator: String) {
        val current = binding.input.text?.toString().orEmpty()
        binding.input.setText((if (current.isBlank()) text else "$current$separator$text").take(config.maxChars))
        binding.input.setSelection(binding.input.text?.length ?: 0)
    }

    private fun updateCounter() {
        val length = binding.input.text?.length ?: 0
        binding.counter.text = getString(R.string.form_counter, length, config.maxChars)
        binding.clear.isVisible = length > 0
        val enabled = binding.input.text?.isNotBlank() == true
        binding.generate.isEnabled = enabled
        binding.generate.setBackgroundResource(if (enabled) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.generate.setTextColor(requireContext().getColor(if (enabled) R.color.black else R.color.cta_disabled_text))
    }

    /** "Scan photo" sheet (Figma 2148:12236): camera or photo library. */
    private fun choosePhotoSource() {
        val dialog = BottomSheetDialog(requireContext())
        val sheet = SheetScanPhotoBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.takePhoto.setOnClickListener {
            dialog.dismiss()
            val file = File(requireContext().cacheDir, "form_photo_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.files", file)
            photoUri = uri
            takePhoto.launch(uri)
        }
        sheet.photoLibrary.setOnClickListener {
            dialog.dismiss()
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        dialog.show()
    }

    /**
     * Crop screen: the student keeps only the question (drag the frame, rotate), then its text
     * is read. The photo lives in the ViewModel, so the screen survives rotation.
     */
    private fun showCrop(photo: Bitmap?) {
        if (photo == null) {
            cropDialog?.setOnDismissListener(null)
            cropDialog?.dismiss()
            cropDialog = null
            cropBinding = null
            return
        }
        val b = cropBinding ?: DialogCropPhotoBinding.inflate(layoutInflater).also { b ->
            val dialog = Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(b.root)
            dialog.setOnDismissListener { viewModel.cancelCrop() }
            b.cropClose.setOnClickListener { viewModel.cancelCrop() }
            b.cropRotate.setOnClickListener { viewModel.rotateCrop() }
            b.cropUse.setOnClickListener { viewModel.useCrop(b.cropImage.cropArea()) }
            dialog.show()
            cropDialog = dialog
            cropBinding = b
        }
        b.cropImage.setBitmap(photo)
    }

    private fun generate(feature: Feature) {
        val text = binding.input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val chip = config.chips[chipIndex]
        val options = values[chipIndex].orEmpty()
        viewModel.prepareChat(options)
        findNavController().navigate(
            R.id.chatFragment,
            bundleOf(
                "featureId" to feature.id,
                "subtask" to chip.subtask,
                "prompt" to text,
                "targetLanguage" to options[ToolFormViewModel.TARGET_LANGUAGE],
            ),
        )
    }

    private companion object {
        const val LANGUAGE_CHIPS = 7
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("chip", chipIndex)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // The photo stays in the ViewModel; the dialog is rebuilt with the new view.
        cropDialog?.setOnDismissListener(null)
        cropDialog?.dismiss()
        cropDialog = null
        cropBinding = null
        _binding = null
    }
}

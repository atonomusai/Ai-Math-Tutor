package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import com.autonoumus.ai.aitutormathhelpertimeline.databinding.DialogCropPhotoBinding
import android.graphics.Matrix
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.app.Dialog
import android.util.Base64
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.ImageDto
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.OcrRequest
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.ImageUtils
import com.google.android.gms.tasks.Tasks
import androidx.lifecycle.lifecycleScope
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.DocumentText
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemParamOptionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetScanPhotoBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    @Inject lateinit var api: BackendApi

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

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readFile(uri)
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cropThenRecognize(uri)
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) photoUri?.let { cropThenRecognize(it) }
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
        binding.addFile.setOnClickListener { pickFile.launch(DocumentText.PICKER_TYPES) }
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
        val context = requireContext().applicationContext
        binding.addFileText.setText(R.string.form_reading_file)
        viewLifecycleOwner.lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) { DocumentText.displayName(context, uri) }
            val text = withContext(Dispatchers.IO) { DocumentText.read(context, uri) }
            val b = _binding ?: return@launch
            if (text == null) {
                b.addFileText.setText(R.string.prompt_add_file)
                Toast.makeText(context, R.string.prompt_file_unreadable, Toast.LENGTH_SHORT).show()
                return@launch
            }
            fileName = name
            b.addFileText.text = name
            val current = b.input.text?.toString().orEmpty()
            val joined = if (current.isBlank()) text else "$current\n\n$text"
            b.input.setText(joined.take(config.maxChars))
            b.input.setSelection(b.input.text?.length ?: 0)
        }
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
        (sheet.root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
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

    /** Lets the student keep only the question (drag the frame, rotate), then reads its text. */
    private fun cropThenRecognize(uri: Uri) {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val photo = withContext(Dispatchers.IO) {
                ImageUtils.saveForUpload(context.applicationContext, uri)?.let { BitmapFactory.decodeFile(it) }
            } ?: return@launch recognize(uri)
            var bitmap: Bitmap = photo
            val b = DialogCropPhotoBinding.inflate(layoutInflater)
            val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(b.root)
            b.cropImage.setBitmap(bitmap)
            b.cropClose.setOnClickListener { dialog.dismiss() }
            b.cropRotate.setOnClickListener {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(90f) }, true)
                b.cropImage.setBitmap(bitmap)
            }
            b.cropUse.setOnClickListener {
                val cropped = b.cropImage.croppedBitmap() ?: bitmap
                dialog.dismiss()
                viewLifecycleOwner.lifecycleScope.launch {
                    val path = withContext(Dispatchers.IO) { ImageUtils.saveBitmap(context.applicationContext, cropped) }
                    recognize(Uri.fromFile(File(path)))
                }
            }
            dialog.show()
        }
    }

    /**
     * Reads the text in the photo: first on the phone (ML Kit, fast, Latin script), and when that
     * finds nothing (Urdu, Arabic, Chinese, handwriting...) with the backend's Gemini OCR.
     */
    private fun recognize(uri: Uri) {
        val context = requireContext().applicationContext
        binding.addFromPhoto.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val onPhone = withContext(Dispatchers.Default) {
                runCatching {
                    val image = InputImage.fromFilePath(context, uri)
                    Tasks.await(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)).text.trim()
                }.getOrDefault("")
            }
            val text = if (onPhone.length >= MIN_PHONE_TEXT) onPhone else readOnServer(context, uri) ?: onPhone
            val b = _binding ?: return@launch
            b.addFromPhoto.isEnabled = true
            if (text.isBlank()) {
                Toast.makeText(context, R.string.form_no_text_found, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val current = b.input.text?.toString().orEmpty()
            b.input.setText((if (current.isBlank()) text else "$current\n$text").take(config.maxChars))
            b.input.setSelection(b.input.text?.length ?: 0)
        }
    }

    private suspend fun readOnServer(context: android.content.Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val path = ImageUtils.saveForUpload(context, uri) ?: return@runCatching null
            val bytes = File(path).readBytes()
            api.ocr(OcrRequest(ImageDto("image/jpeg", Base64.encodeToString(bytes, Base64.NO_WRAP)))).text.trim()
        }.getOrNull()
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

    private companion object {
        const val LANGUAGE_CHIPS = 7
        /** Fewer characters than this from the phone means "try the server". */
        const val MIN_PHONE_TEXT = 3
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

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
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Links
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PermissionGate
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
import javax.inject.Inject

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
        if (uri != null) {
            // Code Enhancer takes code or text files only (a CV or a PDF is not code).
            if (config.code && !isCodeFile(uri)) {
                Toast.makeText(requireContext(), R.string.form_code_files_only, Toast.LENGTH_LONG).show()
            } else {
                readFile(uri)
            }
        }
    }

    private fun isCodeFile(uri: Uri): Boolean {
        val name = runCatching {
            requireContext().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
        return name.substringAfterLast('.', "").lowercase() in ToolConfigs.CODE_EXTENSIONS
    }

    /** Characters allowed in the box: 1500 free, 5000 PRO. */
    private var maxChars = ToolConfig.FREE_CHARS

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.photoChosen(uri)
    }
    @Inject lateinit var preferences: UserPreferencesRepository

    /** Figma camera permission dialog (2221:12402) before the system camera opens. */
    private val camera = PermissionGate(this, PermissionGate.Kind.CAMERA) { preferences }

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
        maxChars = config.freeChars
        binding.input.filters = arrayOf(InputFilter.LengthFilter(maxChars))
        binding.input.doAfterTextChanged { updateCounter() }
        binding.clear.setOnClickListener { binding.input.text = null }
        Links.widenTouch(binding.clear)
        if (config.code) {
            // Code: monospace, no auto-correct or capitals, indentation kept.
            binding.input.typeface = android.graphics.Typeface.MONOSPACE
            binding.input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            binding.input.setHorizontallyScrolling(false)
        }
        // One attach control (PO): the + in the text box offers photo or document. The file row
        // below only shows the attached document (name, reading progress, remove).
        binding.removeFile.setOnClickListener { viewModel.removeFile() }
        binding.addFromPhoto.setOnClickListener { choosePhotoSource() }
        binding.generate.setOnClickListener { generate(feature) }
        // Clear space between Generate and the keyboard (PO): 16dp normally, more while typing.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.generate) { v, insets ->
            val typing = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
            val margin = (resources.displayMetrics.density * if (typing) 24 else 16).toInt()
            (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.bottomMargin != margin) { lp.bottomMargin = margin; v.layoutParams = lp }
            }
            insets
        }

        buildChips()
        selectChip(chipIndex)
        updateCounter()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.events.collect { onEvent(it) } }
                launch { viewModel.cropPhoto.collect { showCrop(it) } }
                launch { viewModel.recognizing.collect { binding.addFromPhoto.isEnabled = !it } }
                launch { viewModel.file.collect { renderFile(it) } }
                launch {
                    viewModel.pro.collect { pro ->
                        maxChars = if (pro) config.proChars else config.freeChars
                        binding.input.filters = arrayOf(InputFilter.LengthFilter(maxChars))
                        updateCounter()
                    }
                }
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
        binding.modeHelper.isVisible = chip.helper != 0
        if (chip.helper != 0) binding.modeHelper.setText(chip.helper)
        // Bring the selected tab fully into view, so its name is never cut ("Continue w…").
        binding.chips.getChildAt(index)?.let { tab ->
            binding.chipScroll.post {
                val scroll = binding.chipScroll
                val left = tab.left - scroll.paddingLeft - (16 * resources.displayMetrics.density).toInt()
                val right = tab.right - scroll.width + (40 * resources.displayMetrics.density).toInt()
                when {
                    scroll.scrollX > left -> scroll.smoothScrollTo(left.coerceAtLeast(0), 0)
                    scroll.scrollX < right -> scroll.smoothScrollTo(right, 0)
                }
            }
        }
        renderFile(viewModel.file.value)
        openParam = null
        renderParams()
    }

    private fun renderParams() {
        val chip = config.chips[chipIndex]
        val chosen = values.getOrPut(chipIndex) { mutableMapOf() }
        binding.paramsCard.isVisible = chip.params.isNotEmpty()
        binding.params.removeAllViews()
        chip.params.forEach { param ->
            // Language lists start with the phone's language.
            val options = if (param.searchable) deviceLanguageFirst(param.options) else param.options
            val value = chosen.getOrPut(param.key) { options.first() }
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
                    (options.take(LANGUAGE_CHIPS) + value).distinct()
                } else {
                    (options + value).distinct()
                }
                shown.forEach { option -> row.options.addView(optionChip(option, option == value) { pick(option) }) }
                when {
                    param.searchable -> row.options.addView(optionChip(getString(R.string.form_search), false, search = true) {
                        OptionsSheet.show(requireContext(), param.label, options, value, true, param.allowOther) { pick(it) }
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
        // Unselected chips at readable contrast (white 70%), selected in brand purple.
        b.text.setTextColor(requireContext().getColor(if (selected) R.color.text_selected else R.color.text_option))
        b.root.setBackgroundResource(if (selected) R.drawable.bg_param_option_selected else R.drawable.bg_param_option)
        b.icon.isVisible = search
        b.root.setOnClickListener { onClick() }
        return b.root
    }

    private fun readFile(uri: Uri) = viewModel.readFile(uri)

    /** "Interactive Trivia · Beginner", "Translate · Spanish": shown on the student's first message. */
    private fun modeLabel(chip: FormChip, options: Map<String, String>): String {
        val main = chip.params.firstOrNull()?.let { options[it.key] }
        return if (main.isNullOrBlank()) chip.label else "${chip.label} · $main"
    }

    /** The attached file: name, pages read while reading, remove button; errors shown once. */
    private fun renderFile(file: com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt.AttachedFileState) {
        val b = _binding ?: return
        when {
            file.noSpace -> {
                Toast.makeText(requireContext(), R.string.prompt_file_no_space, Toast.LENGTH_LONG).show()
                viewModel.removeFile()
                return
            }
            file.unreadable -> {
                Toast.makeText(requireContext(), R.string.prompt_file_unreadable, Toast.LENGTH_SHORT).show()
                viewModel.removeFile()
                return
            }
        }
        fileName = file.name
        b.addFileText.text = when {
            file.reading && file.totalPages > 0 ->
                getString(R.string.prompt_file_reading_pages, file.name.orEmpty(), "%,d".format(file.pagesRead), "%,d".format(file.totalPages))
            file.reading && file.pagesRead > 0 ->
                getString(R.string.prompt_file_reading_parts, file.name.orEmpty(), "%,d".format(file.pagesRead))
            file.reading -> file.name ?: getString(R.string.form_reading_file)
            file.name != null -> file.name
            else -> getString(R.string.prompt_add_file)
        }
        b.fileProgress.isVisible = file.reading
        b.removeFile.isVisible = file.reading || file.name != null
        b.addFile.isVisible = config.chips[chipIndex].allowFile && (file.reading || file.name != null)
        updateCounter()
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
            is ToolFormEvent.PhotoText -> {
                append(event.text, separator = "\n")
                // A screenshot of an app reads as junk ("6:37 Essay Topic: Write here…"): ask to check it.
                if (event.noisy) Toast.makeText(requireContext(), R.string.form_check_scanned_text, Toast.LENGTH_LONG).show()
            }
            ToolFormEvent.NoTextFound -> Toast.makeText(requireContext(), R.string.form_no_text_found, Toast.LENGTH_SHORT).show()
            ToolFormEvent.AdultContent -> Toast.makeText(requireContext(), R.string.adult_content_blocked, Toast.LENGTH_LONG).show()
        }
    }

    private fun append(text: String, separator: String) {
        val current = binding.input.text?.toString().orEmpty()
        binding.input.setText((if (current.isBlank()) text else "$current$separator$text").take(maxChars))
        binding.input.setSelection(binding.input.text?.length ?: 0)
    }

    private fun updateCounter() {
        val length = binding.input.text?.length ?: 0
        // Free users see what PRO allows: "0/1500 · PRO 5000".
        binding.counter.text = if (maxChars < config.proChars) {
            getString(R.string.form_counter_free, length, maxChars, config.proChars)
        } else {
            getString(R.string.form_counter, length, maxChars)
        }
        binding.clear.isVisible = length > 0
        // A question, or an attached file that has finished reading (the box is optional then).
        val file = viewModel.file.value
        val typed = binding.input.text?.toString()?.trim().orEmpty()
        val enabled = !file.reading && (typed.length >= MIN_CHARS || file.ready)
        binding.generate.isEnabled = enabled
        binding.generate.setBackgroundResource(if (enabled) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.generate.setTextColor(requireContext().getColor(if (enabled) R.color.black else R.color.cta_disabled_text))
        // Says why Generate is off, so the disabled button doesn't look broken.
        binding.generateHint.isVisible = !enabled && !file.reading
        binding.generateHint.setText(if (typed.isEmpty()) needHint() else R.string.form_need_more)
    }

    /** "Scan photo" sheet (Figma 2148:12236): camera or photo library. */
    private fun choosePhotoSource() {
        val dialog = BottomSheetDialog(requireContext())
        val sheet = SheetScanPhotoBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.takePhoto.setOnClickListener {
            dialog.dismiss()
            // The app declares CAMERA, so the system camera can only be opened once it is allowed.
            camera.request { openCamera() }
        }
        sheet.photoLibrary.setOnClickListener {
            dialog.dismiss()
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        sheet.chooseFile.isVisible = config.chips[chipIndex].allowFile
        sheet.chooseFile.setOnClickListener {
            dialog.dismiss()
            // One file per question: a new pick replaces the old one.
            if (!viewModel.file.value.reading) pickFile.launch(DocumentReader.PICKER_TYPES)
        }
        dialog.show()
    }


    private fun openCamera() {
        val file = File(requireContext().cacheDir, "form_photo_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.files", file)
        photoUri = uri
        takePhoto.launch(uri)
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
        val file = viewModel.file.value
        if (text.length < MIN_CHARS && !file.ready) return
        val chip = config.chips[chipIndex]
        val options = values[chipIndex].orEmpty()
        val attachedName = file.name.takeIf { file.ready }
        viewModel.prepareChat(options)
        findNavController().navigate(
            R.id.chatFragment,
            bundleOf(
                "featureId" to feature.id,
                "subtask" to chip.subtask,
                // Only a file: the chosen option works on the whole document (e.g. Book Summarizer).
                // Only a file: the message says what is done with it ("Text Summarizer: attached file").
                "prompt" to text.ifEmpty { getString(R.string.form_use_file_mode, chip.label) },
                "documentOnly" to text.isEmpty(),
                "modeLabel" to modeLabel(chip, options),
                "fileName" to attachedName,
                "targetLanguage" to options[ToolFormViewModel.TARGET_LANGUAGE],
            ),
        )
        // Coming back from the answer shows an empty form (PO); the file was already handed over
        // to the chat. Cleared now, before the form's view state is saved for the back stack.
        binding.input.text = null
    }

    /** "Type a question to continue", "Type a topic to continue", "Paste your code to continue"... */
    private fun needHint(): Int = when (config.chips[chipIndex].inputLabel) {
        R.string.form_topic -> R.string.form_need_topic
        R.string.form_code -> R.string.form_need_code
        R.string.form_concept -> R.string.form_need_concept
        R.string.form_text, R.string.form_book -> R.string.form_need_text
        else -> R.string.form_need_question
    }

    /** The phone's language first in language lists ("Español" users see Spanish first). */
    private fun deviceLanguageFirst(options: List<String>): List<String> {
        val english = java.util.Locale.getDefault().getDisplayLanguage(java.util.Locale.ENGLISH)
        return if (english in options) listOf(english) + (options - english) else options
    }

    private companion object {
        const val LANGUAGE_CHIPS = 7
        /** Shorter input (e.g. "It") gives a useless answer and uses up a question. */
        const val MIN_CHARS = 3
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

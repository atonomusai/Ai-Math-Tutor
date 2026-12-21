package com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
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
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetToolPromptBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.YoutubeLink
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * The start sheet of Browsing Chat, YouTube Summary and File Upload (Figma 2183:12107,
 * 2183:12416, 2184:13943). Ask AI opens the chat with the question, link or document.
 * Show with [ToolPromptSheet.show].
 */
@AndroidEntryPoint
class ToolPromptSheet : BottomSheetDialogFragment() {

    private val viewModel: ToolPromptViewModel by viewModels()

    private var _binding: SheetToolPromptBinding? = null
    private val binding get() = _binding!!
    private val feature by lazy { Feature.fromId(requireArguments().getString(ARG_FEATURE).orEmpty()) ?: Feature.BROWSING }

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.readFile(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetToolPromptBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)

        val isFile = feature == Feature.FILE_UPLOAD
        binding.title.text = feature.title
        when (feature) {
            Feature.YOUTUBE -> {
                binding.description.setText(R.string.prompt_youtube_body)
                binding.label.setText(R.string.prompt_link_label)
                binding.input.setHint(R.string.prompt_youtube_hint)
                binding.input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                binding.input.minHeight = 0
            }
            Feature.FILE_UPLOAD -> {
                binding.description.setText(R.string.prompt_file_body)
                binding.label.setText(R.string.prompt_file_label)
            }
            else -> {
                binding.description.setText(R.string.prompt_browsing_body)
                binding.label.setText(R.string.prompt_text_label)
                binding.input.setHint(R.string.prompt_browsing_hint)
            }
        }
        binding.input.isVisible = !isFile
        // Browsing Chat can also take a file (asked about together with the web), shown under the box.
        val takesFile = isFile || feature == Feature.BROWSING
        binding.addFile.isVisible = takesFile
        binding.input.doAfterTextChanged {
            binding.error.isVisible = false
            updateAsk()
        }
        binding.addFile.setOnClickListener { pickFile.launch(DocumentReader.PICKER_TYPES) }
        binding.removeFile.setOnClickListener { viewModel.removeFile() }
        binding.ask.setOnClickListener { ask() }
        if (!isFile) binding.input.requestFocus()
        updateAsk()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.file.collect { renderFile(it) }
            }
        }
    }

    private fun renderFile(file: AttachedFileState) {
        val hasFile = file.name != null || file.reading
        binding.addFile.isVisible = !hasFile && (feature == Feature.FILE_UPLOAD || feature == Feature.BROWSING)
        binding.fileChip.isVisible = hasFile
        // Big books take a while: show the pages read so far ("Book.pdf · 1,240 / 20,000 pages").
        binding.fileName.text = when {
            file.reading && file.totalPages > 0 ->
                getString(R.string.prompt_file_reading_pages, file.name.orEmpty(), "%,d".format(file.pagesRead), "%,d".format(file.totalPages))
            file.reading && file.pagesRead > 0 ->
                getString(R.string.prompt_file_reading_parts, file.name.orEmpty(), "%,d".format(file.pagesRead))
            else -> file.name
        }
        binding.fileProgress.isVisible = file.reading
        binding.removeFile.isVisible = !file.reading
        if (file.noSpace) {
            binding.error.setText(R.string.prompt_file_no_space)
            binding.error.isVisible = true
        } else if (file.unreadable) {
            binding.error.setText(R.string.prompt_file_unreadable)
            binding.error.isVisible = true
        } else if (file.reading) {
            binding.error.isVisible = false
        }
        updateAsk()
    }

    private fun updateAsk() {
        val file = viewModel.file.value
        val ready = when (feature) {
            Feature.FILE_UPLOAD -> file.ready
            // Text or a finished file is enough.
            Feature.BROWSING -> !file.reading && (!binding.input.text.isNullOrBlank() || file.ready)
            else -> !binding.input.text.isNullOrBlank()
        }
        binding.ask.isEnabled = ready
        binding.ask.setBackgroundResource(if (ready) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.ask.setTextColor(requireContext().getColor(if (ready) R.color.black else R.color.cta_disabled_text))
    }

    private fun ask() {
        val text = binding.input.text?.toString()?.trim().orEmpty()
        val args = when (feature) {
            Feature.YOUTUBE -> {
                val link = YoutubeLink.find(text)
                if (link == null) {
                    binding.error.setText(R.string.prompt_youtube_invalid)
                    binding.error.isVisible = true
                    return
                }
                bundleOf("featureId" to feature.id, "youtubeUrl" to link)
            }
            Feature.FILE_UPLOAD -> {
                viewModel.prepareChat()
                bundleOf(
                    "featureId" to feature.id,
                    "prompt" to getString(R.string.prompt_file_default_question),
                    "fileName" to viewModel.file.value.name,
                )
            }
            else -> {
                val file = viewModel.file.value
                if (file.ready) {
                    viewModel.prepareChat()
                    bundleOf(
                        "featureId" to feature.id,
                        "prompt" to text.ifEmpty { getString(R.string.prompt_file_default_question) },
                        "fileName" to file.name,
                    )
                } else {
                    bundleOf("featureId" to feature.id, "prompt" to text)
                }
            }
        }
        val nav = findNavController()
        dismiss()
        nav.navigate(R.id.chatFragment, args)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_FEATURE = "featureId"
        private const val TAG = "tool_prompt"

        fun show(host: Fragment, feature: Feature) {
            ToolPromptSheet().apply { arguments = bundleOf(ARG_FEATURE to feature.id) }
                .show(host.childFragmentManager, TAG)
        }
    }
}

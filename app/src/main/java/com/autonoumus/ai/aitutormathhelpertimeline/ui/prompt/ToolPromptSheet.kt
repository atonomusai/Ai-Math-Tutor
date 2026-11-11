package com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.PendingInput
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.DocumentText
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetToolPromptBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The start sheet of Browsing Chat, YouTube Summary and File Upload (Figma 2183:12107,
 * 2183:12416, 2184:13943). Ask AI opens the chat with the question, link or document.
 * Show with [ToolPromptSheet.show].
 */
@AndroidEntryPoint
class ToolPromptSheet : BottomSheetDialogFragment() {

    @Inject lateinit var pending: PendingInput

    private var _binding: SheetToolPromptBinding? = null
    private val binding get() = _binding!!
    private val feature by lazy { Feature.fromId(requireArguments().getString(ARG_FEATURE).orEmpty()) ?: Feature.BROWSING }

    private var fileName: String? = null
    private var fileText: String? = null
    private var reading = false

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readFile(uri)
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
        binding.addFile.isVisible = isFile
        binding.input.doAfterTextChanged {
            binding.error.isVisible = false
            updateAsk()
        }
        binding.addFile.setOnClickListener { pickFile.launch(DocumentText.PICKER_TYPES) }
        binding.removeFile.setOnClickListener {
            fileName = null
            fileText = null
            renderFile()
        }
        binding.ask.setOnClickListener { ask() }
        if (!isFile) binding.input.requestFocus()
        updateAsk()
    }

    private fun readFile(uri: Uri) {
        val context = requireContext().applicationContext
        fileName = DocumentText.displayName(context, uri)
        fileText = null
        reading = true
        binding.error.isVisible = false
        renderFile()
        viewLifecycleOwner.lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) { DocumentText.read(context, uri) }
            reading = false
            if (_binding == null) return@launch
            if (text == null) {
                fileName = null
                binding.error.setText(R.string.prompt_file_unreadable)
                binding.error.isVisible = true
            } else {
                fileText = text
            }
            renderFile()
        }
    }

    private fun renderFile() {
        val hasFile = fileName != null
        binding.addFile.isVisible = !hasFile
        binding.fileChip.isVisible = hasFile
        binding.fileName.text = fileName
        binding.fileProgress.isVisible = reading
        binding.removeFile.isVisible = !reading
        updateAsk()
    }

    private fun updateAsk() {
        val ready = when (feature) {
            Feature.FILE_UPLOAD -> fileText != null && !reading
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
                val link = normalizeYoutube(text)
                if (link == null) {
                    binding.error.setText(R.string.prompt_youtube_invalid)
                    binding.error.isVisible = true
                    return
                }
                bundleOf("featureId" to feature.id, "youtubeUrl" to link)
            }
            Feature.FILE_UPLOAD -> {
                pending.put(fileText = fileText)
                bundleOf(
                    "featureId" to feature.id,
                    "prompt" to getString(R.string.prompt_file_default_question),
                    "fileName" to fileName,
                )
            }
            else -> bundleOf("featureId" to feature.id, "prompt" to text)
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

        /** Links such as youtube.com/watch?v=..., youtu.be/..., youtube.com/shorts/... */
        val YOUTUBE_LINK = Regex(
            """(https?://)?(www\.|m\.)?(youtube\.com/(watch\?v=|shorts/|live/)|youtu\.be/)[A-Za-z0-9_\-]{6,}[^\s]*""",
        )

        /** First YouTube link in [text], as an https link (what the backend expects), or null. */
        fun normalizeYoutube(text: String): String? {
            val found = YOUTUBE_LINK.find(text)?.value ?: return null
            return "https://" + found.removePrefix("https://").removePrefix("http://")
        }

        fun show(host: Fragment, feature: Feature) {
            ToolPromptSheet().apply { arguments = bundleOf(ARG_FEATURE to feature.id) }
                .show(host.childFragmentManager, TAG)
        }
    }
}

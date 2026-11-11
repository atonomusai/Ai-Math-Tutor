package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.FeatureGroup
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.ImageUtils
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentChatBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.autonoumus.ai.aitutormathhelpertimeline.core.datastore.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.Voices

/**
 * Chat screen for AI Tutor, Scan & Solve results and every tool (Figma "AI - Tutor & Maths Helper"
 * and "General"). Open with navigate(R.id.chatFragment, bundleOf("featureId" to "...", ...)).
 */
@AndroidEntryPoint
class ChatFragment : Fragment(), ChatActions {

    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ChatViewModel by viewModels()
    @Inject lateinit var preferences: AppPreferences
    /** Reading voice chosen in Settings > Change Voice. */
    private var voiceId: String? = null
    private lateinit var adapter: ChatAdapter
    private var tts: TextToSpeech? = null
    private var toastJob: Job? = null

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) ImageUtils.saveForUpload(requireContext(), uri)?.let { path ->
            viewModel.attachPhoto(path)
            viewModel.send(binding.input.text.toString())
            binding.input.text = null
        }
    }

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) {
            binding.input.append(if (binding.input.text.isNullOrEmpty()) text else " $text")
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val feature = viewModel.feature
        // AI Tutor and Santa AI use the avatar header; tools and scans the centred title.
        val isPersona = feature == Feature.AI_TUTOR || feature == Feature.SANTA
        binding.headerTutor.isVisible = isPersona
        binding.headerTool.isVisible = !isPersona
        binding.toolTitle.text = feature.title
        binding.tutorAvatar.clipToOutline = true
        if (feature == Feature.SANTA) {
            binding.tutorAvatar.setImageResource(R.drawable.img_tool_santa)
            binding.tutorAvatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            val pad = (4 * resources.displayMetrics.density).toInt()
            binding.tutorAvatar.setPadding(pad, pad, pad, pad)
            binding.tutorName.setText(R.string.tool_santa_title)
        }
        binding.chipScanNew.isVisible = feature.group == FeatureGroup.SCAN
        binding.chips.isVisible = feature.group == FeatureGroup.SCAN
        binding.chipExplain.setOnClickListener { viewModel.send(getString(R.string.chat_prompt_explain)) }
        binding.chipSimilar.setOnClickListener { viewModel.send(getString(R.string.chat_prompt_similar)) }

        val back = View.OnClickListener { findNavController().navigateUp() }
        binding.backTutor.setOnClickListener(back)
        binding.backTool.setOnClickListener(back)
        binding.bookmark.setOnClickListener { viewModel.toggleBookmark() }
        binding.share.setOnClickListener { shareText(viewModel.shareText()) }
        binding.chipScanNew.setOnClickListener { findNavController().navigate(R.id.scanSolveFragment) }

        adapter = ChatAdapter(this)
        binding.messages.layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = false }
        binding.messages.adapter = adapter
        binding.messages.itemAnimator = null // smooth streaming

        binding.input.doAfterTextChanged { updateActionButton() }
        updateActionButton()
        binding.action.setOnClickListener {
            val text = binding.input.text.toString()
            if (text.isBlank()) startVoiceTyping() else {
                viewModel.send(text)
                binding.input.text = null
            }
        }
        binding.add.setOnClickListener {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.items.collect { list ->
                        updateFollowUpChips(list)
                        val atBottom = !binding.messages.canScrollVertically(1)
                        adapter.submitList(list) {
                            if (atBottom || list.lastOrNull() is ChatItem.User) {
                                binding.messages.scrollToPosition((list.size - 1).coerceAtLeast(0))
                            }
                        }
                    }
                }
                launch { preferences.defaultVoice.collect { voiceId = it } }
                launch {
                    viewModel.bookmarked.collect { saved ->
                        binding.bookmark.setColorFilter(requireContext().getColor(if (saved) R.color.text_selected else R.color.icon_default))
                    }
                }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            is ChatUiEvent.Toast -> showToast(getString(event.textRes))
                            ChatUiEvent.OpenPurchase -> findNavController().navigate(R.id.purchaseFragment)
                        }
                    }
                }
            }
        }
    }

    /** "Explain it" / "Similar Question" appear under a finished answer (Figma Browsing Chat, File Upload). */
    private fun updateFollowUpChips(list: List<ChatItem>) {
        val feature = viewModel.feature
        val followUps = feature == Feature.BROWSING || feature == Feature.YOUTUBE ||
            feature == Feature.FILE_UPLOAD || feature.group == FeatureGroup.AI_TOOLS
        val last = list.lastOrNull()
        val show = followUps && last is ChatItem.Ai && !last.streaming && !last.error
        binding.chipExplain.isVisible = show
        binding.chipSimilar.isVisible = show
        binding.chips.isVisible = show || feature.group == FeatureGroup.SCAN
    }

    private fun updateActionButton() {
        val hasText = !binding.input.text.isNullOrBlank()
        binding.action.setImageResource(if (hasText) R.drawable.ic_send_black else R.drawable.ic_mic_black)
        // Santa AI's send button is a red pill (Figma 2183:11900).
        if (viewModel.feature == Feature.SANTA) {
            val density = resources.displayMetrics.density
            binding.action.layoutParams = binding.action.layoutParams.apply { width = ((if (hasText) 68 else 40) * density).toInt() }
            binding.action.setBackgroundResource(if (hasText) R.drawable.bg_send_santa else R.drawable.bg_circle_white)
            if (hasText) binding.action.setColorFilter(requireContext().getColor(R.color.white)) else binding.action.clearColorFilter()
        }
        binding.action.contentDescription = getString(if (hasText) R.string.cd_send else R.string.cd_mic)
    }

    private fun startVoiceTyping() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        runCatching { speech.launch(intent) }
    }

    // --- answer actions ---

    override fun onListen(item: ChatItem.Ai) {
        val text = MarkdownLite.render(item.text).toString()
        val engine = tts
        if (engine == null) {
            tts = TextToSpeech(requireContext()) { status ->
                if (status == TextToSpeech.SUCCESS) tts?.let { Voices.apply(it, voiceId); it.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer") }
            }
        } else if (engine.isSpeaking) {
            engine.stop()
        } else {
            Voices.apply(engine, voiceId)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer")
        }
    }

    override fun onForward(item: ChatItem.Ai) = shareText(MarkdownLite.render(item.text).toString())

    override fun onCopy(item: ChatItem.Ai) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("answer", MarkdownLite.render(item.text).toString()))
        showToast(getString(R.string.chat_copied))
    }

    override fun onRegenerate(item: ChatItem.Ai) = viewModel.regenerate(item)

    override fun onFeedback(item: ChatItem.Ai, value: Int) = viewModel.setFeedback(item, value)

    override fun onReport(item: ChatItem.Ai) = showToast(getString(R.string.chat_reported))

    override fun onSuggestion(text: String) = viewModel.send(text)

    private fun shareText(text: String) {
        if (text.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null))
    }

    /** Figma toast pill, shown for 2 seconds. */
    private fun showToast(text: String) {
        binding.toastText.text = text
        toastJob?.cancel()
        toastJob = viewLifecycleOwner.lifecycleScope.launch {
            binding.toast.animate().alpha(1f).setDuration(150).start()
            delay(2000)
            binding.toast.animate().alpha(0f).setDuration(200).start()
        }
    }

    override fun onDestroyView() {
        tts?.shutdown()
        tts = null
        super.onDestroyView()
        _binding = null
    }
}

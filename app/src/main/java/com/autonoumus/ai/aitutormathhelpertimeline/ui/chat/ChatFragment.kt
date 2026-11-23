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
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.os.bundleOf
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.FeatureGroup
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Sheets
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.ImageUtils
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentChatBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetReviewBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetMessageActionsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemMessageActionBinding
import kotlinx.coroutines.flow.first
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
        // When the keyboard opens the list gets shorter: keep the latest message in view.
        binding.messages.addOnLayoutChangeListener { view, _, _, _, bottom, _, _, _, oldBottom ->
            val list = view as androidx.recyclerview.widget.RecyclerView
            val count = list.adapter?.itemCount ?: 0
            if (bottom < oldBottom && count > 0) list.post { list.scrollToPosition(count - 1) }
        }
        binding.messages.adapter = adapter
        binding.messages.itemAnimator = null // smooth streaming

        collapsedBar.clone(binding.inputBar)
        binding.input.doAfterTextChanged { updateActionButton() }
        binding.input.setOnFocusChangeListener { _, _ -> updateActionButton() }
        updateActionButton()
        binding.action.setOnClickListener { startVoiceTyping() }
        binding.send.setOnClickListener {
            val text = binding.input.text.toString()
            if (text.isNotBlank()) {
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
                            is ChatUiEvent.LimitReached -> Sheets.limitReached(requireContext(), event.resetAt) {
                                findNavController().navigate(R.id.purchaseFragment)
                            }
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
            feature == Feature.FILE_UPLOAD || feature.group == FeatureGroup.AI_TOOLS || feature.group == FeatureGroup.SCAN
        val last = list.lastOrNull()
        val show = followUps && last is ChatItem.Ai && !last.streaming && !last.error
        binding.chipExplain.isVisible = show
        binding.chipSimilar.isVisible = show
        binding.chips.isVisible = show || feature.group == FeatureGroup.SCAN
    }

    private val collapsedBar = ConstraintSet()

    /**
     * Resting: + | hint | mic. Typing (focused or has text): handle on top, the text on its own
     * line, + on the left, mic and the send pill on the right (Figma 2190:10220). Send is brand
     * purple, red for Santa AI (2183:11900).
     */
    private fun updateActionButton() {
        val bar = binding.inputBar
        val hasText = !binding.input.text.isNullOrBlank()
        val typing = hasText || binding.input.hasFocus()
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val set = ConstraintSet().apply { clone(collapsedBar) }
        if (typing) {
            set.setVisibility(R.id.inputHandle, View.VISIBLE)
            set.setVisibility(R.id.send, View.VISIBLE)
            set.clear(R.id.input)
            set.constrainWidth(R.id.input, 0)
            set.constrainHeight(R.id.input, ConstraintSet.WRAP_CONTENT)
            set.connect(R.id.input, ConstraintSet.TOP, R.id.inputHandle, ConstraintSet.BOTTOM, dp(4))
            set.connect(R.id.input, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
            set.connect(R.id.input, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
            set.connect(R.id.input, ConstraintSet.BOTTOM, R.id.add, ConstraintSet.TOP, dp(14))
            set.setMargin(R.id.input, ConstraintSet.START, dp(12))
            set.setMargin(R.id.input, ConstraintSet.END, dp(12))
        }
        set.applyTo(bar)
        binding.input.minHeight = dp(if (typing) 24 else 40)
        // Side gaps are 12dp margins on the buttons (Figma), so only top/bottom padding changes here.
        bar.setPadding(0, dp(if (typing) 10 else 12), 0, dp(if (typing) 12 else 28))
        binding.send.isEnabled = hasText
        binding.send.alpha = if (hasText) 1f else 0.5f
        val santa = viewModel.feature == Feature.SANTA
        binding.send.setBackgroundResource(if (santa) R.drawable.bg_send_santa else R.drawable.bg_send_brand)
        if (santa) binding.send.setColorFilter(requireContext().getColor(R.color.white)) else binding.send.clearColorFilter()
    }

    private fun startVoiceTyping() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        runCatching { speech.launch(intent) }
    }

    // --- answer actions ---

    /** Reads an answer aloud; tapping again (or Pause) stops it. The card shows a small player meanwhile. */
    override fun onListen(item: ChatItem.Ai) {
        val text = MarkdownLite.render(item.text).toString()
        val engine = tts
        if (engine != null && adapter.speakingKey == item.key) {
            engine.stop()
            adapter.speakingKey = null
            return
        }
        fun speak(e: TextToSpeech) {
            Voices.apply(e, voiceId, locale = androidx.core.os.ConfigurationCompat.getLocales(resources.configuration)[0])
            // Long answers are split into pieces the engine accepts.
            val pieces = text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1)
            pieces.forEachIndexed { i, piece ->
                val id = if (i == pieces.lastIndex) "${item.key}|end" else "${item.key}|$i"
                e.speak(piece, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
            }
            adapter.speakingKey = item.key
        }
        if (engine == null) {
            tts = TextToSpeech(requireContext()) { status ->
                val created = tts ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) return@TextToSpeech
                created.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId?.endsWith("|end") == true) activity?.runOnUiThread { if (_binding != null) adapter.speakingKey = null }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        activity?.runOnUiThread { if (_binding != null) adapter.speakingKey = null }
                    }
                })
                speak(created)
            }
        } else {
            speak(engine)
        }
    }

    /** Long-press menu (Figma 2183:10251). */
    override fun onLongPress(item: ChatItem.Ai) {
        val context = requireContext()
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(context)
        val sheet = SheetMessageActionsBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        fun paintFeedback(value: Int) {
            sheet.great.setBackgroundResource(if (value == 1) R.drawable.bg_choice_selected else R.drawable.bg_round_12)
            sheet.greatIcon.setImageResource(if (value == 1) R.drawable.ic_action_like_on else R.drawable.ic_action_like)
            sheet.greatText.setTextColor(context.getColor(if (value == 1) R.color.text_selected else R.color.text_title))
            sheet.nah.setBackgroundResource(if (value == -1) R.drawable.bg_choice_selected else R.drawable.bg_round_12)
            sheet.nahIcon.setImageResource(if (value == -1) R.drawable.ic_action_dislike_on else R.drawable.ic_action_dislike)
            sheet.nahText.setTextColor(context.getColor(if (value == -1) R.color.text_selected else R.color.text_title))
        }
        paintFeedback(item.feedback)
        sheet.great.setOnClickListener { paintFeedback(1); onFeedback(item, 1); dialog.dismiss() }
        sheet.nah.setOnClickListener { paintFeedback(-1); onFeedback(item, -1); dialog.dismiss() }
        val rows = listOf(
            Triple(R.drawable.ic_action_copy, R.string.msg_copy) { onCopy(item) },
            Triple(R.drawable.ic_action_forward, R.string.msg_share) { onForward(item) },
            Triple(R.drawable.ic_set_file, R.string.msg_export) {
                pendingExport = MarkdownLite.render(item.text).toString()
                exportAnswer.launch("${viewModel.feature.title.replace(' ', '_')}_answer.txt")
            },
            Triple(R.drawable.ic_action_reload, R.string.msg_regenerate) { onRegenerate(item) },
            Triple(R.drawable.ic_volume, R.string.msg_listen) { onListen(item) },
            Triple(R.drawable.ic_longer, R.string.msg_longer) { viewModel.send(getString(R.string.msg_prompt_longer)) },
            Triple(R.drawable.ic_shorter, R.string.msg_shorter) { viewModel.send(getString(R.string.msg_prompt_shorter)) },
            Triple(R.drawable.ic_action_flag, R.string.msg_report) { onReport(item) },
        )
        // Regenerate only applies to the latest answer.
        rows.filter { it.second != R.string.msg_regenerate || item.isLast }.forEach { (icon, label, action) ->
            val row = ItemMessageActionBinding.inflate(layoutInflater, sheet.actions, false)
            row.icon.setImageResource(icon)
            row.label.setText(label)
            row.root.setOnClickListener {
                dialog.dismiss()
                action()
            }
            sheet.actions.addView(row.root)
        }
        dialog.show()
    }

    private var pendingExport: String? = null
    private val exportAnswer = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = pendingExport ?: return@registerForActivityResult
        pendingExport = null
        if (uri != null) {
            runCatching {
                requireContext().contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            }.onSuccess { showToast(getString(R.string.msg_exported)) }
        }
    }

    override fun onForward(item: ChatItem.Ai) = shareText(MarkdownLite.render(item.text).toString())

    override fun onCopy(item: ChatItem.Ai) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("answer", MarkdownLite.render(item.text).toString()))
        showToast(getString(R.string.chat_copied))
        askForReviewOnce()
    }

    /** "Thanks for using" sheet (Figma 2181:6539), shown the first time an answer is copied. */
    private fun askForReviewOnce() {
        viewLifecycleOwner.lifecycleScope.launch {
            if (preferences.reviewAsked.first()) return@launch
            preferences.setReviewAsked()
            val context = context ?: return@launch
            val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(context)
            val b = SheetReviewBinding.inflate(layoutInflater)
            dialog.setContentView(b.root)
            (b.root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            b.letsGo.setOnClickListener {
                dialog.dismiss()
                val id = context.packageName
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$id"))) }
                    .onFailure { runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$id"))) } }
            }
            b.later.paintFlags = b.later.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            b.later.setOnClickListener { dialog.dismiss() }
            dialog.show()
        }
    }

    override fun onRegenerate(item: ChatItem.Ai) = viewModel.regenerate(item)

    override fun onFeedback(item: ChatItem.Ai, value: Int) {
        viewModel.setFeedback(item, value)
        if (value == -1) askHowToImprove()
    }

    /** Thumbs-down: "How can I improve?" (sad owl). Share Feedback opens the support message form. */
    private fun askHowToImprove() {
        val context = context ?: return
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(context)
        val b = SheetReviewBinding.inflate(layoutInflater)
        dialog.setContentView(b.root)
        (b.root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        b.image.setImageResource(R.drawable.img_owl_sad)
        b.title.setText(R.string.improve_title)
        b.body.setText(R.string.improve_body)
        b.letsGo.setText(R.string.improve_share)
        b.later.setText(R.string.improve_later)
        b.later.paintFlags = b.later.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        b.letsGo.setOnClickListener {
            dialog.dismiss()
            findNavController().navigate(R.id.requestFeatureFragment, bundleOf("mode" to "support"))
        }
        b.later.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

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

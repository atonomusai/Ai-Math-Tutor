package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.os.bundleOf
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
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentChatBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemMessageActionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetMessageActionsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetReviewBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeatureGroup
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Sheets
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Voices
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Chat screen for AI Tutor, Scan & Solve results and every tool (Figma "AI - Tutor & Maths Helper"
 * and "General"). Open with navigate(R.id.chatFragment, bundleOf("featureId" to "...", ...)).
 */
@AndroidEntryPoint
class ChatFragment : Fragment(), ChatActions {

    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ChatViewModel by viewModels()
    private lateinit var adapter: ChatAdapter
    private var readAloud: ReadAloud? = null
    private var toastJob: Job? = null

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.sendPhoto(uri, binding.input.text.toString())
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
        viewModel.youLabel = getString(R.string.chat_you)
        viewModel.sourcesLabel = getString(R.string.chat_sources)
        binding.chipScanNew.isVisible = feature.group == FeatureGroup.SCAN
        binding.chips.isVisible = feature.group == FeatureGroup.SCAN
        if (feature == Feature.SCAN_TRANSLATE) binding.chipScanNewText.setText(R.string.chat_scan_new_text)
        // Follow-up chips that fit the tool (code, summaries, writing), not "Similar Question" everywhere.
        val (first, second) = followUps(feature)
        binding.chipExplainText.setText(first.first)
        binding.chipSimilarText.setText(second?.first ?: first.first)
        binding.chipExplain.setOnClickListener { viewModel.send(getString(first.second)) }
        binding.chipSimilar.setOnClickListener { second?.let { viewModel.send(getString(it.second)) } }
        hasSecondChip = second != null
        // Dictating code rarely works: no mic in Code Enhancer.
        binding.action.isVisible = feature != Feature.CODE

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
        readAloud = ReadAloud(requireContext()) { key, paused -> if (_binding != null) adapter.setPlayer(key, paused) }
        binding.messages.itemAnimator = null // smooth streaming

        collapsedBar.clone(binding.inputBar)
        binding.input.doAfterTextChanged { updateActionButton() }
        binding.input.setOnFocusChangeListener { _, _ -> updateActionButton() }
        updateActionButton()
        setUpKeyboardSwipe()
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
                launch {
                    // Save and share wait until there is an answer to save or share.
                    viewModel.busy.collect { busy ->
                        listOf(binding.bookmark, binding.share).forEach { it.isEnabled = !busy; it.alpha = if (busy) 0.4f else 1f }
                    }
                }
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
                            ChatUiEvent.AskForReview -> askGooglePlayReview()
                            is ChatUiEvent.TimedOut -> viewModel.showAnswerError(event.answerId, getString(R.string.chat_timeout))
                            is ChatUiEvent.ShortAnswer -> viewModel.showAnswerError(event.answerId, getString(R.string.chat_cut_off))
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
        // 8dp gap after "Scan new question"; none when Explain it is the first chip in the row.
        (binding.chipExplain.layoutParams as android.view.ViewGroup.MarginLayoutParams).let { lp ->
            val start = if (binding.chipScanNew.isVisible) (8 * resources.displayMetrics.density).toInt() else 0
            if (lp.marginStart != start) { lp.marginStart = start; binding.chipExplain.layoutParams = lp }
        }
        binding.chipSimilar.isVisible = show && hasSecondChip
        binding.chips.isVisible = show || feature.group == FeatureGroup.SCAN
    }

    private var hasSecondChip = true

    /** (label, prompt) of the two follow-up chips for [feature]; the second may be missing. */
    private fun followUps(feature: Feature): Pair<Pair<Int, Int>, Pair<Int, Int>?> = when (feature) {
        Feature.CODE -> (R.string.chat_chip_explain_code to R.string.chat_prompt_explain_code) to
            (R.string.chat_chip_comments to R.string.chat_prompt_comments)
        Feature.SUMMARIZER, Feature.FILE_UPLOAD, Feature.YOUTUBE -> (R.string.chat_chip_key_points to R.string.chat_prompt_key_points) to
            (R.string.chat_chip_flashcards to R.string.chat_prompt_flashcards)
        Feature.CONTENT, Feature.ESSAY -> (R.string.msg_shorter to R.string.msg_prompt_shorter) to
            (R.string.msg_longer to R.string.msg_prompt_longer)
        Feature.LANGUAGE -> (R.string.chat_chip_explain_changes to R.string.chat_prompt_explain_changes) to null
        Feature.SCAN_TRANSLATE -> (R.string.chat_chip_explain to R.string.chat_prompt_explain_text) to null
        else -> (R.string.chat_chip_explain to R.string.chat_prompt_explain) to
            (R.string.chat_chip_similar to R.string.chat_prompt_similar)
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
        // Dimmed and not tappable until there is text (PO); full colour once something is typed.
        binding.send.isEnabled = hasText
        binding.send.alpha = if (hasText) 1f else 0.35f
        val santa = viewModel.feature == Feature.SANTA
        binding.send.setBackgroundResource(if (santa) R.drawable.bg_send_santa else R.drawable.bg_send_brand)
        binding.send.clearColorFilter() // Figma: black arrow on both pills
    }

    private fun startVoiceTyping() {
        // The app's language, not always English (US).
        val locale = androidx.core.os.ConfigurationCompat.getLocales(resources.configuration)[0] ?: java.util.Locale.getDefault()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
        runCatching { speech.launch(intent) }
    }

    // --- answer actions ---

    /** Speaker button: reads an answer aloud from the start; tapping it again stops. The card shows a small player meanwhile. */
    override fun onListen(item: ChatItem.Ai) {
        val player = readAloud ?: return
        if (player.key == item.key) {
            player.stop()
            return
        }
        val text = MarkdownLite.render(item.text).toString()
        val locale = androidx.core.os.ConfigurationCompat.getLocales(resources.configuration)[0]
        player.play(item.key, text) { engine -> Voices.apply(engine, viewModel.voiceId.value, locale = locale) }
    }

    /** Pause button on the player: pauses, and plays again from the word where it stopped. */
    override fun onPauseResume(item: ChatItem.Ai) {
        val player = readAloud ?: return
        if (player.key == item.key) player.togglePause()
    }

    /**
     * Swipe down on the typing bar or the text field closes the keyboard (the handle on top shows
     * it can be dragged); swipe up opens it. Taps, text selection and the buttons work as before.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun setUpKeyboardSwipe() {
        val minSwipe = SWIPE_DP * resources.displayMetrics.density
        fun swipeListener(consumeAll: Boolean) = object : View.OnTouchListener {
            private var startX = 0f
            private var startY = 0f
            private var done = false

            override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> { startX = e.rawX; startY = e.rawY; done = false }
                    android.view.MotionEvent.ACTION_MOVE -> if (!done) {
                        val dy = e.rawY - startY
                        val dx = e.rawX - startX
                        val vertical = kotlin.math.abs(dy) > minSwipe && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.5f
                        // Long text in the field scrolls first; the swipe closes the keyboard once it is at the top.
                        val fieldScrolls = v === binding.input && dy > 0 && binding.input.canScrollVertically(-1)
                        if (vertical && !fieldScrolls) {
                            done = true
                            if (dy > 0) hideKeyboard() else showKeyboard()
                            // Cancel the press so the field doesn't also treat it as a tap or a selection.
                            val cancel = android.view.MotionEvent.obtain(e).apply { action = android.view.MotionEvent.ACTION_CANCEL }
                            if (v === binding.input) binding.input.onTouchEvent(cancel)
                            cancel.recycle()
                        }
                    }
                }
                return done || consumeAll
            }
        }
        // The bar itself has no action, so it takes the whole gesture; the field only takes swipes.
        binding.inputBar.setOnTouchListener(swipeListener(consumeAll = true))
        binding.input.setOnTouchListener(swipeListener(consumeAll = false))
    }

    private fun hideKeyboard() {
        val window = activity?.window ?: return
        androidx.core.view.WindowCompat.getInsetsController(window, binding.input)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        binding.input.clearFocus() // back to the resting bar when there is no text
    }

    private fun showKeyboard() {
        val window = activity?.window ?: return
        binding.input.requestFocus()
        androidx.core.view.WindowCompat.getInsetsController(window, binding.input)
            .show(androidx.core.view.WindowInsetsCompat.Type.ime())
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
        if (uri != null) viewModel.exportAnswer(uri, text)
    }

    /** Share one answer: the question, the answer as clean text, and where it came from. */
    override fun onForward(item: ChatItem.Ai) {
        val list = adapter.currentList
        val question = list.subList(0, list.indexOfFirst { it.key == item.key }.coerceAtLeast(0))
            .lastOrNull { it is ChatItem.User } as? ChatItem.User
        val body = MarkdownLite.plain(item.text)
        val link = "https://play.google.com/store/apps/details?id=${requireContext().packageName}"
        val text = buildString {
            if (question != null && question.text.isNotBlank()) append("Q: ").append(MarkdownLite.mathOnly(question.text)).append("\n\n")
            append(body).append("\n\n").append(getString(R.string.share_via, link))
        }
        shareText(text)
    }

    override fun onRetry(item: ChatItem.Ai) = viewModel.retry(item)

    override fun onCopy(item: ChatItem.Ai) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("answer", MarkdownLite.render(item.text).toString()))
        showToast(getString(R.string.chat_copied))
    }

    /**
     * Google Play's own review card, after the first answer the student liked. No question of our
     * own before it (Play policy: don't ask whether people enjoy the app before the review flow).
     */
    private fun askGooglePlayReview() {
        val activity = activity ?: return
        val manager = com.google.android.play.core.review.ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (request.isSuccessful && isAdded) manager.launchReviewFlow(activity, request.result)
        }
    }

    override fun onRegenerate(item: ChatItem.Ai) = viewModel.regenerate(item)

    override fun onFeedback(item: ChatItem.Ai, value: Int) {
        viewModel.setFeedback(item, value)
        if (value == -1) askHowToImprove(item)
    }

    /**
     * Thumbs-down: "How can I improve?" with quick reasons (one tap sends it) and Share Feedback for
     * a written message. Neutral owl: no guilt for a simple question.
     */
    private fun askHowToImprove(item: ChatItem.Ai) {
        val context = context ?: return
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(context)
        val b = SheetReviewBinding.inflate(layoutInflater)
        dialog.setContentView(b.root)
        (b.root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        b.image.setImageResource(R.drawable.img_owl_confused)
        b.title.setText(R.string.improve_title)
        b.body.setText(R.string.improve_body)
        b.letsGo.setText(R.string.improve_share)
        b.later.setText(R.string.improve_later)
        b.later.paintFlags = b.later.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        b.reasons.isVisible = true
        listOf(b.reasonWrong to R.string.improve_wrong, b.reasonIrrelevant to R.string.improve_irrelevant,
            b.reasonIgnored to R.string.improve_ignored, b.reasonLong to R.string.improve_too_long).forEach { (view, label) ->
            view.setText(label)
            view.setOnClickListener {
                dialog.dismiss()
                viewModel.sendDislikeReason(item, getString(label))
                showToast(getString(R.string.chat_feedback_thanks))
            }
        }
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
        readAloud?.shutdown()
        readAloud = null
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        /** How far a finger must move on the typing bar to open or close the keyboard. */
        const val SWIPE_DP = 24
    }
}

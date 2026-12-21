package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatAiBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatSuggestionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatUserBubbleBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatUserBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatWelcomeBinding
import java.io.File

/** What the answer card buttons do. */
interface ChatActions {
    fun onListen(item: ChatItem.Ai)
    /** Pause button on the read-aloud player: pause or continue. */
    fun onPauseResume(item: ChatItem.Ai)
    fun onForward(item: ChatItem.Ai)
    fun onCopy(item: ChatItem.Ai)
    fun onRegenerate(item: ChatItem.Ai)
    fun onFeedback(item: ChatItem.Ai, value: Int)
    fun onReport(item: ChatItem.Ai)
    fun onSuggestion(text: String)
    /** Long press on an answer: Helpful / Not helpful and the actions menu. */
    fun onLongPress(item: ChatItem.Ai)
    /** Try again on a failed answer. */
    fun onRetry(item: ChatItem.Ai)
}

class ChatAdapter(private val actions: ChatActions) :
    ListAdapter<ChatItem, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is ChatItem.Welcome -> TYPE_WELCOME
        is ChatItem.User -> if ((getItem(position) as ChatItem.User).bubble) TYPE_BUBBLE else TYPE_USER
        is ChatItem.Ai -> TYPE_AI
        is ChatItem.Suggestion -> TYPE_SUGGESTION
    }

    /** Key of the answer being read aloud; its card shows the small player. */
    var speakingKey: String? = null
        private set

    /** The player is paused: its button shows Play. */
    private var speakingPaused = false

    fun setPlayer(key: String?, paused: Boolean) {
        if (speakingKey == key && speakingPaused == paused) return
        val old = speakingKey
        speakingKey = key
        speakingPaused = paused
        currentList.forEachIndexed { i, item -> if (item.key == old || item.key == key) notifyItemChanged(i) }
    }

    /** Interactive Trivia choices per answer: answer key -> (question index -> letter). */
    private val quizPicks = mutableMapOf<String, MutableMap<Int, Char>>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_WELCOME -> WelcomeHolder(ItemChatWelcomeBinding.inflate(inflater, parent, false))
            TYPE_USER -> UserHolder(ItemChatUserBinding.inflate(inflater, parent, false))
            TYPE_BUBBLE -> BubbleHolder(ItemChatUserBubbleBinding.inflate(inflater, parent, false))
            TYPE_SUGGESTION -> SuggestionHolder(ItemChatSuggestionBinding.inflate(inflater, parent, false))
            else -> AiHolder(ItemChatAiBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ChatItem.Welcome -> (holder as WelcomeHolder).b.apply {
                text.text = item.text.resolve(root.context)
                // AI Tutor's and Santa AI's greetings span the width like their suggestions (Figma 2183:11841).
                val density = root.resources.displayMetrics.density
                root.setPaddingRelative(root.paddingStart, root.paddingTop, ((if (item.fullWidth) 16 else 48) * density).toInt(), root.paddingBottom)
                text.layoutParams = text.layoutParams.apply {
                    width = if (item.fullWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
            is ChatItem.User -> if (holder is BubbleHolder) holder.bind(item) else (holder as UserHolder).bind(item)
            is ChatItem.Ai -> (holder as AiHolder).bind(item)
            is ChatItem.Suggestion -> (holder as SuggestionHolder).b.apply {
                val suggestion = root.resources.getStringArray(item.list).getOrNull(item.index).orEmpty()
                text.text = MarkdownLite.render(suggestion)
                root.setOnClickListener { actions.onSuggestion(suggestion) }
                text.setOnClickListener { actions.onSuggestion(suggestion) }
            }
        }
    }

    class BubbleHolder(private val b: ItemChatUserBubbleBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ChatItem.User) {
            b.text.text = MarkdownLite.mathOnly(item.text)
            b.text.isVisible = item.text.isNotBlank()
            b.photo.isVisible = item.photoPath != null
            b.photo.clipToOutline = true
            item.photoPath?.let { b.photo.load(File(it)) }
        }
    }

    class SuggestionHolder(val b: ItemChatSuggestionBinding) : RecyclerView.ViewHolder(b.root)

    class WelcomeHolder(val b: ItemChatWelcomeBinding) : RecyclerView.ViewHolder(b.root)

    class UserHolder(private val b: ItemChatUserBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ChatItem.User) {
            b.title.text = MarkdownLite.mathOnly(item.title.resolve(b.root.context).toString())
            b.text.text = MarkdownLite.mathOnly(item.text)
            b.text.isVisible = item.text.isNotBlank() && !item.questionAsTitle
            b.photo.isVisible = item.photoPath != null
            b.photo.clipToOutline = true
            item.photoPath?.let { b.photo.load(File(it)) }
            b.fileChip.isVisible = item.fileName != null
            b.fileName.text = item.fileName
        }
    }

    inner class AiHolder(private val b: ItemChatAiBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ChatItem.Ai) {
            b.avatar.clipToOutline = true
            val ctx = b.root.context
            b.title.text = item.title.resolve(ctx)
            val rendered = if (item.text.isNotEmpty()) MarkdownLite.render(item.text) else null
            // Waiting for the first words: shimmering lines and what is happening, instead of text.
            val thinking = item.streaming && rendered == null
            b.shimmer.isVisible = thinking
            b.status.isVisible = thinking && item.status != 0
            if (item.status != 0) b.status.setText(item.status)
            b.text.isVisible = !thinking
            // The whole answer is shown (no "See more…"): it is what the student came for.
            b.text.text = rendered ?: ""
            // Interactive Trivia: the questions become tappable cards once the answer is complete.
            val quiz = if (item.quiz && !item.streaming && !item.error) QuizParser.parse(item.text) else null
            b.quiz.isVisible = quiz != null
            if (quiz != null) {
                b.text.text = MarkdownLite.render(quiz.intro)
                b.text.isVisible = quiz.intro.isNotBlank()
                QuizView.bind(b.quiz, quiz, quizPicks[item.key].orEmpty()) { index, letter ->
                    quizPicks.getOrPut(item.key) { mutableMapOf() }[index] = letter
                    notifyItemChanged(bindingAdapterPosition)
                }
            }
            // Long press opens the actions menu (copy is there), so the text itself is not selectable.
            // (Set before the links: it resets the movement method.)
            b.text.setTextIsSelectable(false)
            // Source links (Browsing Chat) open in the browser; long press still opens the menu.
            if (!item.streaming && item.text.contains("http")) {
                androidx.core.text.util.LinkifyCompat.addLinks(b.text, android.text.util.Linkify.WEB_URLS)
                b.text.movementMethod = android.text.method.LinkMovementMethod.getInstance()
            } else {
                b.text.movementMethod = null
            }
            b.retry.isVisible = item.error && item.isLast
            b.retry.setOnClickListener { actions.onRetry(item) }
            val longPress = android.view.View.OnLongClickListener {
                if (!item.streaming && !item.error && item.text.isNotEmpty()) actions.onLongPress(item)
                true
            }
            b.root.setOnLongClickListener(longPress)
            b.text.setOnLongClickListener(longPress)
            b.player.isVisible = item.key == speakingKey
            val paused = item.key == speakingKey && speakingPaused
            b.pause.setImageResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause)
            b.pause.contentDescription = ctx.getString(if (paused) R.string.cd_play else R.string.cd_pause)
            b.wave.alpha = if (paused) 0.4f else 1f
            b.pause.setOnClickListener { actions.onPauseResume(item) }
            b.text.setOnClickListener(null)
            b.text.isClickable = false
            b.text.setTextColor(ctx.getColor(if (item.error) R.color.text_sub else R.color.text_title))
            b.listen.isVisible = !item.streaming && !item.error && item.text.isNotEmpty()
            b.actions.isVisible = !item.streaming && !item.error
            b.regenerate.isVisible = item.isLast
            b.like.setImageResource(if (item.feedback == 1) R.drawable.ic_action_like_on else R.drawable.ic_action_like)
            b.dislike.setImageResource(if (item.feedback == -1) R.drawable.ic_action_dislike_on else R.drawable.ic_action_dislike)

            b.listen.setOnClickListener { actions.onListen(item) }
            b.forward.setOnClickListener { actions.onForward(item) }
            b.copy.setOnClickListener { actions.onCopy(item) }
            b.regenerate.setOnClickListener { actions.onRegenerate(item) }
            b.like.setOnClickListener { actions.onFeedback(item, if (item.feedback == 1) 0 else 1) }
            b.dislike.setOnClickListener { actions.onFeedback(item, if (item.feedback == -1) 0 else -1) }
            b.report.setOnClickListener { actions.onReport(item) }
        }
    }

    private companion object {
        const val TYPE_SUGGESTION = 3
        const val TYPE_BUBBLE = 4
        const val TYPE_WELCOME = 0
        const val TYPE_USER = 1
        const val TYPE_AI = 2

        val DIFF = object : DiffUtil.ItemCallback<ChatItem>() {
            override fun areItemsTheSame(a: ChatItem, b: ChatItem) = a.key == b.key
            override fun areContentsTheSame(a: ChatItem, b: ChatItem) = a == b
        }
    }
}

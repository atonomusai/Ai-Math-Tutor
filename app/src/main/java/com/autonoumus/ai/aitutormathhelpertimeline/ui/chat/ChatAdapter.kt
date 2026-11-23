package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.autonoumus.ai.aitutormathhelpertimeline.R
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatAiBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatSuggestionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatUserBubbleBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatUserBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChatWelcomeBinding
import java.io.File

/** What the answer card buttons do. */
interface ChatActions {
    fun onListen(item: ChatItem.Ai)
    fun onForward(item: ChatItem.Ai)
    fun onCopy(item: ChatItem.Ai)
    fun onRegenerate(item: ChatItem.Ai)
    fun onFeedback(item: ChatItem.Ai, value: Int)
    fun onReport(item: ChatItem.Ai)
    fun onSuggestion(text: String)
    /** Long press on an answer: Great!/Nah! and the actions menu. */
    fun onLongPress(item: ChatItem.Ai)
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
        set(value) {
            if (field == value) return
            val old = field
            field = value
            currentList.forEachIndexed { i, item -> if (item.key == old || item.key == value) notifyItemChanged(i) }
        }

    /** Long answers start folded ("See more..."); keys of the ones the student opened. */
    private val expanded = mutableSetOf<String>()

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
                // Santa AI's greeting spans the width like its suggestions (Figma 2183:11841).
                val density = root.resources.displayMetrics.density
                root.setPaddingRelative(root.paddingStart, root.paddingTop, ((if (item.fullWidth) 16 else 48) * density).toInt(), root.paddingBottom)
                text.layoutParams = text.layoutParams.apply {
                    width = if (item.fullWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
            is ChatItem.User -> if (holder is BubbleHolder) holder.bind(item) else (holder as UserHolder).bind(item)
            is ChatItem.Ai -> (holder as AiHolder).bind(item)
            is ChatItem.Suggestion -> (holder as SuggestionHolder).b.apply {
                val suggestion = root.resources.getStringArray(R.array.santa_suggestions).getOrNull(item.index).orEmpty()
                text.text = MarkdownLite.render(suggestion)
                root.setOnClickListener { actions.onSuggestion(suggestion) }
                text.setOnClickListener { actions.onSuggestion(suggestion) }
            }
        }
    }

    class BubbleHolder(private val b: ItemChatUserBubbleBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ChatItem.User) {
            b.text.text = item.text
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
            b.title.text = item.title.resolve(b.root.context)
            b.text.text = item.text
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
            val foldable = rendered != null && !item.streaming && !item.error && rendered.length > FOLD_AT
            b.text.text = when {
                rendered == null -> if (item.streaming) ctx.getString(R.string.chat_thinking) else ""
                !foldable -> rendered
                item.key in expanded -> withLink(rendered, ctx.getString(R.string.chat_see_less), ctx)
                else -> withLink(rendered.subSequence(0, foldPoint(rendered)), ctx.getString(R.string.chat_see_more), ctx)
            }
            // Long press opens the actions menu (copy is there), so the text itself is not selectable.
            b.text.setTextIsSelectable(false)
            val longPress = android.view.View.OnLongClickListener {
                if (!item.streaming && !item.error && item.text.isNotEmpty()) actions.onLongPress(item)
                true
            }
            b.root.setOnLongClickListener(longPress)
            b.text.setOnLongClickListener(longPress)
            b.player.isVisible = item.key == speakingKey
            b.pause.setOnClickListener { actions.onListen(item) }
            if (foldable) {
                b.text.setOnClickListener {
                    if (!expanded.remove(item.key)) expanded.add(item.key)
                    notifyItemChanged(bindingAdapterPosition)
                }
            } else {
                b.text.setOnClickListener(null)
                b.text.isClickable = false
            }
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

    /** Text + " See more..." in the selected colour (Figma). */
    private fun withLink(text: CharSequence, link: String, ctx: android.content.Context): CharSequence =
        SpannableStringBuilder(text).append(' ').apply {
            val start = length
            append(link)
            setSpan(ForegroundColorSpan(ctx.getColor(R.color.text_selected)), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

    /** Folds at the end of a paragraph or sentence near [FOLD_AT] characters. */
    private fun foldPoint(text: CharSequence): Int {
        val window = text.subSequence(0, FOLD_AT).toString()
        val end = maxOf(window.lastIndexOf("\n\n"), window.lastIndexOf(". ") + 1)
        return if (end > FOLD_AT / 2) end else window.lastIndexOf(' ').coerceAtLeast(FOLD_AT / 2)
    }

    private companion object {
        const val FOLD_AT = 700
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

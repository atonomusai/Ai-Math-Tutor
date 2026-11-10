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
}

class ChatAdapter(private val actions: ChatActions) :
    ListAdapter<ChatItem, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is ChatItem.Welcome -> TYPE_WELCOME
        is ChatItem.User -> TYPE_USER
        is ChatItem.Ai -> TYPE_AI
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_WELCOME -> WelcomeHolder(ItemChatWelcomeBinding.inflate(inflater, parent, false))
            TYPE_USER -> UserHolder(ItemChatUserBinding.inflate(inflater, parent, false))
            else -> AiHolder(ItemChatAiBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ChatItem.Welcome -> (holder as WelcomeHolder).b.text.text = item.text
            is ChatItem.User -> (holder as UserHolder).bind(item)
            is ChatItem.Ai -> (holder as AiHolder).bind(item)
        }
    }

    class WelcomeHolder(val b: ItemChatWelcomeBinding) : RecyclerView.ViewHolder(b.root)

    class UserHolder(private val b: ItemChatUserBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ChatItem.User) {
            b.title.text = item.title
            b.text.text = item.text
            b.text.isVisible = item.text.isNotBlank()
            b.photo.isVisible = item.photoPath != null
            b.photo.clipToOutline = true
            item.photoPath?.let { b.photo.load(File(it)) }
        }
    }

    inner class AiHolder(private val b: ItemChatAiBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ChatItem.Ai) {
            b.avatar.clipToOutline = true
            b.title.text = item.title
            val ctx = b.root.context
            b.text.text = when {
                item.text.isNotEmpty() -> MarkdownLite.render(item.text)
                item.streaming -> ctx.getString(R.string.chat_thinking)
                else -> ""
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

    private companion object {
        const val TYPE_WELCOME = 0
        const val TYPE_USER = 1
        const val TYPE_AI = 2

        val DIFF = object : DiffUtil.ItemCallback<ChatItem>() {
            override fun areItemsTheSame(a: ChatItem, b: ChatItem) = a.key == b.key
            override fun areContentsTheSame(a: ChatItem, b: ChatItem) = a == b
        }
    }
}

package com.autonoumus.ai.aitutormathhelpertimeline.ui.history

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ConversationSummary
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemHistoryBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemHistoryHeaderBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.chat.MarkdownLite
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat

sealed interface HistoryRow {
    data class Header(val label: String) : HistoryRow
    data class Chat(val item: ConversationSummary) : HistoryRow
}

class HistoryAdapter(
    private val onOpen: (ConversationSummary) -> Unit,
    private val onBookmark: (ConversationSummary) -> Unit,
) : ListAdapter<HistoryRow, RecyclerView.ViewHolder>(DIFF) {

    /** Groups chats by day: Today, Yesterday, then the date. */
    fun submit(items: List<ConversationSummary>, today: String, yesterday: String) {
        val rows = mutableListOf<HistoryRow>()
        var last: String? = null
        items.forEach {
            val label = dayLabel(it.conversation.updatedAt, today, yesterday)
            if (label != last) {
                rows += HistoryRow.Header(label)
                last = label
            }
            rows += HistoryRow.Chat(it)
        }
        submitList(rows)
    }

    override fun getItemViewType(position: Int) = if (getItem(position) is HistoryRow.Header) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) HeaderHolder(ItemHistoryHeaderBinding.inflate(inflater, parent, false))
        else ChatHolder(ItemHistoryBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is HistoryRow.Header -> (holder as HeaderHolder).b.text.text = row.label
            is HistoryRow.Chat -> (holder as ChatHolder).bind(row.item)
        }
    }

    class HeaderHolder(val b: ItemHistoryHeaderBinding) : RecyclerView.ViewHolder(b.root)

    inner class ChatHolder(val b: ItemHistoryBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: ConversationSummary) {
            val c = item.conversation
            val feature = Feature.fromId(c.featureId)
            val category = HistoryFilter.of(c.featureId)
            val ctx = b.root.context
            // Title = what the student asked (or the file name); the tag says which tool and mode.
            val asked = MarkdownLite.mathOnly(c.title).replace('\n', ' ').trim()
            val toolName = feature?.title ?: ctx.getString(category.label)
            b.title.text = asked.takeIf { it.isNotBlank() && it != feature?.title } ?: toolName
            b.tag.text = if (category.label == R.string.history_scan) "${ctx.getString(R.string.history_scan)} · $toolName" else toolName
            b.tagIcon.setImageResource(category.icon)
            b.tagIcon.setColorFilter(ctx.getColor(R.color.text_sub))
            // Time first, then the start of the answer, so chats on the same day are easy to tell apart.
            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(c.updatedAt))
            val answer = MarkdownLite.plain(item.preview.orEmpty()).replace('\n', ' ').trim()
            b.preview.text = if (answer.isEmpty()) time else "$time · $answer"
            b.bookmark.setImageResource(if (c.isBookmarked) R.drawable.ic_bookmark_18_filled else R.drawable.ic_bookmark_18)
            b.card.setOnClickListener { onOpen(item) }
            b.bookmark.setOnClickListener { onBookmark(item) }
        }
    }

    private fun dayLabel(time: Long, today: String, yesterday: String): String = when {
        DateUtils.isToday(time) -> today
        DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> yesterday
        else -> {
            val sameYear = Calendar.getInstance().apply { timeInMillis = time }.get(Calendar.YEAR) ==
                Calendar.getInstance().get(Calendar.YEAR)
            if (sameYear) SimpleDateFormat("d MMMM", Locale.getDefault()).format(Date(time))
            else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<HistoryRow>() {
            override fun areItemsTheSame(a: HistoryRow, b: HistoryRow) = when {
                a is HistoryRow.Header && b is HistoryRow.Header -> a.label == b.label
                a is HistoryRow.Chat && b is HistoryRow.Chat -> a.item.conversation.id == b.item.conversation.id
                else -> false
            }
            override fun areContentsTheSame(a: HistoryRow, b: HistoryRow) = a == b
        }
    }
}

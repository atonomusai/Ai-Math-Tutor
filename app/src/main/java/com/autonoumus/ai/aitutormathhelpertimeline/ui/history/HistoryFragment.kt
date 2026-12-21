package com.autonoumus.ai.aitutormathhelpertimeline.ui.history

import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentHistoryBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFormChipBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.BottomNav
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Sheets
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/** History tab, or Bookmarks when opened with bookmarks = true (Figma "History", "Bookmark"). */
@AndroidEntryPoint
class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HistoryViewModel by viewModels()
    private lateinit var adapter: HistoryAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val nav = findNavController()
        val bookmarks = viewModel.bookmarksOnly

        binding.title.setText(if (bookmarks) R.string.bookmarks_title else R.string.history_title)
        binding.leftButton.setImageResource(if (bookmarks) R.drawable.ic_back else R.drawable.ic_bookmark)
        binding.leftButton.contentDescription = getString(if (bookmarks) R.string.cd_back else R.string.cd_bookmarks)
        binding.leftButton.setOnClickListener {
            if (bookmarks) nav.navigateUp() else nav.navigate(R.id.bookmarksFragment, bundleOf("bookmarks" to true))
        }
        binding.settings.setOnClickListener { nav.navigate(R.id.settingsFragment) }
        binding.emptyTitle.setText(if (bookmarks) R.string.bookmarks_empty_title else R.string.history_empty_title)
        binding.emptySub.setText(if (bookmarks) R.string.bookmarks_empty_sub else R.string.history_empty_sub)

        BottomNav.bind(
            nav = binding.bottomNav,
            selected = BottomNav.Tab.HISTORY,
            onTab = { tab ->
                when (tab) {
                    BottomNav.Tab.TOOLS -> nav.popBackStack(R.id.toolsFragment, false)
                    BottomNav.Tab.SCAN -> nav.navigate(R.id.scanSolveFragment)
                    BottomNav.Tab.HISTORY -> if (bookmarks) nav.navigateUp()
                }
            },
            onTutor = { nav.navigate(R.id.chatFragment, bundleOf("featureId" to Feature.AI_TUTOR.id)) },
        )

        buildFilters()

        adapter = HistoryAdapter(
            onOpen = { item ->
                nav.navigate(
                    R.id.chatFragment,
                    bundleOf("featureId" to item.conversation.featureId, "conversationId" to item.conversation.id),
                )
            },
            onBookmark = { viewModel.toggleBookmark(it) },
        )
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        ItemTouchHelper(SwipeToDelete()).attachToRecyclerView(binding.list)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.items.collect { items ->
                    adapter.submit(items, getString(R.string.history_today), getString(R.string.history_yesterday))
                    binding.empty.isVisible = items.isEmpty()
                }
            }
        }
    }

    private fun buildFilters() {
        HistoryFilter.entries.forEach { filter ->
            val chip = ItemFormChipBinding.inflate(layoutInflater, binding.filters, false)
            chip.icon.setImageResource(filter.icon)
            chip.label.setText(filter.label)
            chip.root.setOnClickListener {
                viewModel.filter.value = filter
                styleFilters()
            }
            binding.filters.addView(chip.root)
        }
        styleFilters()
    }

    private fun styleFilters() {
        HistoryFilter.entries.forEachIndexed { i, filter ->
            val chip = ItemFormChipBinding.bind(binding.filters.getChildAt(i))
            val color = requireContext().getColor(if (viewModel.filter.value == filter) R.color.text_selected else R.color.text_sub)
            chip.label.setTextColor(color)
            chip.icon.setColorFilter(color)
        }
    }

    /** Swipe a chat left to show the red delete area, then confirm (Figma 2189:6899, 2189:7129). */
    private inner class SwipeToDelete : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
        private val background: Drawable? = AppCompatResources.getDrawable(requireContext(), R.drawable.bg_delete_swipe)
        private val icon: Drawable? = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_delete)
        private val density = resources.displayMetrics.density

        override fun getMovementFlags(recyclerView: RecyclerView, holder: RecyclerView.ViewHolder): Int =
            if (holder is HistoryAdapter.ChatHolder) super.getMovementFlags(recyclerView, holder) else 0

        override fun onMove(rv: RecyclerView, a: RecyclerView.ViewHolder, b: RecyclerView.ViewHolder) = false

        override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) {
            val position = holder.bindingAdapterPosition
            val row = adapter.currentList.getOrNull(position) as? HistoryRow.Chat ?: return
            Sheets.confirm(
                requireContext(),
                body = R.string.dialog_delete_chat_body,
                action = R.string.dialog_delete_chat,
                title = R.string.dialog_delete_chat_title,
                onCancel = { adapter.notifyItemChanged(position) },
            ) { viewModel.delete(row.item) }
        }

        override fun onChildDraw(
            c: Canvas, rv: RecyclerView, holder: RecyclerView.ViewHolder,
            dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean,
        ) {
            if (dX < 0) {
                val v = holder.itemView
                val pad = (16 * density).toInt()
                val top = v.top + (8 * density).toInt()
                background?.setBounds((v.right + dX).toInt().coerceAtLeast(v.left + pad), top, v.right - pad, v.bottom)
                background?.draw(c)
                icon?.let {
                    val size = (24 * density).toInt()
                    val cx = v.right - pad - (36 * density).toInt()
                    val cy = (top + v.bottom) / 2
                    it.setBounds(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
                    if (-dX > 72 * density) it.draw(c)
                }
            }
            super.onChildDraw(c, rv, holder, dX, dY, actionState, isCurrentlyActive)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

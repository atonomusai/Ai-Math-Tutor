package com.autonoumus.ai.aitutormathhelpertimeline.ui.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentToolsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemToolCardBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ViewSectionHeaderBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.BottomNav
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Sheets
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.openFeature
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/** Tools home screen (Figma node 2147:10004): Flashcard card, Elite Tools, AI Tools, bottom bar. */
@AndroidEntryPoint
class ToolsFragment : Fragment() {

    private val viewModel: ToolsViewModel by viewModels()

    private var _binding: FragmentToolsBinding? = null
    private val binding get() = _binding!!

    /** One tile: which feature it opens, its texts, picture and the picture size from Figma (dp). */
    private class ToolTile(
        val card: ItemToolCardBinding,
        val feature: Feature,
        @StringRes val title: Int,
        @StringRes val subtitle: Int,
        @DrawableRes val image: Int,
        val imageWidthDp: Int,
        val imageHeightDp: Int,
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentToolsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val nav = findNavController()

        binding.flashcardCard.clipToOutline = true
        binding.proButton.clipToOutline = true // the mascot is cut off by the button's shape
        binding.proButton.setOnClickListener { nav.navigate(R.id.purchaseFragment) }
        // Opens Learning Assistant on Interactive Trivia, ready for a topic.
        binding.startLearning.setOnClickListener { nav.navigate(R.id.toolFormFragment, bundleOf("featureId" to Feature.LEARNING.id, "subtask" to "trivia")) }

        binding.eliteHeader.sectionTitle.setText(R.string.elite_tools)
        binding.eliteHeader.seeAll.isVisible = true
        binding.eliteHeader.seeAll.setOnClickListener {
            Sheets.eliteTools(requireContext()) { feature -> openFeature(feature) }
        }
        binding.aiHeader.sectionTitle.setText(R.string.ai_tools)
        alignUnderline(binding.eliteHeader)
        alignUnderline(binding.aiHeader)

        listOf(
            ToolTile(binding.toolBrowsing, Feature.BROWSING, R.string.tool_browsing_title, R.string.tool_browsing_sub, R.drawable.img_tool_browsing, 81, 84),
            ToolTile(binding.toolListen, Feature.LISTEN_TEXT, R.string.tool_listen_title, R.string.tool_listen_sub, R.drawable.img_tool_listen, 75, 84),
            ToolTile(binding.toolLearning, Feature.LEARNING, R.string.tool_learning_title, R.string.tool_learning_sub, R.drawable.img_tool_learning, 91, 86),
            ToolTile(binding.toolContent, Feature.CONTENT, R.string.tool_content_title, R.string.tool_content_sub, R.drawable.img_tool_content, 78, 84),
            ToolTile(binding.toolLanguage, Feature.LANGUAGE, R.string.tool_language_title, R.string.tool_language_sub, R.drawable.img_tool_language, 84, 84),
            ToolTile(binding.toolEssay, Feature.ESSAY, R.string.tool_essay_title, R.string.tool_essay_sub, R.drawable.img_tool_essay, 65, 80),
            ToolTile(binding.toolSummarizer, Feature.SUMMARIZER, R.string.tool_summarizer_title, R.string.tool_summarizer_sub, R.drawable.img_tool_summarizer, 93, 80),
            ToolTile(binding.toolCode, Feature.CODE, R.string.tool_code_title, R.string.tool_code_sub, R.drawable.img_tool_code, 72, 84),
        ).forEach { bindTile(it) }

        BottomNav.bind(
            nav = binding.bottomNav,
            selected = BottomNav.Tab.TOOLS,
            onTab = { tab ->
                when (tab) {
                    BottomNav.Tab.SCAN -> nav.navigate(R.id.scanSolveFragment)
                    BottomNav.Tab.HISTORY -> nav.navigate(R.id.historyFragment)
                    BottomNav.Tab.TOOLS -> Unit
                }
            },
            onTutor = { nav.navigate(R.id.chatFragment, bundleOf("featureId" to Feature.AI_TUTOR.id)) },
        )

        // Tooltip shows until the user closes it once (saved on the phone).
        binding.tutorTipClose.setOnClickListener {
            binding.tutorTip.isVisible = false
            viewModel.dismissTutorTip()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    // Shown once: it is marked as seen right away and fades out after a few
                    // seconds, so it doesn't keep covering the tool cards.
                    var shownNow = false
                    viewModel.tutorTipVisible.collect { show ->
                        // Saving "seen" emits false at once; keep it up for its few seconds.
                        if (!shownNow) binding.tutorTip.isVisible = show
                        if (show && !shownNow) {
                            shownNow = true
                            viewModel.dismissTutorTip()
                            binding.tutorTip.postDelayed({
                                _binding?.tutorTip?.animate()?.alpha(0f)?.setDuration(250)?.withEndAction {
                                    _binding?.tutorTip?.isVisible = false
                                }?.start()
                            }, TIP_MS)
                        }
                    }
                }
                launch {
                    viewModel.limitNotice.collect { resetAt ->
                        Sheets.limitReached(requireContext(), resetAt) { nav.navigate(R.id.purchaseFragment) }
                    }
                }
            }
        }
    }

    private fun bindTile(tile: ToolTile) {
        val density = resources.displayMetrics.density
        with(tile.card) {
            root.clipToOutline = true
            toolTitle.setText(tile.title)
            toolSubtitle.setText(tile.subtitle)
            toolImage.setImageResource(tile.image)
            toolImage.updateLayoutParams {
                width = (tile.imageWidthDp * density).toInt()
                height = (tile.imageHeightDp * density).toInt()
            }
            root.setOnClickListener {
                // The feature id is passed with Safe Args when the chat and form screens are built.
                openFeature(tile.feature)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    /**
     * Figma puts the purple line under the gap between the two words: from the last letter of the
     * first word to the end of the second word's second letter ("AI Tools": under "I To",
     * "Elite Tools": under "e To"). Measured from the real text so every language lines up the same.
     */
    private fun alignUnderline(header: ViewSectionHeaderBinding) {
        val title = header.sectionTitle
        title.doOnLayout {
            val layout = title.layout ?: return@doOnLayout
            val text = title.text.toString()
            val gap = text.indexOf(' ')
            if (gap < 1 || gap + 3 > text.length) return@doOnLayout
            val start = layout.getPrimaryHorizontal(gap - 1)
            val end = layout.getPrimaryHorizontal(gap + 3)
            if (end <= start) return@doOnLayout
            header.sectionUnderline.updateLayoutParams<android.view.ViewGroup.MarginLayoutParams> {
                width = (end - start).toInt()
                marginStart = title.left + title.paddingLeft + start.toInt()
            }
        }
    }

    private companion object {
        /** How long the "Meet your AI Tutor" tip stays. */
        const val TIP_MS = 6_000L
    }
}

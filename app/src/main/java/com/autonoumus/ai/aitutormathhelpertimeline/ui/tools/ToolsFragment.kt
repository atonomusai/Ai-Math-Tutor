package com.autonoumus.ai.aitutormathhelpertimeline.ui.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.datastore.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentToolsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemToolCardBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.BottomNav
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Tools home screen (Figma node 2147:10004): Flashcard card, Elite Tools, AI Tools, bottom bar. */
@AndroidEntryPoint
class ToolsFragment : Fragment() {

    @Inject lateinit var preferences: AppPreferences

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
        binding.startLearning.setOnClickListener { nav.navigate(R.id.chatFragment, bundleOf("featureId" to Feature.LEARNING.id, "subtask" to "trivia")) }

        binding.eliteHeader.sectionTitle.setText(R.string.elite_tools)
        binding.eliteHeader.seeAll.isVisible = true
        // "See all" opens the Elite Tools sheet (Figma 2147:10321), built with the Elite features.
        binding.aiHeader.sectionTitle.setText(R.string.ai_tools)

        listOf(
            ToolTile(binding.toolBrowsing, Feature.BROWSING, R.string.tool_browsing_title, R.string.tool_browsing_sub, R.drawable.img_tool_browsing, 81, 84),
            ToolTile(binding.toolListen, Feature.LISTEN_TEXT, R.string.tool_listen_title, R.string.tool_listen_sub, R.drawable.img_tool_listen, 75, 84),
            ToolTile(binding.toolLearning, Feature.LEARNING, R.string.tool_learning_title, R.string.tool_learning_sub, R.drawable.img_tool_learning, 91, 86),
            ToolTile(binding.toolContent, Feature.CONTENT, R.string.tool_content_title, R.string.tool_content_sub, R.drawable.img_tool_content, 77, 106),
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
            viewLifecycleOwner.lifecycleScope.launch { preferences.setTutorTipDismissed() }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                preferences.tutorTipDismissed.collect { dismissed -> binding.tutorTip.isVisible = !dismissed }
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
                // Browsing Chat opens a chat; the other tools open their form first.
                if (tile.feature == Feature.BROWSING) {
                    findNavController().navigate(R.id.chatFragment, bundleOf("featureId" to tile.feature.id))
                } else {
                    findNavController().navigate(R.id.toolFormFragment, bundleOf("featureId" to tile.feature.id))
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

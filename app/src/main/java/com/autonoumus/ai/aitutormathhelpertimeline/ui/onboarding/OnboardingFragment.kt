package com.autonoumus.ai.aitutormathhelpertimeline.ui.onboarding

import android.animation.ValueAnimator
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentOnboardingBinding
import com.autonoumus.ai.aitutormathhelpertimeline.di.DefaultDispatcher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Onboarding (Figma "Onboardig 01", "2", "3"). Plays like stories: each page shows its illustration
 * frames (e.g. scanning -> selection -> result) while its progress segment fills, and pages 1 and 2
 * move on by themselves when their frames are done. The last page has Continue (no Skip), which
 * opens the paywall once. Skip on pages 1 and 2 goes straight to the paywall.
 */
@AndroidEntryPoint
class OnboardingFragment : Fragment() {

    private val viewModel: OnboardingViewModel by viewModels()

    /** Illustrations are decoded here, not on the main thread, so frame changes never stutter. */
    @Inject @DefaultDispatcher lateinit var decodeDispatcher: CoroutineDispatcher

    private class Page(@StringRes val title: Int, val frames: List<Int>)

    private val pages = listOf(
        Page(R.string.onb_title_1, listOf(R.drawable.img_onb_1a, R.drawable.img_onb_1b, R.drawable.img_onb_1c)),
        Page(R.string.onb_title_2, listOf(R.drawable.img_onb_2a, R.drawable.img_onb_2b)),
        Page(R.string.onb_title_3, listOf(R.drawable.img_onb_3a)),
    )

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!
    private var page = 0
    private var frameJob: Job? = null
    private var progressAnimator: ValueAnimator? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOnboardingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        page = savedInstanceState?.getInt(KEY_PAGE) ?: 0
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.finished.collect { openPaywall() }
        }
        binding.continueButton.setOnClickListener { if (page == pages.lastIndex) finish() }
        binding.skip.setOnClickListener { finish() }
        showPage(page)
    }

    private fun showPage(index: Int) {
        page = index
        val segments = listOf(binding.progress1, binding.progress2, binding.progress3)
        segments.forEachIndexed { i, v -> v.scaleX = if (i < index) 1f else 0f }
        binding.title.setText(pages[index].title)
        // Pages 1-2 play on by themselves (Skip available); the last page waits for Continue, no Skip.
        val last = index == pages.lastIndex
        binding.continueButton.visibility = if (last) View.VISIBLE else View.INVISIBLE
        binding.skip.visibility = if (last) View.INVISIBLE else View.VISIBLE

        val frames = pages[index].frames
        val total = frames.size * FRAME_MS
        progressAnimator?.cancel()
        progressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = total
            interpolator = LinearInterpolator()
            addUpdateListener { segments[index].scaleX = it.animatedValue as Float }
            start()
        }

        frameJob?.cancel()
        frameJob = viewLifecycleOwner.lifecycleScope.launch {
            binding.illustration.setImageDrawable(load(frames[0]))
            for (frame in frames.drop(1)) {
                // Decode the next frame while the current one is on screen
                val next = async { load(frame) }
                delay(FRAME_MS)
                crossFade(next.await())
            }
            // Pages 1-2: when the last image has had its time, go on to the next page by itself.
            // (Timed here, not by the progress bar, so it also works with phone animations turned off.)
            if (index < pages.lastIndex) {
                delay(FRAME_MS)
                showPage(index + 1)
            }
        }
    }

    private suspend fun load(@DrawableRes frame: Int): Drawable? {
        val context = requireContext().applicationContext
        return withContext(decodeDispatcher) { ContextCompat.getDrawable(context, frame) }
    }

    private fun crossFade(frame: Drawable?) {
        val image = binding.illustration
        image.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            _binding ?: return@withEndAction
            image.setImageDrawable(frame)
            image.animate().alpha(1f).setDuration(FADE_MS).start()
        }.start()
    }

    private fun finish() = viewModel.finish()

    private fun openPaywall() {
        findNavController().navigate(
            R.id.purchaseFragment,
            Bundle().apply { putBoolean("fromOnboarding", true) },
            navOptions { popUpTo(R.id.nav_graph) { inclusive = true } },
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PAGE, page)
    }

    override fun onDestroyView() {
        progressAnimator?.cancel()
        frameJob?.cancel()
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val KEY_PAGE = "page"
        const val FRAME_MS = 1600L
        const val FADE_MS = 180L
    }
}

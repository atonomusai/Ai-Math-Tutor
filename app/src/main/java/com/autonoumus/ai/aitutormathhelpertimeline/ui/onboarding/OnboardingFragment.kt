package com.autonoumus.ai.aitutormathhelpertimeline.ui.onboarding

import android.animation.ValueAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.datastore.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentOnboardingBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Onboarding (Figma "Onboardig 01", "2", "3"). Each page plays its illustration frames
 * (e.g. scanning -> selection -> result) while its progress segment fills, like stories.
 * Continue goes to the next page; after the last page (or Skip) the paywall opens once.
 */
@AndroidEntryPoint
class OnboardingFragment : Fragment() {

    @Inject lateinit var preferences: AppPreferences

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
        binding.continueButton.setOnClickListener {
            if (page < pages.lastIndex) showPage(page + 1) else finish()
        }
        binding.skip.setOnClickListener { finish() }
        showPage(page)
    }

    private fun showPage(index: Int) {
        page = index
        val segments = listOf(binding.progress1, binding.progress2, binding.progress3)
        segments.forEachIndexed { i, v -> v.scaleX = if (i < index) 1f else 0f }
        binding.title.setText(pages[index].title)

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
            binding.illustration.setImageResource(frames[0])
            for (frame in frames.drop(1)) {
                delay(FRAME_MS)
                crossFade(frame)
            }
        }
    }

    private fun crossFade(@DrawableRes frame: Int) {
        val image = binding.illustration
        image.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            _binding ?: return@withEndAction
            image.setImageResource(frame)
            image.animate().alpha(1f).setDuration(FADE_MS).start()
        }.start()
    }

    private fun finish() {
        viewLifecycleOwner.lifecycleScope.launch {
            preferences.setOnboardingDone(true)
            findNavController().navigate(
                R.id.purchaseFragment,
                Bundle().apply { putBoolean("fromOnboarding", true) },
                navOptions { popUpTo(R.id.nav_graph) { inclusive = true } },
            )
        }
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

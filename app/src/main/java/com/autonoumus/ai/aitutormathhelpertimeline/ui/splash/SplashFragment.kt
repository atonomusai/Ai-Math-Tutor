package com.autonoumus.ai.aitutormathhelpertimeline.ui.splash

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.datastore.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentSplashBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Splash (Figma 2197:8957). First launch goes to Get Started, later launches to Tools. */
@AndroidEntryPoint
class SplashFragment : Fragment() {

    @Inject lateinit var preferences: AppPreferences

    private var _binding: FragmentSplashBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSplashBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            delay(SPLASH_MS)
            val next = if (preferences.onboardingDone.first()) R.id.toolsFragment else R.id.getStartedFragment
            findNavController().navigate(next, null, navOptions { popUpTo(R.id.splashFragment) { inclusive = true } })
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val SPLASH_MS = 1500L
    }
}

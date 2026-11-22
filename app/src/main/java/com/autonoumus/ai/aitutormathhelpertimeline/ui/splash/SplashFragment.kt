package com.autonoumus.ai.aitutormathhelpertimeline.ui.splash

import android.os.Bundle
import android.util.Log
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
import kotlinx.coroutines.withTimeoutOrNull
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
            // Never wait on anything slow here: no network, no sign-in, no limits. If the saved
            // setting can't be read in time, treat it as a first launch and carry on.
            val done = runCatching { withTimeoutOrNull(READ_TIMEOUT_MS) { preferences.onboardingDone.first() } }
                .onFailure { Log.e(TAG, "Couldn't read onboarding flag", it) }
                .getOrNull() ?: false
            val next = if (done) R.id.toolsFragment else R.id.getStartedFragment
            val nav = findNavController()
            if (nav.currentDestination?.id != R.id.splashFragment) return@launch
            runCatching { nav.navigate(next, null, navOptions { popUpTo(R.id.splashFragment) { inclusive = true } }) }
                .onFailure { Log.e(TAG, "Couldn't open ${resources.getResourceEntryName(next)}", it) }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val SPLASH_MS = 1500L
        const val READ_TIMEOUT_MS = 2000L
        const val TAG = "Splash"
    }
}

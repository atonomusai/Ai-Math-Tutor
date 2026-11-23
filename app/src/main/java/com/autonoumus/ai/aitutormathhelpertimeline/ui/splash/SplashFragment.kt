package com.autonoumus.ai.aitutormathhelpertimeline.ui.splash

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentSplashBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Splash (Figma 2197:8957). First launch goes to Get Started, later launches to Tools. */
@AndroidEntryPoint
class SplashFragment : Fragment() {

    private val viewModel: SplashViewModel by viewModels()

    private var _binding: FragmentSplashBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSplashBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.next.filterNotNull().collect { go(it) }
            }
        }
    }

    private fun go(next: SplashNext) {
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.splashFragment) return
        val destination = if (next == SplashNext.TOOLS) R.id.toolsFragment else R.id.getStartedFragment
        runCatching { nav.navigate(destination, null, navOptions { popUpTo(R.id.splashFragment) { inclusive = true } }) }
            .onFailure { Log.e(TAG, "Couldn't open ${resources.getResourceEntryName(destination)}", it) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val TAG = "Splash"
    }
}

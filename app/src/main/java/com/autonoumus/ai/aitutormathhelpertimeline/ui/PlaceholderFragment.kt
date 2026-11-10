package com.autonoumus.ai.aitutormathhelpertimeline.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentPlaceholderBinding
import dagger.hilt.android.AndroidEntryPoint

/**
 * Temporary screen used by every destination in nav_graph.xml until its real Figma
 * screen is built. Shows the destination label ("Name · Day N") and, for Splash and
 * Tools, moves on when tapped so the navigation can be checked on a phone.
 */
@AndroidEntryPoint
class PlaceholderFragment : Fragment() {

    private var _binding: FragmentPlaceholderBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPlaceholderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val navController = findNavController()
        val destination = navController.currentDestination
        val parts = destination?.label?.toString().orEmpty().split(" · ", limit = 2)
        binding.title.text = parts.getOrElse(0) { "" }
        binding.subtitle.text = parts.getOrElse(1) { "" }

        when (destination?.id) {
            R.id.splashFragment -> binding.root.setOnClickListener {
                navController.navigate(
                    R.id.toolsFragment,
                    null,
                    navOptions { popUpTo(R.id.splashFragment) { inclusive = true } },
                )
            }
            R.id.toolsFragment -> binding.root.setOnClickListener {
                navController.navigate(R.id.chatFragment)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

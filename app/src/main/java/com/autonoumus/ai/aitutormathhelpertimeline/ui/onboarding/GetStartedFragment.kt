package com.autonoumus.ai.aitutormathhelpertimeline.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentGetStartedBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.setLegalLine
import dagger.hilt.android.AndroidEntryPoint

/**
 * Get Started (Figma 2126:9516). On Android 13+ the button first shows the system
 * "Allow notifications?" dialog over this screen, blurred like Figma 2126:9683, then
 * opens onboarding whatever the answer.
 */
@AndroidEntryPoint
class GetStartedFragment : Fragment() {

    private var _binding: FragmentGetStartedBinding? = null
    private val binding get() = _binding!!

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        setBlur(false)
        openOnboarding()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGetStartedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.legal.setLegalLine()
        binding.getStartedButton.setOnClickListener {
            val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            if (needsAsk) {
                setBlur(true)
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openOnboarding()
            }
        }
    }

    private fun setBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        _binding?.root?.setRenderEffect(
            if (on) RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP) else null,
        )
    }

    private fun openOnboarding() {
        if (findNavController().currentDestination?.id == R.id.getStartedFragment) {
            findNavController().navigate(R.id.onboardingFragment)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

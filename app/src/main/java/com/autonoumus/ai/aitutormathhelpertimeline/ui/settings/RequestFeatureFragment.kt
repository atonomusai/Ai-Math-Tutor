package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentRequestFeatureBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.SendResult
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * Request Feature (Figma 2192:11468). With mode "support" it is the "Something Else" message
 * from E-mail Support and also asks for an e-mail to reply to. Messages go to the backend.
 */
@AndroidEntryPoint
class RequestFeatureFragment : Fragment() {

    private val viewModel: RequestFeatureViewModel by viewModels()

    private var _binding: FragmentRequestFeatureBinding? = null
    private val binding get() = _binding!!
    private val support get() = viewModel.isSupport

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRequestFeatureBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.header.title.setText(if (support) R.string.settings_email_support else R.string.settings_request_feature)
        binding.header.back.setOnClickListener { findNavController().navigateUp() }
        if (support) {
            binding.titleInput.setHint(R.string.support_subject_hint)
            binding.infoInput.setHint(R.string.support_message_hint)
        }
        binding.contactCard.isVisible = support
        binding.infoInput.doAfterTextChanged { update() }
        binding.submit.setOnClickListener {
            viewModel.submit(
                text = binding.infoInput.text.toString(),
                title = binding.titleInput.text.toString(),
                contact = binding.contactInput.text.toString(),
            )
        }
        update()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.sending.collect { update() } }
                launch { viewModel.results.collect { onResult(it) } }
            }
        }
    }

    private fun update() {
        val length = binding.infoInput.text?.length ?: 0
        binding.counter.text = getString(R.string.form_counter, length, MAX)
        val ready = !viewModel.sending.value && binding.infoInput.text?.isNotBlank() == true
        binding.submit.isEnabled = ready
        binding.submit.setBackgroundResource(if (ready) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.submit.setTextColor(requireContext().getColor(if (ready) R.color.black else R.color.cta_disabled_text))
    }

    private fun onResult(result: SendResult) {
        val context = requireContext()
        when (result) {
            SendResult.SENT -> {
                Toast.makeText(context, R.string.request_sent, Toast.LENGTH_SHORT).show()
                findNavController().navigateUp()
            }
            SendResult.RATE_LIMITED -> Toast.makeText(context, R.string.request_limit, Toast.LENGTH_LONG).show()
            SendResult.FAILED -> Toast.makeText(context, R.string.request_failed, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val MAX = 1500
    }
}

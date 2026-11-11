package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.BuildConfig
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.FeedbackRequest
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentRequestFeatureBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import retrofit2.HttpException
import javax.inject.Inject

/**
 * Request Feature (Figma 2192:11468). With mode "support" it is the "Something Else" message
 * from E-mail Support and also asks for an e-mail to reply to. Messages go to the backend.
 */
@AndroidEntryPoint
class RequestFeatureFragment : Fragment() {

    @Inject lateinit var api: BackendApi

    private var _binding: FragmentRequestFeatureBinding? = null
    private val binding get() = _binding!!
    private val support by lazy { arguments?.getString("mode") == "support" }
    private var sending = false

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
        binding.submit.setOnClickListener { submit() }
        update()
    }

    private fun update() {
        val length = binding.infoInput.text?.length ?: 0
        binding.counter.text = getString(R.string.form_counter, length, MAX)
        val ready = !sending && binding.infoInput.text?.isNotBlank() == true
        binding.submit.isEnabled = ready
        binding.submit.setBackgroundResource(if (ready) R.drawable.bg_cta_primary else R.drawable.bg_cta_disabled)
        binding.submit.setTextColor(requireContext().getColor(if (ready) R.color.black else R.color.cta_disabled_text))
    }

    private fun submit() {
        val request = FeedbackRequest(
            kind = if (support) "support" else "feature",
            text = binding.infoInput.text.toString().trim(),
            title = binding.titleInput.text.toString().trim().ifEmpty { null },
            contact = binding.contactInput.text.toString().trim().ifEmpty { null }.takeIf { support },
            appVersion = BuildConfig.VERSION_NAME,
        )
        sending = true
        update()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching { api.feedback(request) }
            sending = false
            val context = context ?: return@launch
            result.onSuccess {
                Toast.makeText(context, R.string.request_sent, Toast.LENGTH_SHORT).show()
                findNavController().navigateUp()
            }.onFailure { e ->
                val message = if ((e as? HttpException)?.code() == 429) R.string.request_limit else R.string.request_failed
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                if (_binding != null) update()
            }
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

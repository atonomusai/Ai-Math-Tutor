package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentSupportBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemFaqRowBinding

/**
 * E-mail Support (Figma 2192:12834): common questions; tapping one shows its answer
 * (2192:13105 to 2192:13914). "Something Else" opens a message form.
 */
class SupportFragment : Fragment() {

    private var _binding: FragmentSupportBinding? = null
    private val binding get() = _binding!!

    private val backToList = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = showList()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSupportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToList)
        binding.header.title.setText(R.string.settings_email_support)
        binding.header.back.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        val questions = resources.getStringArray(R.array.support_questions)
        val answers = resources.getStringArray(R.array.support_answers)
        questions.forEachIndexed { i, question ->
            val row = ItemFaqRowBinding.inflate(layoutInflater, binding.questions, false)
            row.question.text = question
            row.divider.isVisible = i < questions.lastIndex
            row.row.setOnClickListener {
                if (i == questions.lastIndex) {
                    findNavController().navigate(R.id.requestFeatureFragment, bundleOf("mode" to "support"))
                } else {
                    showAnswer(question, answers[i])
                }
            }
            binding.questions.addView(row.root)
        }
        showList()
    }

    private fun showAnswer(question: String, answer: String) {
        binding.subtitle.text = question
        binding.answer.text = answer
        binding.questions.isVisible = false
        binding.answer.isVisible = true
        backToList.isEnabled = true
    }

    private fun showList() {
        binding.subtitle.setText(R.string.support_choose)
        binding.questions.isVisible = true
        binding.answer.isVisible = false
        backToList.isEnabled = false
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

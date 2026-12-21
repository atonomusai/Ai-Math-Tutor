package com.autonoumus.ai.aitutormathhelpertimeline.ui.purchase

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.data.billing.Billing
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentPurchaseBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemProFeatureBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.FontSpan
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Links
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Sheets
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.applyTextGradient
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Paywall (Figma "In App Purchase"). Prices and the free trial come from Google Play
 * ([Billing]); the button opens Google Play's payment sheet. Opened after onboarding (shows
 * "3-day free trial is enabled" first) and from the PRO button. Closing goes to Tools.
 */
@AndroidEntryPoint
class PurchaseFragment : Fragment() {

    private var _binding: FragmentPurchaseBinding? = null
    private val binding get() = _binding!!
    private var trialOn = true
    private var trialAvailable = true
    private var price: String? = null

    private val viewModel: PurchaseViewModel by viewModels()
    private var loading: android.app.Dialog? = null

    private val fromOnboarding get() = arguments?.getBoolean(ARG_FROM_ONBOARDING) == true

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPurchaseBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        trialOn = savedInstanceState?.getBoolean(KEY_TRIAL) ?: true

        binding.proBadge.applyTextGradient(0xFFF59E0B.toInt(), 0xFFFCD34D.toInt())
        binding.trialIntroTitle.applyTextGradient(0xFF3B82F6.toInt(), 0xFF93C5FD.toInt())
        binding.developedOn.text = developedOnText()

        feature(binding.feature1, R.drawable.ic_pro_scan, R.string.pro_f1_title, R.string.pro_f1_sub)
        feature(binding.feature2, R.drawable.ic_pro_word_limit, R.string.pro_f2_title, R.string.pro_f2_sub)
        feature(binding.feature3, R.drawable.ic_pro_no_limits, R.string.pro_f3_title, R.string.pro_f3_sub)
        feature(binding.feature4, R.drawable.ic_pro_categories, R.string.pro_f4_title, R.string.pro_f4_sub)

        binding.trialSwitchRow.setOnClickListener {
            trialOn = !trialOn
            renderOffer()
        }
        renderOffer()

        binding.closeButton.setOnClickListener { close() }
        Links.widenTouch(binding.closeButton)
        binding.restoreButton.setOnClickListener { restore() }
        binding.buyButton.setOnClickListener { buy() }

        // Real price in the user's currency; hide the trial switch for people who already used it.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.plan.filterNotNull().collect { plan ->
                        price = plan.weeklyPrice
                        trialAvailable = plan.hasTrial
                        if (!trialAvailable) trialOn = false
                        binding.trialSwitchRow.isVisible = trialAvailable
                        renderOffer()
                    }
                }
                launch { viewModel.results.collect { onPurchase(it) } }
                launch { viewModel.restoring.collect { showLoading(it) } }
            }
        }
        binding.termsLink.setOnClickListener { open(R.string.terms_url) }
        binding.privacyLink.setOnClickListener { open(R.string.privacy_url) }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = close()
        })

        if (fromOnboarding && savedInstanceState == null) {
            binding.trialIntro.isVisible = true
            viewLifecycleOwner.lifecycleScope.launch {
                delay(INTRO_MS)
                binding.trialIntro.animate().alpha(0f).setDuration(250).withEndAction {
                    _binding?.trialIntro?.isVisible = false
                }.start()
            }
        }
    }

    private fun feature(row: ItemProFeatureBinding, @DrawableRes icon: Int, @StringRes title: Int, @StringRes sub: Int) {
        row.featureIcon.setImageResource(icon)
        row.featureTitle.setText(title)
        row.featureSubtitle.setText(sub)
    }

    /** Trial on: "3-Day Free Trial," + no payment now. Off: plain weekly plan. */
    private fun renderOffer() {
        val price = price ?: getString(R.string.pro_demo_price)
        binding.trialSwitch.setImageResource(if (trialOn) R.drawable.ic_toggle_on else R.drawable.ic_toggle_off)
        binding.trialSwitchLabel.setText(if (trialOn) R.string.pro_trial_switch else R.string.pro_trial_switch_off)
        binding.offerTitle.setText(if (trialOn) R.string.pro_trial_title else R.string.pro_weekly_title)
        binding.noPaymentRow.isVisible = trialOn
        binding.offerPrice.text = getString(if (trialOn) R.string.pro_then_price else R.string.pro_weekly_price, price)
        binding.footerNote.text = getString(if (trialOn) R.string.pro_footer_trial else R.string.pro_footer_weekly, price)
    }

    /** "Developed on" in white 40%, model names in white SemiBold. */
    private fun developedOnText(): CharSequence {
        val text = SpannableStringBuilder(getString(R.string.pro_developed_on_prefix)).append(' ')
        text.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.text_transparent)),
            0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        val start = text.length
        text.append(getString(R.string.pro_developed_on_models))
        val semi = ResourcesCompat.getFont(requireContext(), R.font.dm_sans_semibold) ?: Typeface.DEFAULT_BOLD
        text.setSpan(FontSpan(semi), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return text
    }

    private fun buy() {
        binding.buyButton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val opened = viewModel.buy(requireActivity(), withTrial = trialOn && trialAvailable)
            _binding?.buyButton?.isEnabled = true
            if (!opened) toast(R.string.billing_unavailable)
        }
    }

    private fun onPurchase(result: Billing.Result) {
        when (result) {
            Billing.Result.Pro -> Sheets.restoreResult(requireContext(), pro = true) { close() }
            Billing.Result.Saved -> toast(R.string.billing_saved)
            Billing.Result.Pending -> toast(R.string.billing_pending)
            is Billing.Result.Failed, Billing.Result.Unavailable -> toast(R.string.billing_unavailable)
            Billing.Result.NotFound -> Sheets.restoreResult(requireContext(), pro = false)
            Billing.Result.Cancelled -> Unit
        }
    }

    /** Restore (top right): same check as Settings > Restore Purchases. */
    private fun restore() = viewModel.restore()

    private fun showLoading(show: Boolean) {
        if (show && loading == null) {
            loading = Sheets.loading(requireContext())
        } else if (!show) {
            loading?.dismiss()
            loading = null
        }
    }

    private fun close() {
        val nav = findNavController()
        if (!nav.popBackStack()) {
            nav.navigate(R.id.toolsFragment, null, navOptions { popUpTo(R.id.purchaseFragment) { inclusive = true } })
        }
    }

    private fun open(@StringRes url: Int) = Links.openWeb(requireContext(), getString(url))

    private fun toast(@StringRes text: Int) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_TRIAL, trialOn)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        loading?.dismiss()
        loading = null
        _binding = null
    }

    companion object {
        const val ARG_FROM_ONBOARDING = "fromOnboarding"
        private const val KEY_TRIAL = "trialOn"
        private const val INTRO_MS = 1600L
    }
}

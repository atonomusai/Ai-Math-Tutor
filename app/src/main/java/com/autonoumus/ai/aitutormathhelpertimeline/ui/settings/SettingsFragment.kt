package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.BuildConfig
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.billing.Billing
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.AppDatabase
import com.autonoumus.ai.aitutormathhelpertimeline.core.datastore.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.AppLanguages
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentSettingsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemSettingsRowBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.Sheets
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Settings (Figma 2191:10562 and its sheets and dialogs). */
@AndroidEntryPoint
class SettingsFragment : Fragment() {

    @Inject lateinit var preferences: AppPreferences
    @Inject lateinit var api: BackendApi
    @Inject lateinit var billing: Billing
    @Inject lateinit var database: AppDatabase

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private class Row(@DrawableRes val icon: Int, @StringRes val label: Int, val action: () -> Unit)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val nav = findNavController()
        binding.header.title.setText(R.string.settings_title)
        binding.header.back.setOnClickListener { nav.navigateUp() }

        val groups = listOf(
            listOf(
                Row(R.drawable.ic_set_share, R.string.settings_share) { share() },
                Row(R.drawable.ic_set_star, R.string.settings_rate) { open("market://details?id=$PACKAGE", playUrl()) },
                Row(R.drawable.ic_set_comment, R.string.settings_request_feature) {
                    nav.navigate(R.id.requestFeatureFragment, bundleOf("mode" to "feature"))
                },
            ),
            listOf(Row(R.drawable.ic_set_headphone, R.string.settings_change_voice) { changeVoice() }),
            listOf(Row(R.drawable.ic_set_global, R.string.settings_change_language) { changeLanguage() }),
            listOf(
                Row(R.drawable.ic_set_mail, R.string.settings_email_support) { nav.navigate(R.id.supportFragment) },
                Row(R.drawable.ic_set_reload, R.string.settings_restore) { restorePurchases() },
                Row(R.drawable.ic_set_tag, R.string.settings_promo) { enterPromoCode() },
            ),
            listOf(
                Row(R.drawable.ic_set_security, R.string.settings_privacy) { open(getString(R.string.privacy_url)) },
                Row(R.drawable.ic_set_file, R.string.settings_terms) { open(getString(R.string.terms_url)) },
                Row(R.drawable.ic_set_license, R.string.settings_guidelines) { open(getString(R.string.guidelines_url)) },
            ),
            listOf(
                Row(R.drawable.ic_set_delete, R.string.settings_delete_data) { deleteData() },
                Row(R.drawable.ic_set_cancel, R.string.settings_cancel_subscription) {
                    open("https://play.google.com/store/account/subscriptions?package=$PACKAGE")
                },
            ),
        )
        val density = resources.displayMetrics.density
        groups.forEachIndexed { index, rows ->
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card_16)
                setPadding((16 * density).toInt(), 0, (16 * density).toInt(), 0)
            }
            rows.forEachIndexed { i, row ->
                val item = ItemSettingsRowBinding.inflate(layoutInflater, card, false)
                item.icon.setImageResource(row.icon)
                item.label.setText(row.label)
                item.divider.isVisible = i < rows.lastIndex
                item.row.setOnClickListener { row.action() }
                card.addView(item.root)
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.topMargin = ((if (index == 0) 8 else 16) * density).toInt()
            binding.groups.addView(card, params)
        }
    }

    private fun playUrl() = "https://play.google.com/store/apps/details?id=$PACKAGE"

    private fun share() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, getString(R.string.settings_share_text, playUrl()))
        startActivity(Intent.createChooser(send, null))
    }

    /** Opens a link; [fallback] is tried when no app handles the first one (e.g. no Play Store). */
    private fun open(url: String, fallback: String? = null) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            if (fallback != null) open(fallback) else Toast.makeText(requireContext(), R.string.settings_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun changeVoice() {
        viewLifecycleOwner.lifecycleScope.launch {
            val current = preferences.defaultVoice.first()
            ChoiceSheets.voices(requireContext(), current) { id ->
                lifecycleScope.launch { preferences.setDefaultVoice(id) }
            }
        }
    }

    private fun changeLanguage() {
        ChoiceSheets.languages(requireContext(), AppLanguages.currentCode()) { code ->
            lifecycleScope.launch {
                preferences.setAppLanguage(code)
                AppLanguages.set(code)
            }
        }
    }

    /**
     * Restore Purchases: Google Play subscriptions on this account are re-checked with the
     * backend (Figma: Loading, then one of two sheets). Without Google Play, asks the backend.
     */
    private fun restorePurchases() {
        val context = requireContext()
        val loading = Sheets.loading(context)
        viewLifecycleOwner.lifecycleScope.launch {
            val result = billing.restore()
            val pro = when (result) {
                Billing.Result.Pro -> Result.success(true)
                Billing.Result.NotFound -> Result.success(false)
                else -> runCatching { withContext(Dispatchers.IO) { api.config().pro } }
            }
            loading.dismiss()
            pro.fold(
                onSuccess = { Sheets.restoreResult(context, it) },
                onFailure = { Sheets.noConnection(context) { restorePurchases() } },
            )
        }
    }

    /** Google Play redeems promo codes for subscriptions on its own page. */
    private fun enterPromoCode() {
        val context = requireContext()
        val input = EditText(context).apply {
            setHint(R.string.settings_promo)
            setSingleLine()
            setPadding((16 * resources.displayMetrics.density).toInt())
        }
        androidx.appcompat.app.AlertDialog.Builder(context)
            .setTitle(R.string.settings_promo)
            .setView(input)
            .setPositiveButton(R.string.settings_ok) { _, _ ->
                val code = input.text.toString().trim()
                if (code.isNotEmpty()) open("https://play.google.com/redeem?code=${Uri.encode(code)}")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** "Are you sure?" (Figma 2192:14537), then clears chats, saved documents and photos. */
    private fun deleteData() {
        Sheets.confirm(requireContext(), body = R.string.settings_delete_body, action = R.string.settings_delete_yes) {
            val app = requireContext().applicationContext
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    database.clearAllTables()
                    listOf("documents", "uploads", "chat_images").forEach { File(app.filesDir, it).deleteRecursively() }
                    app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                }
                Toast.makeText(app, R.string.settings_deleted, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val PACKAGE = BuildConfig.APPLICATION_ID
    }
}

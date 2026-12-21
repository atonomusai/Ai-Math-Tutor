package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.Manifest
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.DialogPermissionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemPermissionButtonBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Asks for one runtime permission:
 *
 * 1. The system permission dialog opens straight away (PO: no pre-permission pop-up of our own).
 * 2. If the permission was turned off for good (denied twice, or "Don't ask again"), Android no longer
 *    shows its dialog. Then a second dialog explains that it must be turned on in Settings, with an
 *    "Open Settings" button that opens this app's page there.
 *
 * Create it as a Fragment property (it registers an activity-result launcher), e.g.
 * `private val camera = PermissionGate(this, PermissionGate.Kind.CAMERA) { preferences }`.
 */
class PermissionGate(
    private val fragment: Fragment,
    private val kind: Kind,
    private val preferences: () -> UserPreferencesRepository,
) {

    enum class Kind(
        val permission: String,
        @DrawableRes val icon: Int,
        @StringRes val message: Int,
        @StringRes val settingsMessage: Int,
        val allowButtons: List<Int>,
    ) {
        NOTIFICATIONS(
            "android.permission.POST_NOTIFICATIONS",
            R.drawable.ic_perm_bell,
            R.string.perm_notifications_message,
            R.string.perm_settings_notifications,
            listOf(R.string.perm_allow),
        ),
        CAMERA(
            Manifest.permission.CAMERA,
            R.drawable.ic_perm_videocam,
            R.string.perm_camera_message,
            R.string.perm_settings_camera,
            listOf(R.string.perm_while_using, R.string.perm_only_this_time),
        ),
    }

    private var onGranted: () -> Unit = {}
    private var onDenied: () -> Unit = {}
    /** Asked before and Android gives no rationale: most likely turned off for good. */
    private var likelyBlocked = false
    private var dialog: Dialog? = null

    private val launcher = fragment.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            granted -> onGranted()
            // The system returned "denied" without showing anything: send the user to Settings.
            likelyBlocked && !fragment.shouldShowRequestPermissionRationale(kind.permission) -> showSettingsDialog()
            else -> onDenied()
        }
    }

    fun isGranted(context: Context = fragment.requireContext()): Boolean {
        if (kind == Kind.NOTIFICATIONS && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, kind.permission) == PackageManager.PERMISSION_GRANTED
    }

    /** Runs [onGranted] at once if already allowed; otherwise asks as described above. */
    fun request(onDenied: () -> Unit = {}, onGranted: () -> Unit) {
        if (isGranted()) {
            onGranted()
            return
        }
        this.onGranted = onGranted
        this.onDenied = onDenied
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val askedBefore = kind.permission in preferences().askedPermissions.first()
            likelyBlocked = askedBefore && !fragment.shouldShowRequestPermissionRationale(kind.permission)
            // PO: only the system permission dialog, no pop-up of our own before it. If the
            // permission is blocked for good, Android shows nothing and the result comes back at
            // once; only then our Settings dialog appears (otherwise the tap would do nothing).
            askSystem()
        }
    }

    private fun askSystem() {
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            preferences().markPermissionAsked(kind.permission)
            launcher.launch(kind.permission)
        }
    }

    private fun showSettingsDialog() {
        show(
            message = kind.settingsMessage,
            buttons = listOf<Pair<Int, () -> Unit>>(
                R.string.perm_open_settings to {
                    openSettings()
                    onDenied()
                },
                R.string.perm_not_now to { onDenied() },
            ),
            onCancel = { onDenied() },
        )
    }

    private fun show(@StringRes message: Int, buttons: List<Pair<Int, () -> Unit>>, onCancel: () -> Unit) {
        if (!fragment.isAdded) return
        val context = fragment.requireContext()
        dialog?.dismiss()
        val inflater = LayoutInflater.from(context)
        val b = DialogPermissionBinding.inflate(inflater)
        val d = Dialog(context)
        b.icon.setImageResource(kind.icon)
        b.message.text = context.getText(message) // keeps the bold app name
        buttons.forEach { (label, action) ->
            val button = ItemPermissionButtonBinding.inflate(inflater, b.buttons, false).root
            button.setText(label)
            button.setOnClickListener {
                d.setOnCancelListener(null)
                d.dismiss()
                action()
            }
            b.buttons.addView(button)
        }
        d.setContentView(b.root)
        d.setOnCancelListener { onCancel() }
        d.setOnDismissListener { if (dialog === d) dialog = null }
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val metrics = context.resources.displayMetrics
            val margin = (16 * metrics.density).toInt()
            // Figma: 380 dp wide with 16 dp sides on a 412 dp phone; narrower phones keep the 16 dp sides.
            val width = min(metrics.widthPixels - 2 * margin, (380 * metrics.density).toInt())
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            attributes = attributes.apply { y = margin }
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.6f)
        }
        dialog = d
        d.show()
        // Close it with the screen so it never leaks
        fragment.viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                d.setOnCancelListener(null)
                d.dismiss()
            }
        })
    }

    private fun openSettings() {
        val context = fragment.requireContext()
        val pkg = context.packageName
        val notifications = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
        val intent = if (kind == Kind.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) notifications else appDetails
        runCatching { fragment.startActivity(intent) }
            .onFailure { runCatching { fragment.startActivity(appDetails) } }
    }
}

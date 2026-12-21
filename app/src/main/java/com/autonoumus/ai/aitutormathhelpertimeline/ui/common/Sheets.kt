package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.updateLayoutParams
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.DialogConfirmBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.DialogLoadingBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetResultBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemToolCardBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetEliteToolsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetNoConnectionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Figma dialogs and bottom sheets shared by several screens. */
object Sheets {

    /** Confirm dialog with a red action (e.g. Delete chat) and Cancel. [title] names the action. */
    fun confirm(
        context: Context,
        @StringRes body: Int,
        @StringRes action: Int,
        @StringRes title: Int = R.string.dialog_sure,
        onCancel: () -> Unit = {},
        onConfirm: () -> Unit,
    ) {
        val b = DialogConfirmBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context)
        dialog.setContentView(b.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        b.title.setText(title)
        b.body.setText(body)
        b.action.setText(action)
        b.close.setOnClickListener { dialog.cancel() }
        b.cancel.setOnClickListener { dialog.cancel() }
        Links.widenTouch(b.close)
        b.action.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        dialog.setOnCancelListener { onCancel() }
        dialog.show()
    }

    /**
     * Shown on a screen that sent a question when today's free questions are used up.
     * The app itself is never blocked; the student can keep reading history and using the app.
     */
    fun limitReached(context: Context, resetAt: String?, onGetPro: () -> Unit) {
        val b = DialogConfirmBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context)
        dialog.setContentView(b.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        b.title.setText(R.string.limit_title)
        val time = resetAt?.let { timeLeft(context, it) }
        b.body.text = if (time != null) context.getString(R.string.limit_body_time, time) else context.getString(R.string.limit_body)
        b.action.setText(R.string.limit_get_pro)
        // White button (bg_cta_primary): black label, like every other primary button in the app.
        b.action.setTextColor(context.getColor(R.color.black))
        b.close.setOnClickListener { dialog.dismiss() }
        b.cancel.setText(R.string.review_later)
        b.cancel.setOnClickListener { dialog.dismiss() }
        Links.widenTouch(b.close)
        b.action.setOnClickListener {
            dialog.dismiss()
            onGetPro()
        }
        dialog.show()
    }

    /** "2026-11-23T00:00:00Z" -> "7 h 20 min" from now (no time zone to work out); null if it can't be read. */
    private fun timeLeft(context: Context, iso: String): String? = runCatching {
        val date = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .parse(iso.take(19)) ?: return null
        val minutes = ((date.time - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
        val h = (minutes / 60).toInt()
        val m = (minutes % 60).toInt()
        if (h > 0) context.getString(R.string.time_hours_minutes, h, m) else context.getString(R.string.time_minutes, m)
    }.getOrNull()

    /** "Loading... Please wait" (Figma 2192:14046). Call dismiss() when done. */
    fun loading(context: Context): Dialog = Dialog(context).apply {
        setContentView(DialogLoadingBinding.inflate(LayoutInflater.from(context)).root)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setCancelable(false)
        show()
    }

    /** Restore Purchases result (Figma 2192:14720 / 2192:14343): happy or sad owl. */
    fun restoreResult(context: Context, pro: Boolean, onOk: () -> Unit = {}) {
        val dialog = BottomSheetDialog(context)
        val b = SheetResultBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(b.root)
        (b.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        // Neutral owl for "no subscription found": a normal result, not a failure.
        b.image.setImageResource(if (pro) R.drawable.img_owl_happy else R.drawable.img_owl_confused)
        b.title.setText(if (pro) R.string.restore_pro else R.string.restore_none)
        b.ok.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { onOk() }
        dialog.show()
    }

    /** "No Connection" sheet with Try Again (Figma 2216:8516). */
    fun noConnection(context: Context, onRetry: () -> Unit) {
        val dialog = BottomSheetDialog(context)
        val b = SheetNoConnectionBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(b.root)
        (b.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        b.tryAgain.setOnClickListener {
            dialog.dismiss()
            onRetry()
        }
        dialog.show()
    }

    /** Elite Tools sheet ("See all", Figma 2147:10443). [onPick] receives the chosen feature. */
    fun eliteTools(context: Context, onPick: (Feature) -> Unit) {
        val dialog = BottomSheetDialog(context)
        val b = SheetEliteToolsBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(b.root)
        (b.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        val density = context.resources.displayMetrics.density
        fun bind(tile: ItemToolCardBinding, feature: Feature, @StringRes title: Int, @StringRes sub: Int, @DrawableRes image: Int, w: Int, h: Int) {
            tile.root.clipToOutline = true
            tile.toolTitle.setText(title)
            tile.toolSubtitle.setText(sub)
            tile.toolImage.setImageResource(image)
            tile.toolImage.updateLayoutParams { width = (w * density).toInt(); height = (h * density).toInt() }
            tile.root.setOnClickListener {
                dialog.dismiss()
                onPick(feature)
            }
        }
        bind(b.tileBrowsing, Feature.BROWSING, R.string.tool_browsing_title, R.string.tool_browsing_sub, R.drawable.img_tool_browsing, 81, 84)
        bind(b.tileListen, Feature.LISTEN_TEXT, R.string.tool_listen_title, R.string.tool_listen_sub, R.drawable.img_tool_listen, 75, 84)
        bind(b.tileYoutube, Feature.YOUTUBE, R.string.tool_youtube_title, R.string.tool_youtube_sub, R.drawable.img_tool_youtube, 82, 60)
        bind(b.tileSanta, Feature.SANTA, R.string.tool_santa_title, R.string.tool_santa_sub, R.drawable.img_tool_santa, 70, 92)
        bind(b.tileFile, Feature.FILE_UPLOAD, R.string.tool_file_title, R.string.tool_file_sub, R.drawable.img_tool_file, 75, 80)
        dialog.show()
    }
}

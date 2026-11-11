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
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemToolCardBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetEliteToolsBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetNoConnectionBinding
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Figma dialogs and bottom sheets shared by several screens. */
object Sheets {

    /** "Are you sure?" dialog with one red action (e.g. Delete chat). */
    fun confirm(
        context: Context,
        @StringRes body: Int,
        @StringRes action: Int,
        onCancel: () -> Unit = {},
        onConfirm: () -> Unit,
    ) {
        val b = DialogConfirmBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context)
        dialog.setContentView(b.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        b.body.setText(body)
        b.action.setText(action)
        b.close.setOnClickListener { dialog.cancel() }
        b.action.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        dialog.setOnCancelListener { onCancel() }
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

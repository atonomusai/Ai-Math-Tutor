package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import android.content.Context
import android.view.View
import androidx.core.view.updateLayoutParams
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.AppLanguages
import com.autonoumus.ai.aitutormathhelpertimeline.ui.settings.ChoiceSheets
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemChoiceBinding
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetOptionsBinding
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Bottom sheet to pick one value (Figma option lists; languages have Search; "Other" lets you type). */
object OptionsSheet {

    fun show(
        context: Context,
        title: String,
        options: List<String>,
        selected: String?,
        searchable: Boolean,
        allowOther: Boolean,
        onPick: (String) -> Unit,
    ) {
        // Language lists use the Figma "Select Language" sheet (flags, search pill, Done).
        if (options.any { it in AppLanguages.FLAGS }) {
            ChoiceSheets.languageList(context, context.getString(R.string.scan_select_language), options, selected, onPick)
            return
        }
        val dialog = BottomSheetDialog(context)
        val b = SheetOptionsBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(b.root)
        (b.root.parent as? android.view.View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        b.title.text = title
        b.search.isVisible = searchable

        fun render(filter: String) {
            b.options.removeAllViews()
            val items = options.filter { it.contains(filter, ignoreCase = true) } +
                if (allowOther && filter.isEmpty()) listOf(context.getString(R.string.form_other)) else emptyList()
            // Language lists use the Figma "Select Language" rows (2202:8740): flag, name, radio.
            val flags = AppLanguages.FLAGS
            val languageList = options.any { it in flags }
            items.forEach { option ->
                val row: View = if (languageList) {
                    ItemChoiceBinding.inflate(LayoutInflater.from(context), b.options, false).apply {
                        val on = option == selected
                        val size = (36 * context.resources.displayMetrics.density).toInt()
                        image.updateLayoutParams { width = size; height = size }
                        image.clipToOutline = true
                        val flag = flags[option]
                        image.isVisible = flag != null
                        flag?.let { image.setImageResource(it) }
                        name.text = option
                        name.setTextColor(context.getColor(if (on) R.color.text_selected else R.color.text_title))
                        radio.setImageResource(if (on) R.drawable.ic_radio_on else R.drawable.ic_radio_off)
                        root.setBackgroundResource(if (on) R.drawable.bg_choice_selected else 0)
                    }.root
                } else {
                    (LayoutInflater.from(context).inflate(R.layout.item_sheet_option, b.options, false) as TextView).apply {
                        text = option
                        val on = option == selected
                        setTextColor(context.getColor(if (on) R.color.text_selected else R.color.text_title))
                        // Selected is shown by a radio mark too, not by colour alone.
                        setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (on) R.drawable.ic_radio_on else R.drawable.ic_radio_off, 0)
                        if (on) setBackgroundResource(R.drawable.bg_choice_selected)
                    }
                }
                row.setOnClickListener {
                    if (allowOther && option == context.getString(R.string.form_other)) {
                        dialog.dismiss()
                        askOther(context, title, onPick)
                    } else {
                        onPick(option)
                        dialog.dismiss()
                    }
                }
                b.options.addView(row)
            }
        }
        b.search.doAfterTextChanged { render(it?.toString().orEmpty().trim()) }
        render("")
        dialog.show()
    }

    fun askOther(context: Context, title: String, onPick: (String) -> Unit) {
        val input = EditText(context).apply { hint = context.getString(R.string.form_other_hint) }
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty()) onPick(value)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}

package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import android.content.Context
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
            items.forEach { option ->
                val row = LayoutInflater.from(context).inflate(R.layout.item_sheet_option, b.options, false) as TextView
                row.text = option
                row.setTextColor(context.getColor(if (option == selected) R.color.text_selected else R.color.text_title))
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

    private fun askOther(context: Context, title: String, onPick: (String) -> Unit) {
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

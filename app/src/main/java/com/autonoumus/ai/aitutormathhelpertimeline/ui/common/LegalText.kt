package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.autonoumus.ai.aitutormathhelpertimeline.R

/** "By continuing, you agree to our Privacy Policy & Terms of Use" with tappable white links. */
fun TextView.setLegalLine() {
    val ctx = context
    val bold = ResourcesCompat.getFont(ctx, R.font.dm_sans_semibold) ?: Typeface.DEFAULT_BOLD
    val text = SpannableStringBuilder("${ctx.getString(R.string.legal_prefix)} ")
    fun link(label: String, url: String) {
        val start = text.length
        text.append(label)
        text.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) {
                runCatching { widget.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }

            override fun updateDrawState(ds: TextPaint) {
                ds.color = 0xFFFFFFFF.toInt()
                ds.isUnderlineText = false
                ds.typeface = bold
            }
        }, start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    link(ctx.getString(R.string.privacy_policy), ctx.getString(R.string.privacy_url))
    text.append(" & ")
    link(ctx.getString(R.string.terms_of_use), ctx.getString(R.string.terms_url))
    setText(text)
    movementMethod = LinkMovementMethod.getInstance()
    highlightColor = 0
}

package com.autonoumus.ai.aitutormathhelpertimeline.domain.model

/** A message from Settings: a feature idea or a support question. */
data class FeedbackMessage(
    val kind: Kind,
    val text: String,
    val title: String? = null,
    /** E-mail to reply to (support messages only). */
    val contact: String? = null,
) {
    enum class Kind(val wire: String) { FEATURE("feature"), SUPPORT("support") }
}

/** Result of sending a [FeedbackMessage]. */
enum class SendResult { SENT, RATE_LIMITED, FAILED }

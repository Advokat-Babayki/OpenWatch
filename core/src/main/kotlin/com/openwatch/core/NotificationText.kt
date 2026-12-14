package com.openwatch.core

object NotificationText {
    /** Prefer the richest available Android representation without duplicating it. */
    fun body(
        messageText: String,
        sender: String,
        bigText: String,
        text: String,
        lines: String,
    ): String = when {
        messageText.isNotBlank() -> if (sender.isNotBlank()) "$sender: $messageText" else messageText
        bigText.isNotBlank() -> bigText
        text.isNotBlank() -> text
        lines.isNotBlank() -> lines
        else -> ""
    }

    fun titleAndBody(title: String, body: String): String = when {
        title.isNotBlank() && body.isNotBlank() -> "$title: $body"
        body.isNotBlank() -> body
        else -> title
    }
}

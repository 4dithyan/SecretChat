package com.ghostclock.app.chat

import com.google.firebase.Timestamp

data class Message(
    val id: String = "",
    val senderId: String = "",
    val type: String = TYPE_TEXT,
    val content: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val status: String = STATUS_SENT
) {
    companion object {
        const val TYPE_TEXT = "text"
        const val TYPE_VOICE = "voice"
        const val TYPE_TRIGGER = "trigger"

        const val STATUS_SENT = "sent"
        const val STATUS_DELIVERED = "delivered"
        const val STATUS_SEEN = "seen"
    }

    fun isVoice() = type == TYPE_VOICE
    fun isTrigger() = type == TYPE_TRIGGER
    fun isSentBy(uid: String) = senderId == uid
}

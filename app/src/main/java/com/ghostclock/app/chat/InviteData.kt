package com.ghostclock.app.chat

/** Incoming pairing invitation stored in Firestore under invites/{recipientUid}. */
data class InviteData(
    val fromUid:   String,
    val channelId: String
)

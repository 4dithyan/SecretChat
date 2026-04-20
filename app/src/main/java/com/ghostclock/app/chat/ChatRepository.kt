package com.ghostclock.app.chat

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Firestore data path:
 *   chats/{channelId}/messages/{messageId}
 *   chats/{channelId}/           (metadata + typing presence)
 */
class ChatRepository(
    private val channelId: String,
    private val myUid: String
) {
    private val db          = Firebase.firestore
    private val channelRef  = db.collection("chats").document(channelId)
    private val messagesRef = channelRef.collection("messages")

    // ── Real-time message stream ──────────────────────────────────────────────

    fun observeMessages(): Flow<List<Message>> = callbackFlow {
        val reg: ListenerRegistration = messagesRef
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val messages = snap.documents.mapNotNull { doc ->
                    try {
                        Message(
                            id        = doc.id,
                            senderId  = doc.getString("senderId")  ?: "",
                            type      = doc.getString("type")      ?: Message.TYPE_TEXT,
                            content   = doc.getString("content")   ?: "",
                            timestamp = doc.getTimestamp("timestamp") ?: Timestamp.now(),
                            status    = doc.getString("status")    ?: Message.STATUS_SENT
                        )
                    } catch (e: Exception) { null }
                }
                trySend(messages)
                // Auto-mark incoming messages as seen
                messages
                    .filter { it.senderId != myUid && it.status != Message.STATUS_SEEN }
                    .forEach { markSeen(it.id) }
            }
        awaitClose { reg.remove() }
    }

    // ── Typing presence ───────────────────────────────────────────────────────

    fun updateTypingStatus(isTyping: Boolean) {
        val field = "typing_$myUid"
        if (isTyping) {
            channelRef.update(field, Timestamp.now())
                .addOnFailureListener {
                    // If doc doesn't exist yet, create it
                    channelRef.set(mapOf(field to Timestamp.now()), com.google.firebase.firestore.SetOptions.merge())
                }
        } else {
            channelRef.update(field, FieldValue.delete())
                .addOnFailureListener { /* ignore */ }
        }
    }

    fun observePartnerTyping(partnerUid: String): Flow<Boolean> = callbackFlow {
        val reg = channelRef.addSnapshotListener { snap, _ ->
            val ts = snap?.getTimestamp("typing_$partnerUid")
            val isTyping = ts != null &&
                    (Timestamp.now().seconds - ts.seconds) < 5L
            trySend(isTyping)
        }
        awaitClose { reg.remove() }
    }

    // ── Recording presence ────────────────────────────────────────────────────

    fun updateRecordingStatus(isRecording: Boolean) {
        val field = "recording_$myUid"
        if (isRecording) {
            channelRef.update(field, Timestamp.now())
                .addOnFailureListener {
                    channelRef.set(mapOf(field to Timestamp.now()), com.google.firebase.firestore.SetOptions.merge())
                }
        } else {
            channelRef.update(field, FieldValue.delete())
                .addOnFailureListener { /* ignore */ }
        }
    }

    fun observePartnerRecording(partnerUid: String): Flow<Boolean> = callbackFlow {
        val reg = channelRef.addSnapshotListener { snap, _ ->
            val ts = snap?.getTimestamp("recording_$partnerUid")
            // Consider "recording" stale after 60 s (max voice length is 45 s)
            val isRecording = ts != null &&
                    (Timestamp.now().seconds - ts.seconds) < 60L
            trySend(isRecording)
        }
        awaitClose { reg.remove() }
    }

    // ── Sending ───────────────────────────────────────────────────────────────

    suspend fun sendText(text: String) {
        val docRef = messagesRef.add(
            mapOf(
                "senderId"  to myUid,
                "type"      to Message.TYPE_TEXT,
                "content"   to text,
                "timestamp" to Timestamp.now(),
                "status"    to Message.STATUS_SENT
            )
        ).await()
        messagesRef.document(docRef.id)
            .update("status", Message.STATUS_DELIVERED)
    }

    suspend fun sendVoice(base64: String) {
        messagesRef.add(
            mapOf(
                "senderId"  to myUid,
                "type"      to Message.TYPE_VOICE,
                "content"   to base64,
                "timestamp" to Timestamp.now(),
                "status"    to Message.STATUS_SENT
            )
        ).await()
    }

    suspend fun sendTrigger() {
        val docRef = messagesRef.add(
            mapOf(
                "senderId"  to myUid,
                "type"      to Message.TYPE_TRIGGER,
                "content"   to "ping",
                "timestamp" to Timestamp.now(),
                "status"    to Message.STATUS_SENT
            )
        ).await()

        messagesRef.document(docRef.id)
            .update("status", Message.STATUS_DELIVERED)
    }

    // ── Delete ────────────────────────────────────────────────────────────────

    suspend fun deleteMessage(messageId: String) {
        messagesRef.document(messageId).delete().await()
    }

    // ── Status ────────────────────────────────────────────────────────────────

    private fun markSeen(messageId: String) {
        messagesRef.document(messageId).update("status", Message.STATUS_SEEN)
    }

    // ── Channel setup ─────────────────────────────────────────────────────────

    suspend fun createOrVerifyChannel(partnerUid: String): Boolean {
        return try {
            val snap = channelRef.get().await()
            if (!snap.exists()) {
                channelRef.set(
                    mapOf(
                        "members"   to listOf(myUid, partnerUid),
                        "paired"    to true,
                        "createdAt" to Timestamp.now()
                    )
                ).await()
            } else {
                @Suppress("UNCHECKED_CAST")
                val members = snap.get("members") as? List<String> ?: emptyList()
                if (myUid !in members) return false
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    // ── Invite system (one-sided pairing) ─────────────────────────────────────

    companion object {

        /**
         * Called by the INVITER (Person A).
         * Writes an invite document to invites/{partnerUid} so the partner
         * auto-detects it in real-time and joins without manual input.
         */
        suspend fun sendInvite(
            db:         FirebaseFirestore,
            myUid:      String,
            partnerUid: String,
            channelId:  String
        ) {
            db.collection("invites").document(partnerUid)
                .set(
                    mapOf(
                        "from"      to myUid,
                        "channelId" to channelId,
                        "timestamp" to Timestamp.now()
                    )
                ).await()
        }

        /**
         * Called by the JOINER (Person B).
         * Emits an InviteData whenever someone writes an invite for this user.
         * Emits null when the invite is deleted (already accepted/cancelled).
         */
        fun observeIncomingInvite(
            db:    FirebaseFirestore,
            myUid: String
        ): Flow<InviteData?> = callbackFlow {
            val reg = db.collection("invites").document(myUid)
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        val from      = snap.getString("from")      ?: return@addSnapshotListener
                        val channelId = snap.getString("channelId") ?: return@addSnapshotListener
                        trySend(InviteData(from, channelId))
                    } else {
                        trySend(null)
                    }
                }
            awaitClose { reg.remove() }
        }

        /**
         * Called by the JOINER after detecting an invite.
         * Creates/verifies the channel then removes the invite document.
         */
        suspend fun acceptInvite(
            db:        FirebaseFirestore,
            myUid:     String,
            invite:    InviteData
        ): Boolean {
            return try {
                val channelRef = db.collection("chats").document(invite.channelId)
                val snap = channelRef.get().await()
                if (!snap.exists()) {
                    channelRef.set(
                        mapOf(
                            "members"   to listOf(invite.fromUid, myUid),
                            "paired"    to true,
                            "createdAt" to Timestamp.now()
                        )
                    ).await()
                }
                // Clean up the invite so it doesn't re-trigger
                db.collection("invites").document(myUid).delete().await()
                true
            } catch (e: Exception) {
                false
            }
        }

        /** Inviter: also cleans up their outgoing invite if they cancel. */
        fun cancelInvite(db: FirebaseFirestore, partnerUid: String) {
            db.collection("invites").document(partnerUid).delete()
        }
    }
}


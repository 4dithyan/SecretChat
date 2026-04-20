package com.ghostclock.app.utils

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.tasks.await

/**
 * Ensures the app is signed in to Firebase anonymously before any Firestore operation.
 * Anonymous auth keeps the app disguised — no email/password or personal data.
 */
object FirebaseAuthHelper {

    private val auth: FirebaseAuth get() = Firebase.auth

    /** Returns true if already signed in or sign-in succeeds. */
    suspend fun ensureSignedIn(): Boolean {
        if (auth.currentUser != null) return true
        return try {
            auth.signInAnonymously().await()
            auth.currentUser != null
        } catch (e: Exception) {
            false
        }
    }

    fun isSignedIn(): Boolean = auth.currentUser != null
}

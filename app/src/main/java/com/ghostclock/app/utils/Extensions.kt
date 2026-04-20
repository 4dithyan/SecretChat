package com.ghostclock.app.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.widget.Toast
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// ── View visibility helpers ────────────────────────────────────────────────

fun View.show()      { visibility = View.VISIBLE  }
fun View.hide()      { visibility = View.GONE      }
fun View.invisible() { visibility = View.INVISIBLE }

// ── Toast shortcut ─────────────────────────────────────────────────────────

fun Context.toast(msg: String, long: Boolean = false) {
    Toast.makeText(this, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

// ── Clipboard ──────────────────────────────────────────────────────────────

fun Context.copyToClipboard(label: String, text: String) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    toast("Copied to clipboard")
}

// ── Timestamp formatting ───────────────────────────────────────────────────

fun Timestamp.toFormattedTime(): String {
    val date   = toDate()
    val msgCal = Calendar.getInstance().also { it.time = date }
    val now    = Calendar.getInstance()
    return when {
        msgCal.get(Calendar.YEAR)       == now.get(Calendar.YEAR) &&
        msgCal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) ->
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
        else ->
            SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
    }
}

// ── UID validation ─────────────────────────────────────────────────────────

/** A valid UID is exactly 16 uppercase alphanumeric characters. */
fun String.isValidUid(): Boolean =
    length == 16 && all { it.isLetterOrDigit() }

// ── Dimensions ─────────────────────────────────────────────────────────────

fun Int.dpToPx(context: Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

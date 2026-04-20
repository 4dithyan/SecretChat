package com.ghostclock.app.chat

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * AMR-NB audio recorder.
 * Max duration: 45 s  → ~ 67 KB raw → ~90 KB base64 (well within Firestore 1 MB doc limit).
 */
class AudioRecorder(private val context: Context) {

    companion object {
        private const val MAX_DURATION_MS = 45_000
    }

    private var recorder:   MediaRecorder? = null
    private var outputFile: File?          = null
    private var startMs     = 0L

    var isRecording = false
        private set

    fun start() {
        val file = File(context.cacheDir, "rec_${System.currentTimeMillis()}.amr")
        outputFile = file

        recorder = (
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                MediaRecorder(context)
            else
                @Suppress("DEPRECATION") MediaRecorder()
        ).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.AMR_NB)
            setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
            setAudioSamplingRate(8_000)
            setAudioEncodingBitRate(12_200)
            setMaxDuration(MAX_DURATION_MS)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        startMs     = System.currentTimeMillis()
        isRecording = true
    }

    /** Returns base64-encoded audio or null if too large / error. */
    suspend fun stop(): String? = withContext(Dispatchers.IO) {
        try {
            recorder?.apply { stop(); release() }
            recorder    = null
            isRecording = false

            val file  = outputFile ?: return@withContext null
            val bytes = file.readBytes()
            file.delete()

            // Safety: reject if raw bytes exceed ~750 KB (base64 overhead ~33 %)
            if (bytes.size > 750_000) return@withContext null

            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            recorder    = null
            isRecording = false
            null
        }
    }

    fun cancel() {
        try {
            recorder?.apply { stop(); release() }
        } catch (_: Exception) {}
        recorder    = null
        isRecording = false
        outputFile?.delete()
        outputFile  = null
    }

    fun elapsedMs(): Long = if (isRecording) System.currentTimeMillis() - startMs else 0L
}

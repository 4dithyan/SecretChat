package com.ghostclock.app.chat

import android.content.Context
import android.media.MediaPlayer
import android.util.Base64
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * Manages playback of a single voice message.
 * Each item in the RecyclerView gets its own player instance.
 */
class VoiceMessagePlayer {

    private var mediaPlayer: MediaPlayer? = null
    private var tempFile:    File?        = null
    private var tickJob:     Job?         = null
    private var isPlaying = false

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /** Toggle play / pause. Prepares the player on first call. */
    fun toggle(
        context:    Context,
        base64:     String,
        playBtn:    ImageButton,
        seekBar:    SeekBar,
        tvDuration: TextView,
        playIcon:   Int,
        pauseIcon:  Int
    ) {
        if (isPlaying) {
            pause(playBtn, playIcon)
        } else if (mediaPlayer != null) {
            resume(playBtn, seekBar, tvDuration, playIcon, pauseIcon)
        } else {
            prepare(context, base64, playBtn, seekBar, tvDuration, playIcon, pauseIcon)
        }
    }

    private fun prepare(
        context:    Context,
        base64:     String,
        playBtn:    ImageButton,
        seekBar:    SeekBar,
        tvDuration: TextView,
        playIcon:   Int,
        pauseIcon:  Int
    ) {
        try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            val file  = File(context.cacheDir, "vc_${System.currentTimeMillis()}.amr")
            FileOutputStream(file).use { it.write(bytes) }
            tempFile = file

            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
            }
            isPlaying = true
            playBtn.setImageResource(pauseIcon)
            startTick(playBtn, seekBar, tvDuration, playIcon)

            mediaPlayer?.setOnCompletionListener {
                isPlaying = false
                tickJob?.cancel()
                playBtn.setImageResource(playIcon)
                seekBar.progress = 0
                tvDuration.text  = formatMs(mediaPlayer?.duration ?: 0)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun resume(
        playBtn:    ImageButton,
        seekBar:    SeekBar,
        tvDuration: TextView,
        playIcon:   Int,
        pauseIcon:  Int
    ) {
        mediaPlayer?.start()
        isPlaying = true
        playBtn.setImageResource(pauseIcon)
        startTick(playBtn, seekBar, tvDuration, playIcon)
    }

    private fun pause(playBtn: ImageButton, playIcon: Int) {
        mediaPlayer?.pause()
        isPlaying = false
        tickJob?.cancel()
        playBtn.setImageResource(playIcon)
    }

    private fun startTick(
        playBtn:    ImageButton,
        seekBar:    SeekBar,
        tvDuration: TextView,
        playIcon:   Int
    ) {
        val player = mediaPlayer ?: return
        seekBar.max = player.duration
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isPlaying) {
                seekBar.progress  = player.currentPosition
                tvDuration.text   = formatMs(player.currentPosition)
                delay(200L)
            }
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) player.seekTo(progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar)  {}
        })
    }

    fun release() {
        tickJob?.cancel()
        mediaPlayer?.release()
        mediaPlayer = null
        tempFile?.delete()
        tempFile = null
        isPlaying = false
    }

    private fun formatMs(ms: Int): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}

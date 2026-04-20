package com.ghostclock.app.chat

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnimationUtils
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ghostclock.app.R
import com.ghostclock.app.databinding.ItemMessageReceivedBinding
import com.ghostclock.app.databinding.ItemMessageSentBinding
import com.ghostclock.app.databinding.ItemRecordingIndicatorBinding
import com.ghostclock.app.databinding.ItemTypingIndicatorBinding
import com.ghostclock.app.databinding.ItemVoiceReceivedBinding
import com.ghostclock.app.databinding.ItemVoiceSentBinding
import java.text.SimpleDateFormat
import java.util.Locale

class ChatAdapter(
    private val myUid: String,
    private val onDeleteMessage: (messageId: String) -> Unit
) : ListAdapter<Message, RecyclerView.ViewHolder>(DIFF) {

    private val animatedIds   = mutableSetOf<String>()
    private var showTyping    = false
    private var showRecording = false
    private val timeFmt       = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val voicePlayers  = mutableMapOf<String, VoiceMessagePlayer>()

    companion object {
        private const val TYPE_TEXT_SENT      = 0
        private const val TYPE_TEXT_RECEIVED  = 1
        private const val TYPE_VOICE_SENT     = 2
        private const val TYPE_VOICE_RECEIVED = 3
        private const val TYPE_TYPING         = 4
        private const val TYPE_RECORDING      = 5

        private val DIFF = object : DiffUtil.ItemCallback<Message>() {
            override fun areItemsTheSame(a: Message, b: Message) = a.id == b.id
            override fun areContentsTheSame(a: Message, b: Message) = a == b
        }
    }

    // ── Typing indicator ──────────────────────────────────────────────────────

    fun setPartnerTyping(isTyping: Boolean) {
        if (showTyping == isTyping) return
        showTyping = isTyping
        notifyDataSetChanged()
    }

    fun setPartnerRecording(isRecording: Boolean) {
        if (showRecording == isRecording) return
        showRecording = isRecording
        notifyDataSetChanged()
    }

    // ── List submit with pop-in tracking ─────────────────────────────────────

    fun submitListWithAnimation(newList: List<Message>) {
        val oldIds = currentList.map { it.id }.toSet()
        newList.filter { it.id !in oldIds }.forEach { animatedIds.add(it.id) }
        submitList(newList)
    }

    // ── Count & type ─────────────────────────────────────────────────────────

    // Recording takes priority over typing in the indicator slot
    private val showIndicator get() = showRecording || showTyping

    override fun getItemCount() = super.getItemCount() + if (showIndicator) 1 else 0

    override fun getItemViewType(position: Int): Int {
        if (showIndicator && position == itemCount - 1)
            return if (showRecording) TYPE_RECORDING else TYPE_TYPING
        val msg = getItem(position)
        return when {
            msg.type == Message.TYPE_VOICE && msg.senderId == myUid -> TYPE_VOICE_SENT
            msg.type == Message.TYPE_VOICE && msg.senderId != myUid -> TYPE_VOICE_RECEIVED
            msg.senderId == myUid                                   -> TYPE_TEXT_SENT
            else                                                     -> TYPE_TEXT_RECEIVED
        }
    }

    // ── ViewHolder creation ───────────────────────────────────────────────────

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_TEXT_SENT      -> SentVH(ItemMessageSentBinding.inflate(inf, parent, false))
            TYPE_TEXT_RECEIVED  -> ReceivedVH(ItemMessageReceivedBinding.inflate(inf, parent, false))
            TYPE_VOICE_SENT     -> VoiceSentVH(ItemVoiceSentBinding.inflate(inf, parent, false))
            TYPE_VOICE_RECEIVED -> VoiceReceivedVH(ItemVoiceReceivedBinding.inflate(inf, parent, false))
            TYPE_TYPING         -> TypingVH(ItemTypingIndicatorBinding.inflate(inf, parent, false))
            else                -> RecordingVH(ItemRecordingIndicatorBinding.inflate(inf, parent, false))
        }
    }

    // ── Binding ───────────────────────────────────────────────────────────────

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (getItemViewType(position) == TYPE_TYPING) {
            (holder as TypingVH).bind(); return
        }
        if (getItemViewType(position) == TYPE_RECORDING) {
            (holder as RecordingVH).bind(); return
        }
        val msg = getItem(position)
        maybeAnimate(holder.itemView, msg.id)
        when (holder) {
            is SentVH          -> holder.bind(msg)
            is ReceivedVH      -> holder.bind(msg)
            is VoiceSentVH     -> holder.bind(msg)
            is VoiceReceivedVH -> holder.bind(msg)
        }
    }

    private fun maybeAnimate(view: View, id: String) {
        if (id in animatedIds) {
            animatedIds.remove(id)
            view.alpha  = 0f
            view.scaleY = 0.85f
            val anim = AnimationUtils.loadAnimation(view.context, R.anim.message_pop_in)
            view.startAnimation(anim)
            view.animate().alpha(1f).scaleY(1f).setDuration(180).start()
        }
    }

    // ── ViewHolders ───────────────────────────────────────────────────────────

    inner class SentVH(private val b: ItemMessageSentBinding) :
        RecyclerView.ViewHolder(b.root) {

        fun bind(msg: Message) {
            b.tvMessageText.text   = msg.content
            b.tvTimestamp.text     = timeFmt.format(msg.timestamp.toDate())
            b.ivStatus.setImageResource(statusIcon(msg.status))

            b.root.setOnLongClickListener {
                onDeleteMessage(msg.id)
                true
            }
        }
    }

    inner class ReceivedVH(private val b: ItemMessageReceivedBinding) :
        RecyclerView.ViewHolder(b.root) {

        fun bind(msg: Message) {
            b.tvMessageText.text = msg.content
            b.tvTimestamp.text   = timeFmt.format(msg.timestamp.toDate())
        }
    }

    inner class VoiceSentVH(private val b: ItemVoiceSentBinding) :
        RecyclerView.ViewHolder(b.root) {

        private val player = VoiceMessagePlayer()

        fun bind(msg: Message) {
            voicePlayers[msg.id] = player
            b.tvTimestamp.text = timeFmt.format(msg.timestamp.toDate())
            b.ivStatus.setImageResource(statusIcon(msg.status))

            b.btnPlay.setOnClickListener {
                player.toggle(
                    context    = b.root.context,
                    base64     = msg.content,
                    playBtn    = b.btnPlay,
                    seekBar    = b.seekbarVoice,
                    tvDuration = b.tvDuration,
                    playIcon   = R.drawable.ic_play,
                    pauseIcon  = R.drawable.ic_pause
                )
            }

            b.root.setOnLongClickListener {
                onDeleteMessage(msg.id)
                true
            }
        }
    }

    inner class VoiceReceivedVH(private val b: ItemVoiceReceivedBinding) :
        RecyclerView.ViewHolder(b.root) {

        private val player = VoiceMessagePlayer()

        fun bind(msg: Message) {
            voicePlayers[msg.id] = player
            b.tvTimestamp.text = timeFmt.format(msg.timestamp.toDate())

            b.btnPlay.setOnClickListener {
                player.toggle(
                    context    = b.root.context,
                    base64     = msg.content,
                    playBtn    = b.btnPlay,
                    seekBar    = b.seekbarVoice,
                    tvDuration = b.tvDuration,
                    playIcon   = R.drawable.ic_play,
                    pauseIcon  = R.drawable.ic_pause
                )
            }
        }
    }

    inner class TypingVH(private val b: ItemTypingIndicatorBinding) :
        RecyclerView.ViewHolder(b.root) {

        private var animators: List<ObjectAnimator> = emptyList()

        fun bind() {
            animators.forEach { it.cancel() }
            val dots = listOf(b.typingDot1, b.typingDot2, b.typingDot3)
            animators = dots.mapIndexed { i, dot ->
                ObjectAnimator.ofFloat(dot, "translationY", 0f, -10f).apply {
                    duration    = 450
                    startDelay  = (i * 140).toLong()
                    repeatMode  = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                }.also { it.start() }
            }
        }
    }

    inner class RecordingVH(private val b: ItemRecordingIndicatorBinding) :
        RecyclerView.ViewHolder(b.root) {

        private var animators: List<ObjectAnimator> = emptyList()

        fun bind() {
            animators.forEach { it.cancel() }
            val bars = listOf(b.recBar1, b.recBar2, b.recBar3, b.recBar4, b.recBar5)
            val peaks = listOf(0.75f, 1.0f, 0.45f, 0.85f, 0.6f)
            animators = bars.mapIndexed { i, bar ->
                ObjectAnimator.ofFloat(bar, "scaleY", 0.1f, peaks[i]).apply {
                    duration     = (380 + i * 55).toLong()
                    startDelay   = (i * 70).toLong()
                    repeatMode   = ValueAnimator.REVERSE
                    repeatCount  = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                }.also { it.start() }
            }
            // Pulse the mic icon alpha
            ObjectAnimator.ofFloat(b.ivRecMic, "alpha", 0.4f, 1.0f).apply {
                duration    = 700
                repeatMode  = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
            }.start()
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun statusIcon(status: String) = when (status) {
        Message.STATUS_DELIVERED -> R.drawable.ic_check_double
        Message.STATUS_SEEN      -> R.drawable.ic_check_double_blue
        else                     -> R.drawable.ic_check_single
    }

    fun releaseAll() {
        voicePlayers.values.forEach { it.release() }
        voicePlayers.clear()
    }
}

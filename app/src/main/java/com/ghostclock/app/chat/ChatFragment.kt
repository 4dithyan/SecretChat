package com.ghostclock.app.chat

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import com.ghostclock.app.R
import com.ghostclock.app.databinding.FragmentChatBinding
import com.ghostclock.app.notifications.StealthNotificationManager
import com.ghostclock.app.utils.SecretKeyManager
import com.ghostclock.app.utils.toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.fragment.app.activityViewModels
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase

/**
 * The hidden chat screen.
 * Back-press always returns to AlarmListFragment to keep chat hidden from history.
 */
class ChatFragment : Fragment() {

    private var _b: FragmentChatBinding? = null
    private val b get() = _b!!

    // activityViewModels() → ViewModel survives navigation so the Firestore
    // listener keeps running (and notifications fire) even on the alarm list.
    private val vm: ChatViewModel by activityViewModels()
    private lateinit var chatAdapter: ChatAdapter
    private val recorder by lazy { AudioRecorder(requireContext()) }

    // Recording timer
    private val timerHandler  = Handler(Looper.getMainLooper())
    private var elapsedSeconds = 0
    private val timerRunnable  = object : Runnable {
        override fun run() {
            elapsedSeconds++
            val m = elapsedSeconds / 60
            val s = elapsedSeconds % 60
            b.tvRecordingTimer.text = "$m:${s.toString().padStart(2, '0')}"
            timerHandler.postDelayed(this, 1000)
        }
    }

    // Waveform animators
    private var waveAnimators: List<ObjectAnimator> = emptyList()

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecording()
        else requireContext().toast("Microphone permission needed for voice messages")
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _b = FragmentChatBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        interceptBackPress()
        setupToolbar()
        setupRecyclerView()
        setupInput()
        observeViewModel()
        vm.initialize()
    }

    // ── Back-stack safety ─────────────────────────────────────────────────────

    private fun interceptBackPress() {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            if (recorder.isRecording) {
                cancelRecording()
            } else {
                findNavController().popBackStack(R.id.alarmListFragment, false)
            }
        }
    }

    // ── Toolbar ───────────────────────────────────────────────────────────────

    private fun setupToolbar() {
        b.toolbar.setNavigationOnClickListener {
            findNavController().popBackStack(R.id.alarmListFragment, false)
        }
        b.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Disconnect")
                .setMessage("Clear this connection? You will need to re-enter your partner\u2019s key to reconnect.")
                .setPositiveButton("Disconnect") { _, _ -> performLogout() }
                .setNegativeButton("Cancel", null)
                .show()
        }
        b.btnTriggerNotif.setOnClickListener {
            // Force fire "updates pending" push on partner device
            vm.sendTrigger()
            requireContext().toast("Update pushed to partner")
        }
    }

    private fun performLogout() {
        SecretKeyManager.getInstance(requireContext()).clearPairing()
        Firebase.auth.signOut()
        findNavController().popBackStack(R.id.alarmListFragment, false)
    }

    // ── RecyclerView ──────────────────────────────────────────────────────────

    private fun setupRecyclerView() {
        chatAdapter = ChatAdapter(
            myUid = vm.getMyUid(),
            onDeleteMessage = { messageId -> confirmDelete(messageId) }
        )
        b.rvMessages.apply {
            layoutManager = LinearLayoutManager(context).also { it.stackFromEnd = true }
            adapter        = chatAdapter
            setHasFixedSize(false)
        }
    }

    private fun confirmDelete(messageId: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Delete message")
            .setMessage("This message will be deleted for both users.")
            .setPositiveButton("Delete") { _, _ -> vm.deleteMessage(messageId) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ── Input bar ─────────────────────────────────────────────────────────────

    private fun setupInput() {
        // Toggle send ↔ mic
        b.etMessage.doOnTextChanged { text, _, _, _ ->
            val hasText = !text.isNullOrBlank()
            b.btnSend.visibility = if (hasText) View.VISIBLE else View.GONE
            b.btnMic.visibility  = if (hasText) View.GONE    else View.VISIBLE
            vm.onUserTyping(hasText)
        }

        b.btnSend.setOnClickListener {
            val text = b.etMessage.text.toString().trim()
            if (text.isNotEmpty()) {
                vm.sendText(text)
                b.etMessage.text?.clear()
            }
        }

        // ── Mic tap → start recording ─────────────────────────────────────────
        b.btnMic.setOnClickListener {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) {
                startRecording()
            } else {
                micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        // ── Send voice ────────────────────────────────────────────────────────
        b.btnSendVoice.setOnClickListener { stopAndSendRecording() }

        // ── Cancel voice ──────────────────────────────────────────────────────
        b.btnCancelVoice.setOnClickListener { cancelRecording() }
    }

    // ── Recording ─────────────────────────────────────────────────────────────

    private fun startRecording() {
        try {
            recorder.start()
            vm.onUserRecording(true)          // ← broadcast to partner
            b.layoutInput.visibility     = View.GONE
            b.layoutRecording.visibility = View.VISIBLE
            elapsedSeconds = 0
            b.tvRecordingTimer.text = "0:00"
            timerHandler.post(timerRunnable)
            b.ivRecDot.startAnimation(
                android.view.animation.AnimationUtils.loadAnimation(context, R.anim.pulse)
            )
            startWaveform()
        } catch (_: Exception) {
            requireContext().toast("Could not start recording")
        }
    }

    private fun stopAndSendRecording() {
        if (!recorder.isRecording) return
        stopRecordingUI()
        lifecycleScope.launch {
            val base64 = recorder.stop()
            if (base64 != null) {
                vm.sendVoice(base64)
            } else {
                requireContext().toast(getString(R.string.error_voice_too_long))
            }
        }
    }

    private fun cancelRecording() {
        if (recorder.isRecording) recorder.cancel()
        stopRecordingUI()
    }

    private fun stopRecordingUI() {
        timerHandler.removeCallbacks(timerRunnable)
        b.ivRecDot.clearAnimation()
        stopWaveform()
        b.layoutRecording.visibility = View.GONE
        b.layoutInput.visibility     = View.VISIBLE
        vm.onUserRecording(false)             // ← clear partner's indicator
    }

    // ── Waveform animation ────────────────────────────────────────────────────

    private fun startWaveform() {
        val bars = listOf(b.waveBar1, b.waveBar2, b.waveBar3, b.waveBar4, b.waveBar5)
        val peakScales = listOf(0.8f, 1.0f, 0.5f, 0.9f, 0.65f) // stagger heights
        waveAnimators = bars.mapIndexed { i, bar ->
            ObjectAnimator.ofFloat(bar, "scaleY", 0.15f, peakScales[i]).apply {
                duration     = (400 + i * 60).toLong()
                startDelay   = (i * 80).toLong()
                repeatMode   = ValueAnimator.REVERSE
                repeatCount  = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
            }.also { it.start() }
        }
    }

    private fun stopWaveform() {
        waveAnimators.forEach { it.cancel() }
        waveAnimators = emptyList()
        // Reset bars to original height
        listOf(b.waveBar1, b.waveBar2, b.waveBar3, b.waveBar4, b.waveBar5)
            .forEach { it.scaleY = 1f }
    }

    // ── Observers ─────────────────────────────────────────────────────────────

    private fun observeViewModel() {
        vm.messages.observe(viewLifecycleOwner) { msgs ->
            // Filter out the trigger dummy messages so they don't break the UI
            val visibleMsgs = msgs.filter { !it.isTrigger() }
            chatAdapter.submitListWithAnimation(visibleMsgs)
            if (visibleMsgs.isNotEmpty()) b.rvMessages.scrollToPosition(visibleMsgs.lastIndex)
        }

        vm.partnerTyping.observe(viewLifecycleOwner) { isTyping ->
            chatAdapter.setPartnerTyping(isTyping)
            if (isTyping) b.rvMessages.smoothScrollToPosition(chatAdapter.itemCount - 1)
        }

        vm.partnerRecording.observe(viewLifecycleOwner) { isRecording ->
            chatAdapter.setPartnerRecording(isRecording)
            if (isRecording) b.rvMessages.smoothScrollToPosition(chatAdapter.itemCount - 1)
        }
    }

    /** Tell the notification engine the chat screen is visible — suppress stealth notifications. */
    override fun onResume() {
        super.onResume()
        StealthNotificationManager.chatVisible = true
    }

    /** Chat no longer visible — allow stealth notifications again. */
    override fun onPause() {
        super.onPause()
        StealthNotificationManager.chatVisible = false
    }

    override fun onDestroyView() {
        timerHandler.removeCallbacks(timerRunnable)
        stopWaveform()
        chatAdapter.releaseAll()
        if (recorder.isRecording) recorder.cancel()
        StealthNotificationManager.chatVisible = false
        super.onDestroyView()
        _b = null
    }
}

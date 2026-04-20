package com.ghostclock.app.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.ghostclock.app.notifications.StealthNotificationManager
import com.ghostclock.app.utils.FirebaseAuthHelper
import com.ghostclock.app.utils.SecretKeyManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val secretMgr = SecretKeyManager.getInstance(application)
    private val myUid     = secretMgr.getMyUid()
    private val partnerUid = secretMgr.getPartnerUid() ?: ""
    private val channelId = secretMgr.getChannelId() ?: ""

    private var repo: ChatRepository? = null

    private val _messages       = MutableLiveData<List<Message>>(emptyList())
    val messages: LiveData<List<Message>> get() = _messages

    private val _uiState        = MutableLiveData<UiState>(UiState.Idle)
    val uiState: LiveData<UiState> get() = _uiState

    private val _partnerTyping   = MutableLiveData(false)
    val partnerTyping: LiveData<Boolean> get() = _partnerTyping

    private val _partnerRecording = MutableLiveData(false)
    val partnerRecording: LiveData<Boolean> get() = _partnerRecording

    enum class UiState { Idle, Sending, Error }

    fun getMyUid() = myUid

    // ── Initialise ────────────────────────────────────────────────────────────

    fun initialize() {
        if (channelId.isEmpty()) return
        if (repo != null)        return
        repo = ChatRepository(channelId, myUid)
        viewModelScope.launch {
            FirebaseAuthHelper.ensureSignedIn()
            listenForMessages()
            if (partnerUid.isNotEmpty()) {
                listenForTyping()
                listenForRecording()
            }
        }
    }

    /**
     * Tracks the IDs of partner messages we've already seen.
     * Makes it easier to handle additions without counts getting wonky around deleted messages.
     */
    private var lastPartnerMsgIds: Set<String>? = null

    private fun listenForMessages() {
        viewModelScope.launch {
            repo?.observeMessages()?.collect { msgs ->
                _messages.postValue(msgs)
                detectAndNotifyNewPartnerMessages(msgs)
            }
        }
    }

    private fun detectAndNotifyNewPartnerMessages(msgs: List<Message>) {
        val partnerMsgs = msgs.filter { it.senderId == partnerUid && partnerUid.isNotEmpty() }
        val currentIds = partnerMsgs.map { it.id }.toSet()

        if (lastPartnerMsgIds == null) {
            // First snapshot — baseline, don't notify (would spam on re-entry)
            lastPartnerMsgIds = currentIds
            return
        }

        val newMsgs = partnerMsgs.filter { it.id !in lastPartnerMsgIds!! }
        for (msg in newMsgs) {
            val isForce = msg.isTrigger()
            StealthNotificationManager.onMessageReceived(getApplication(), isForce)
        }

        lastPartnerMsgIds = currentIds
    }

    private fun listenForTyping() {
        viewModelScope.launch {
            repo?.observePartnerTyping(partnerUid)?.collect { isTyping ->
                _partnerTyping.postValue(isTyping)
            }
        }
    }

    private fun listenForRecording() {
        viewModelScope.launch {
            repo?.observePartnerRecording(partnerUid)?.collect { isRecording ->
                _partnerRecording.postValue(isRecording)
            }
        }
    }

    // ── Typing indicator ──────────────────────────────────────────────────────

    private var typingClearJob: Job? = null

    /** Called when user starts/stops recording a voice message. */
    fun onUserRecording(isRecording: Boolean) {
        repo?.updateRecordingStatus(isRecording)
    }

    /** Called whenever the user changes the text in the input field. */
    fun onUserTyping(hasText: Boolean) {
        if (hasText) {
            repo?.updateTypingStatus(true)
            typingClearJob?.cancel()
            typingClearJob = viewModelScope.launch {
                delay(3000) // clear "typing" after 3 s of no input
                repo?.updateTypingStatus(false)
            }
        } else {
            typingClearJob?.cancel()
            repo?.updateTypingStatus(false)
        }
    }

    // ── Send ──────────────────────────────────────────────────────────────────

    fun sendText(text: String) {
        if (text.isBlank()) return
        // Clear typing immediately when sending
        typingClearJob?.cancel()
        repo?.updateTypingStatus(false)
        _uiState.value = UiState.Sending
        viewModelScope.launch {
            try {
                repo?.sendText(text)
                _uiState.postValue(UiState.Idle)
            } catch (_: Exception) {
                _uiState.postValue(UiState.Error)
            }
        }
    }

    fun sendVoice(base64: String) {
        _uiState.value = UiState.Sending
        viewModelScope.launch {
            try {
                repo?.sendVoice(base64)
                _uiState.postValue(UiState.Idle)
            } catch (_: Exception) {
                _uiState.postValue(UiState.Error)
            }
        }
    }

    fun sendTrigger() {
        _uiState.value = UiState.Sending
        viewModelScope.launch {
            try {
                repo?.sendTrigger()
                _uiState.postValue(UiState.Idle)
            } catch (_: Exception) {
                _uiState.postValue(UiState.Error)
            }
        }
    }

    // ── Delete ────────────────────────────────────────────────────────────────

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            try {
                repo?.deleteMessage(messageId)
            } catch (_: Exception) {
                _uiState.postValue(UiState.Error)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        repo?.updateTypingStatus(false)
        repo?.updateRecordingStatus(false)
    }
}

package com.ghostclock.app.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.ghostclock.app.R
import com.ghostclock.app.databinding.FragmentChatSetupBinding
import com.ghostclock.app.utils.FirebaseAuthHelper
import com.ghostclock.app.utils.SecretKeyManager
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ChatSetupFragment : Fragment() {

    private var _b: FragmentChatSetupBinding? = null
    private val b get() = _b!!

    private val db = Firebase.firestore
    private lateinit var secretMgr: SecretKeyManager
    private var inviteListeningJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _b = FragmentChatSetupBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        secretMgr = SecretKeyManager.getInstance(requireContext())

        b.tvMyUid.text = secretMgr.getMyUid()

        b.btnCopyUid.setOnClickListener   { copyMyKey() }
        b.btnConnect.setOnClickListener    { onConnectClicked() }

        // Start auth + invite listener
        lifecycleScope.launch {
            setWaitingStatus("Signing in…")
            try {
                FirebaseAuthHelper.ensureSignedIn()
                setWaitingStatus("Listening for invitation…")
                startListeningForInvite()
            } catch (e: Exception) {
                setWaitingStatus("Auth failed: ${e.message}")
            }
        }
    }

    // ── Clipboard ─────────────────────────────────────────────────────────────

    private fun copyMyKey() {
        val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("key", secretMgr.getMyUid()))
        toast("Key copied!")
    }

    // ── Person B: listen passively ──────────────────────────────────────────

    private fun startListeningForInvite() {
        inviteListeningJob?.cancel()
        val myUid = secretMgr.getMyUid()

        inviteListeningJob = lifecycleScope.launch {
            try {
                ChatRepository.observeIncomingInvite(db, myUid)
                    .collect { invite ->
                        if (invite != null) {
                            handleIncomingInvite(invite)
                        }
                    }
            } catch (e: Exception) {
                setWaitingStatus("Listener error: ${e.message}. Tap to retry.")
            }
        }
    }

    private suspend fun handleIncomingInvite(invite: InviteData) {
        setWaitingStatus("Invitation received! Connecting…")

        // Save partner UID locally (derives channel ID automatically)
        secretMgr.setPartnerUid(invite.fromUid)

        // Accept: create/verify channel + delete invite doc
        val ok = ChatRepository.acceptInvite(db, secretMgr.getMyUid(), invite)

        if (ok) {
            secretMgr.setPaired(true)
            setWaitingStatus("Connected! ✓ Opening chat…")
            navigateToChat()
        } else {
            setWaitingStatus("Accept failed — check Firestore rules & internet.")
            secretMgr.clearPairing()
        }
    }

    // ── Person A: send invite ────────────────────────────────────────────────

    private fun onConnectClicked() {
        val partnerKey = b.etPartnerKey.text?.toString()?.trim()?.uppercase() ?: ""
        if (partnerKey.isEmpty()) {
            b.tilPartnerKey.error = "Enter your partner's key"
            return
        }
        b.tilPartnerKey.error = null

        val myUid = secretMgr.getMyUid()
        if (partnerKey.equals(myUid, ignoreCase = true)) {
            b.tilPartnerKey.error = "That's your own key!"
            return
        }

        setLoading(true)
        hideError()

        lifecycleScope.launch {
            try {
                // 1. Derive shared channel ID
                val channelId = SecretKeyManager.deriveChannelId(myUid, partnerKey)

                // 2. Save partner locally
                secretMgr.setPartnerUid(partnerKey)

                // 3. Create/verify the channel in Firestore
                val repo = ChatRepository(channelId, myUid)
                val channelOk = repo.createOrVerifyChannel(partnerKey)
                if (!channelOk) {
                    showError("Failed to create channel.\nCheck Firestore rules and internet.")
                    setLoading(false)
                    secretMgr.clearPairing()
                    return@launch
                }

                // 4. Write invite to partner's slot → they auto-join
                ChatRepository.sendInvite(db, myUid, partnerKey, channelId)

                // 5. Mark paired and navigate
                secretMgr.setPaired(true)
                navigateToChat()

            } catch (e: Exception) {
                showError("Error: ${e.message}")
                setLoading(false)
                secretMgr.clearPairing()
            }
        }
    }

    // ── Navigation ────────────────────────────────────────────────────────────

    private fun navigateToChat() {
        if (!isAdded || view == null) return
        findNavController().navigate(
            R.id.action_chatSetup_to_chat,
            null,
            NavOptions.Builder().setLaunchSingleTop(true).build()
        )
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    private fun setWaitingStatus(msg: String) {
        _b?.tvWaitingStatus?.text = msg
    }

    private fun setLoading(show: Boolean) {
        _b?.progressBar?.visibility = if (show) View.VISIBLE else View.GONE
        _b?.btnConnect?.isEnabled   = !show
    }

    private fun showError(msg: String) {
        _b?.tvError?.visibility = View.VISIBLE
        _b?.tvError?.text       = msg
    }

    private fun hideError() {
        _b?.tvError?.visibility = View.GONE
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(requireContext(), msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        inviteListeningJob?.cancel()
        super.onDestroyView()
        _b = null
    }
}

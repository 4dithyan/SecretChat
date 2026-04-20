package com.ghostclock.app.alarm

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.ghostclock.app.R
import com.ghostclock.app.databinding.FragmentAlarmRingBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * In-app ringing screen used when the app is open during an alarm.
 * Delegates actual sound/vibration control to AlarmRingService.
 */
class AlarmRingFragment : Fragment() {

    private var _b: FragmentAlarmRingBinding? = null
    private val b get() = _b!!

    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _b = FragmentAlarmRingBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        updateClock()
        handler.post(clockTick)

        // Pulsing bell animation (repeats)
        val pulse = AnimationUtils.loadAnimation(requireContext(), R.anim.pulse)
        b.ivBell.startAnimation(pulse)

        // ── Dismiss ────────────────────────────────────────────────────────────
        b.btnDismiss.setOnClickListener {
            sendServiceAction(AlarmRingService.ACTION_DISMISS)
            findNavController().popBackStack()
        }

        // ── Snooze ─────────────────────────────────────────────────────────────
        b.btnSnooze.setOnClickListener {
            sendServiceAction(AlarmRingService.ACTION_SNOOZE)
            findNavController().popBackStack()
        }
    }

    /**
     * Sends an action to AlarmRingService if it is running.
     * Safe to call even if the service is not active (startService is ignored for unknown actions).
     */
    private fun sendServiceAction(action: String) {
        val intent = Intent(requireContext(), AlarmRingService::class.java).apply {
            this.action = action
            // forwarding any alarm extras passed by the caller (label, hour, minute, id)
            arguments?.getString(AlarmScheduler.EXTRA_ALARM_ID)
                ?.let { putExtra(AlarmScheduler.EXTRA_ALARM_ID, it) }
            arguments?.getString(AlarmScheduler.EXTRA_ALARM_LABEL)
                ?.let { putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, it) }
            arguments?.getInt(AlarmScheduler.EXTRA_ALARM_HOUR, -1)
                ?.takeIf { it >= 0 }?.let { putExtra(AlarmScheduler.EXTRA_ALARM_HOUR, it) }
            arguments?.getInt(AlarmScheduler.EXTRA_ALARM_MINUTE, -1)
                ?.takeIf { it >= 0 }?.let { putExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, it) }
        }
        requireContext().startService(intent)
    }

    private fun updateClock() {
        val now    = Calendar.getInstance()
        val fmt12  = SimpleDateFormat("h:mm",        Locale.getDefault())
        val fmtAP  = SimpleDateFormat("a",            Locale.getDefault())
        val fmtDay = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
        b.tvRingTime.text = fmt12.format(now.time)
        b.tvRingAmPm.text = fmtAP.format(now.time)
        b.tvRingDate.text = fmtDay.format(now.time)
    }

    override fun onDestroyView() {
        handler.removeCallbacks(clockTick)
        b.ivBell.clearAnimation()
        super.onDestroyView()
        _b = null
    }
}

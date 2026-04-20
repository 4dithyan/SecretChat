package com.ghostclock.app.alarm

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.ghostclock.app.R
import com.ghostclock.app.databinding.FragmentAddEditAlarmBinding
import com.ghostclock.app.utils.SecretKeyManager
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat

/**
 * Public "Add / Edit Alarm" screen.
 *
 * Secretly: when the user confirms time == 08:04, this fragment silently
 * routes to the chat layer instead of saving an alarm. The transition
 * animation is identical to a normal alarm-save, so it looks natural.
 */
class AddEditAlarmFragment : Fragment() {

    private var _b: FragmentAddEditAlarmBinding? = null
    private val b get() = _b!!

    private val vm: AlarmViewModel by activityViewModels()

    private var selectedHour   = 7
    private var selectedMinute = 0
    private val selectedDays   = mutableSetOf<Int>()

    private val alarmToEdit: AlarmItem? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            arguments?.getParcelable("alarm", AlarmItem::class.java)
        else
            @Suppress("DEPRECATION") arguments?.getParcelable("alarm")
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _b = FragmentAddEditAlarmBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        populateInitialValues()
        refreshTimeDisplay()
        setupDayChips()
        setupButtons()
    }

    // ── Initialisation ───────────────────────────────────────────────────────

    private fun populateInitialValues() {
        alarmToEdit?.let { alarm ->
            selectedHour   = alarm.hour
            selectedMinute = alarm.minute
            selectedDays.clear()
            selectedDays.addAll(alarm.days)
            b.etAlarmLabel.setText(alarm.label)
            b.toolbar.title = "Edit Alarm"
            b.btnDelete.visibility = View.VISIBLE
        } ?: run {
            selectedHour   = 7
            selectedMinute = 0
            b.toolbar.title = "Add Alarm"
            b.btnDelete.visibility = View.GONE
        }
    }

    // ── Time picker ──────────────────────────────────────────────────────────

    private fun refreshTimeDisplay() {
        val h     = selectedHour
        val m     = selectedMinute
        val dispH = if (h == 0 || h == 12) 12 else h % 12
        val dispM = m.toString().padStart(2, '0')
        val amPm  = if (h < 12) "AM" else "PM"
        b.tvTimeDisplay.text = "$dispH:$dispM"
        b.tvAmPm.text        = amPm
    }

    private fun showTimePicker() {
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_12H)
            .setHour(selectedHour)
            .setMinute(selectedMinute)
            .setTitleText("Set alarm time")
            .setTheme(R.style.ThemeOverlay_Clock_TimePicker)
            .build()

        picker.addOnPositiveButtonClickListener {
            selectedHour   = picker.hour
            selectedMinute = picker.minute
            refreshTimeDisplay()
        }
        picker.show(childFragmentManager, "ALARM_TIME_PICKER")
    }

    // ── Day chips ────────────────────────────────────────────────────────────

    private fun setupDayChips() {
        listOf(
            b.chipSun to 1, b.chipMon to 2, b.chipTue to 3, b.chipWed to 4,
            b.chipThu to 5, b.chipFri to 6, b.chipSat to 7
        ).forEach { (chip, day) ->
            chip.isChecked = day in selectedDays
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) selectedDays.add(day) else selectedDays.remove(day)
            }
        }
    }

    // ── Buttons ──────────────────────────────────────────────────────────────

    private fun setupButtons() {
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        b.tvTimeDisplay.setOnClickListener     { showTimePicker() }
        b.tvAmPm.setOnClickListener            { showTimePicker() }

        b.btnSave.setOnClickListener   { onSaveClicked() }
        b.btnDelete.setOnClickListener {
            alarmToEdit?.let { vm.deleteAlarm(it.id) }
            findNavController().popBackStack()
        }
    }

    // ── Secret detection ─────────────────────────────────────────────────────

    private fun onSaveClicked() {
        val secretMgr = SecretKeyManager.getInstance(requireContext())

        // 🔑 HIDDEN TRIGGER — completely invisible from alarm UX perspective
        if (secretMgr.isSecretTime(selectedHour, selectedMinute)) {
            openChatLayer(secretMgr)
            return
        }

        // Check limits before adding a new alarm
        if (alarmToEdit == null) {
            val currentCount = vm.alarms.value?.size ?: 0
            if (currentCount >= 10) {
                android.widget.Toast.makeText(requireContext(), "You can only have up to 10 alarms.", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
        }

        // Normal path: save the alarm
        val label = b.etAlarmLabel.text.toString().trim()
        val alarm = alarmToEdit?.copy(
            hour   = selectedHour,
            minute = selectedMinute,
            label  = label,
            days   = selectedDays.toSet()
        ) ?: AlarmItem(
            hour   = selectedHour,
            minute = selectedMinute,
            label  = label,
            days   = selectedDays.toSet()
        )

        if (alarmToEdit != null) vm.updateAlarm(alarm) else vm.addAlarm(alarm)
        findNavController().popBackStack()
    }

    private fun openChatLayer(secretMgr: SecretKeyManager) {
        val opts = NavOptions.Builder()
            .setLaunchSingleTop(true)
            .build()

        if (secretMgr.isPaired()) {
            // Already connected → go straight to chat
            findNavController().navigate(R.id.action_addEdit_to_chat, null, opts)
        } else {
            // First time → pair screen
            findNavController().navigate(R.id.action_addEdit_to_chatSetup, null, opts)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}

package com.ghostclock.app.alarm

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.ghostclock.app.R
import com.ghostclock.app.databinding.FragmentAlarmListBinding
import com.ghostclock.app.utils.hide
import com.ghostclock.app.utils.show
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AlarmListFragment : Fragment() {

    private var _b: FragmentAlarmListBinding? = null
    private val b get() = _b!!

    private val vm: AlarmViewModel by activityViewModels()
    private lateinit var adapter: AlarmAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _b = FragmentAlarmListBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupList()
        setupFab()
        observeAlarms()
    }

    private fun setupList() {
        adapter = AlarmAdapter(
            onToggle    = { alarm, enabled -> vm.toggleAlarm(alarm.id, enabled) },
            onItemClick = { alarm ->
                findNavController().navigate(
                    R.id.action_alarmList_to_addEdit,
                    Bundle().apply { putParcelable("alarm", alarm) }
                )
            },
            onDelete    = { alarm ->
                MaterialAlertDialogBuilder(requireContext(),
                    com.google.android.material.R.style.ThemeOverlay_Material3_MaterialAlertDialog_Centered)
                    .setTitle("Delete alarm")
                    .setMessage("\"${alarm.label.ifEmpty { "Alarm" }}\" will be deleted.")
                    .setPositiveButton("Delete") { _, _ -> vm.deleteAlarm(alarm.id) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )
        b.rvAlarms.adapter = adapter
    }

    private fun setupFab() {
        b.fabAddAlarm.setOnClickListener {
            findNavController().navigate(R.id.action_alarmList_to_addEdit)
        }
    }

    private fun observeAlarms() {
        vm.alarms.observe(viewLifecycleOwner) { alarms ->
            adapter.submitList(alarms.toList())
            if (alarms.isEmpty()) {
                b.layoutEmpty.show()
                b.rvAlarms.hide()
            } else {
                b.layoutEmpty.hide()
                b.rvAlarms.show()
            }
            
            if (alarms.size >= 10) {
                b.fabAddAlarm.hide()
            } else {
                b.fabAddAlarm.show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}

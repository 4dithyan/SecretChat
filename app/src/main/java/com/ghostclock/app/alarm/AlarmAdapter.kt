package com.ghostclock.app.alarm

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ghostclock.app.databinding.ItemAlarmBinding

class AlarmAdapter(
    private val onToggle:    (AlarmItem, Boolean) -> Unit,
    private val onItemClick: (AlarmItem)           -> Unit,
    private val onDelete:    (AlarmItem)           -> Unit
) : ListAdapter<AlarmItem, AlarmAdapter.AlarmViewHolder>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<AlarmItem>() {
            override fun areItemsTheSame(o: AlarmItem, n: AlarmItem) = o.id == n.id
            override fun areContentsTheSame(o: AlarmItem, n: AlarmItem) = o == n
        }
    }

    inner class AlarmViewHolder(private val b: ItemAlarmBinding) :
        RecyclerView.ViewHolder(b.root) {

        fun bind(alarm: AlarmItem) {
            b.tvAlarmTime.text  = alarm.timeString()
            b.tvAlarmLabel.text = alarm.label.ifEmpty { "Alarm" }
            b.tvAlarmDays.text  = alarm.daysString()

            // Dim disabled alarms exactly like Google Clock
            val alpha = if (alarm.isEnabled) 1.0f else 0.4f
            b.tvAlarmTime.alpha  = alpha
            b.tvAlarmLabel.alpha = alpha
            b.tvAlarmDays.alpha  = alpha

            b.switchAlarm.setOnCheckedChangeListener(null)
            b.switchAlarm.isChecked = alarm.isEnabled
            b.switchAlarm.setOnCheckedChangeListener { _, checked ->
                onToggle(alarm, checked)
            }

            b.root.setOnClickListener      { onItemClick(alarm) }
            b.root.setOnLongClickListener  { onDelete(alarm); true }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlarmViewHolder {
        val b = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlarmViewHolder(b)
    }

    override fun onBindViewHolder(holder: AlarmViewHolder, position: Int) =
        holder.bind(getItem(position))
}

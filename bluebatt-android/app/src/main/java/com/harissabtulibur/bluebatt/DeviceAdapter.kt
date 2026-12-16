package com.harissabtulibur.bluebatt

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.harissabtulibur.bluebatt.databinding.ItemDeviceBinding

class DeviceAdapter : ListAdapter<BluetoothDeviceUiModel, DeviceAdapter.DeviceViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val binding = ItemDeviceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return DeviceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class DeviceViewHolder(private val binding: ItemDeviceBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BluetoothDeviceUiModel) {
            val ctx = binding.root.context
            binding.tvDeviceName.text = item.name

            val iconRes = when (item.category) {
                DeviceCategory.HEADSET -> R.drawable.ic_device_headset
                DeviceCategory.KEYBOARD -> R.drawable.ic_device_keyboard
                DeviceCategory.MOUSE -> R.drawable.ic_device_mouse
                DeviceCategory.GAMEPAD -> R.drawable.ic_device_gamepad
                DeviceCategory.OTHER -> R.drawable.ic_device_bluetooth
            }
            binding.ivDeviceIcon.setImageResource(iconRes)

            if (item.batteryLevel in 0..100) {
                binding.tvBatteryPercent.text = "${item.batteryLevel}%"
                binding.tvBatteryPercent.setTextColor(
                    if (item.batteryLevel < 20) {
                        Color.parseColor("#B71C1C")
                    } else {
                        ContextCompat.getColor(ctx, R.color.bluebatt_text_primary)
                    }
                )
                binding.progressBattery.visibility = android.view.View.VISIBLE
                binding.progressBattery.progress = item.batteryLevel

                if (item.batteryLevel < 20) {
                    binding.cardDevice.setCardBackgroundColor(Color.parseColor("#FFE4E8"))
                } else {
                    binding.cardDevice.setCardBackgroundColor(
                        ContextCompat.getColor(ctx, R.color.bluebatt_card_bg)
                    )
                }
            } else {
                binding.tvBatteryPercent.text = "Tidak support info baterai"
                binding.tvBatteryPercent.setTextColor(
                    ContextCompat.getColor(ctx, R.color.bluebatt_text_muted)
                )
                binding.progressBattery.visibility = android.view.View.GONE
                binding.cardDevice.setCardBackgroundColor(
                    ContextCompat.getColor(ctx, R.color.bluebatt_card_bg)
                )
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<BluetoothDeviceUiModel>() {
        override fun areItemsTheSame(oldItem: BluetoothDeviceUiModel, newItem: BluetoothDeviceUiModel): Boolean {
            return oldItem.address == newItem.address
        }

        override fun areContentsTheSame(oldItem: BluetoothDeviceUiModel, newItem: BluetoothDeviceUiModel): Boolean {
            return oldItem == newItem
        }
    }
}

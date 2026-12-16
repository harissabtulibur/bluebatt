package com.harissabtulibur.bluebatt

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.harissabtulibur.bluebatt.databinding.BottomSheetFloatingSettingsBinding

class FloatingSettingsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetFloatingSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var floatingSettings: FloatingSettings
    private var isUpdatingUi = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetFloatingSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        floatingSettings = FloatingSettings(requireContext())

        floatingSettings.settingsLiveData.observe(viewLifecycleOwner) { settings ->
            bindSettingsToUi(settings)
        }

        setupListeners()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        floatingSettings.release()
        _binding = null
    }

    private fun bindSettingsToUi(settings: FloatingSettingsData) {
        isUpdatingUi = true

        // 1. Opacity 20% - 100%
        binding.seekOpacity.progress = (settings.opacity - 20).coerceIn(0, 80)
        binding.tvOpacityValue.text = "${settings.opacity}%"

        // 2. Size S / M / L
        when (settings.size) {
            FloatingSize.SMALL -> binding.rgFloatingSize.check(R.id.rbSizeSmall)
            FloatingSize.MEDIUM -> binding.rgFloatingSize.check(R.id.rbSizeMedium)
            FloatingSize.LARGE -> binding.rgFloatingSize.check(R.id.rbSizeLarge)
        }

        // 3 & 4. Draggable + Lock Position status
        binding.switchDraggable.isChecked = settings.draggable
        binding.tvLockPositionNote.visibility = if (settings.draggable) View.GONE else View.VISIBLE

        // 5. Auto-Hide + Delay 3-10s
        binding.switchAutoHide.isChecked = settings.autoHide
        binding.layoutAutoHideDelay.visibility = if (settings.autoHide) View.VISIBLE else View.GONE
        binding.seekAutoHideDelay.progress = (settings.autoHideDelaySec - 3).coerceIn(0, 7)
        binding.tvAutoHideDelayValue.text = "${settings.autoHideDelaySec} detik"

        // 6. Initial Position
        when (settings.initialPosition) {
            InitialPosition.TOP_LEFT -> binding.rgInitialPosition.check(R.id.rbPosTopLeft)
            InitialPosition.TOP_RIGHT -> binding.rgInitialPosition.check(R.id.rbPosTopRight)
            InitialPosition.BOTTOM_LEFT -> binding.rgInitialPosition.check(R.id.rbPosBottomLeft)
            InitialPosition.BOTTOM_RIGHT -> binding.rgInitialPosition.check(R.id.rbPosBottomRight)
        }

        // 7. Show on Lock Screen
        binding.switchLockScreen.isChecked = settings.showOnLockScreen

        // 8. Background Color
        when (settings.backgroundColor) {
            FloatingBgColor.BLACK -> binding.rgBgColor.check(R.id.rbColorBlack)
            FloatingBgColor.WHITE -> binding.rgBgColor.check(R.id.rbColorWhite)
            FloatingBgColor.BLUE -> binding.rgBgColor.check(R.id.rbColorBlue)
            FloatingBgColor.TRANSPARENT -> binding.rgBgColor.check(R.id.rbColorTransparent)
        }

        isUpdatingUi = false
    }

    private fun setupListeners() {
        binding.seekOpacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !isUpdatingUi) {
                    val opacity = (progress + 20).coerceIn(20, 100)
                    binding.tvOpacityValue.text = "$opacity%"
                    floatingSettings.setOpacity(opacity)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.rgFloatingSize.setOnCheckedChangeListener { _, checkedId ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            val size = when (checkedId) {
                R.id.rbSizeSmall -> FloatingSize.SMALL
                R.id.rbSizeLarge -> FloatingSize.LARGE
                else -> FloatingSize.MEDIUM
            }
            floatingSettings.setSize(size)
        }

        binding.switchDraggable.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingUi) {
                floatingSettings.setDraggable(isChecked)
            }
        }

        binding.switchAutoHide.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingUi) {
                floatingSettings.setAutoHide(isChecked)
            }
        }

        binding.seekAutoHideDelay.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !isUpdatingUi) {
                    val delaySec = (progress + 3).coerceIn(3, 10)
                    binding.tvAutoHideDelayValue.text = "$delaySec detik"
                    floatingSettings.setAutoHideDelaySec(delaySec)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.rgInitialPosition.setOnCheckedChangeListener { _, checkedId ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            val pos = when (checkedId) {
                R.id.rbPosTopLeft -> InitialPosition.TOP_LEFT
                R.id.rbPosBottomLeft -> InitialPosition.BOTTOM_LEFT
                R.id.rbPosBottomRight -> InitialPosition.BOTTOM_RIGHT
                else -> InitialPosition.TOP_RIGHT
            }
            floatingSettings.setInitialPosition(pos)
        }

        binding.switchLockScreen.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingUi) {
                floatingSettings.setShowOnLockScreen(isChecked)
            }
        }

        binding.rgBgColor.setOnCheckedChangeListener { _, checkedId ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            val color = when (checkedId) {
                R.id.rbColorWhite -> FloatingBgColor.WHITE
                R.id.rbColorBlue -> FloatingBgColor.BLUE
                R.id.rbColorTransparent -> FloatingBgColor.TRANSPARENT
                else -> FloatingBgColor.BLACK
            }
            floatingSettings.setBackgroundColor(color)
        }

        binding.btnResetFloatingDefaults.setOnClickListener {
            floatingSettings.resetToDefaults()
        }
    }

    companion object {
        const val TAG = "FloatingSettingsBottomSheet"
    }
}

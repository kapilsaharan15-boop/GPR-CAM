package com.pepsi.gpscamera.ui.camera

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pepsi.gpscamera.R
import com.pepsi.gpscamera.camera.FlashMode
import com.pepsi.gpscamera.databinding.ActivityMainBinding
import com.pepsi.gpscamera.location.AccuracyLevel
import com.pepsi.gpscamera.location.LocationData
import com.pepsi.gpscamera.storage.AppSettings
import com.pepsi.gpscamera.ui.settings.SettingsActivity
import com.pepsi.gpscamera.utils.PermissionUtils
import com.pepsi.gpscamera.utils.formatCoordinate
import com.pepsi.gpscamera.utils.formatDate
import com.pepsi.gpscamera.utils.formatTime
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.Date
import java.util.TimeZone

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: CameraViewModel by androidx.activity.viewModels()

    private lateinit var scaleGestureDetector: ScaleGestureDetector

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            onPermissionsGranted()
        } else {
            showPermissionDeniedDialog()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupClickListeners()
        setupPinchToZoom()
        observeState()
        observeEvents()

        if (PermissionUtils.hasAllPermissions(this)) {
            onPermissionsGranted()
        } else {
            requestPermissions()
        }
    }

    // ---------------------------------------------------------------- Permissions

    private fun requestPermissions() {
        permissionLauncher.launch(PermissionUtils.requiredPermissions())
    }

    private fun onPermissionsGranted() {
        viewModel.startLocationUpdates()
        lifecycleScope.launch {
            viewModel.bindCamera(this@MainActivity, binding.previewView)
        }
    }

    private fun showPermissionDeniedDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.permission_rationale_title)
            .setMessage(R.string.permission_denied_message)
            .setPositiveButton(R.string.action_open_settings) { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setCancelable(false)
            .show()
    }

    // ---------------------------------------------------------------- Controls

    private fun setupClickListeners() {
        binding.btnShutter.setOnClickListener { viewModel.onShutterPressed() }
        binding.btnSwitchCamera.setOnClickListener {
            viewModel.switchCamera(this, binding.previewView)
        }
        binding.btnFlash.setOnClickListener {
            viewModel.cycleFlash()
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.ivThumbnail.setOnClickListener {
            openLastPhotoLocationInMaps()
        }

        binding.previewView.setOnTouchListener { view, event ->
            scaleGestureDetector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP) {
                viewModel.focusAt(event.x, event.y, view.width, view.height)
                view.performClick()
            }
            true
        }
    }

    private fun setupPinchToZoom() {
        scaleGestureDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val newRatio = (viewModel.currentZoom() * detector.scaleFactor)
                        .coerceIn(viewModel.minZoom(), viewModel.maxZoom())
                    viewModel.setZoom(newRatio)
                    return true
                }
            }
        )
    }

    private fun openLastPhotoLocationInMaps() {
        val location = viewModel.uiState.value.location ?: return
        val uri = Uri.parse("geo:${location.latitude},${location.longitude}?q=${location.latitude},${location.longitude}(${getString(R.string.app_name)})")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        intent.setPackage("com.google.android.apps.maps")
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        } else {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    // ---------------------------------------------------------------- State observation

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    renderGpsChip(state.location, state.settings)
                    renderInfoPanel(state)
                    renderFlashIcon(state.flashMode)
                    binding.captureProgress.visibility = if (state.isCapturing) android.view.View.VISIBLE else android.view.View.GONE
                    state.lastSavedThumbnail?.let { binding.ivThumbnail.setImageBitmap(it) }

                    if (!state.locationEnabled) {
                        showGpsDisabledPrompt()
                    }
                }
            }
        }
    }

    private var gpsDialogShown = false
    private fun showGpsDisabledPrompt() {
        if (gpsDialogShown || isFinishing) return
        gpsDialogShown = true
        AlertDialog.Builder(this)
            .setTitle(R.string.error_gps_disabled)
            .setPositiveButton(R.string.action_enable_gps) { _, _ ->
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                gpsDialogShown = false
            }
            .setNegativeButton(R.string.action_cancel) { _, _ -> gpsDialogShown = false }
            .setOnDismissListener { gpsDialogShown = false }
            .show()
    }

    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is CameraEvent.PhotoSaved ->
                            com.google.android.material.snackbar.Snackbar.make(
                                binding.root, getString(R.string.photo_saved), com.google.android.material.snackbar.Snackbar.LENGTH_SHORT
                            ).show()

                        is CameraEvent.ShowMessage ->
                            com.google.android.material.snackbar.Snackbar.make(
                                binding.root, event.message, com.google.android.material.snackbar.Snackbar.LENGTH_LONG
                            ).show()

                        is CameraEvent.WeakGpsWarning -> showWeakGpsDialog(event.currentAccuracy, event.threshold)
                    }
                }
            }
        }
    }

    private fun showWeakGpsDialog(currentAccuracy: Float, threshold: Int) {
        AlertDialog.Builder(this)
            .setTitle(R.string.error_weak_gps)
            .setMessage(getString(R.string.gps_poor_fmt, currentAccuracy.toInt()) + "  (target: ±${threshold}m)")
            .setPositiveButton(R.string.action_capture_anyway) { _, _ -> viewModel.onShutterPressed(force = true) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    // ---------------------------------------------------------------- Rendering helpers

    private fun renderGpsChip(location: LocationData?, settings: AppSettings) {
        if (location == null) {
            binding.tvGpsStatus.text = getString(R.string.gps_waiting)
            binding.gpsIndicatorDot.backgroundTintList =
                android.content.res.ColorStateList.valueOf(getColorCompat(R.color.gps_poor))
            return
        }

        val threshold = settings.gpsAccuracyThresholdMeters.toFloat()
        val level = location.accuracyLevel(threshold)
        val colorRes = when (level) {
            AccuracyLevel.EXCELLENT -> R.color.gps_excellent
            AccuracyLevel.MEDIUM -> R.color.gps_medium
            AccuracyLevel.POOR -> R.color.gps_poor
        }
        binding.gpsIndicatorDot.backgroundTintList = android.content.res.ColorStateList.valueOf(getColorCompat(colorRes))
        binding.tvGpsStatus.text = if (level == AccuracyLevel.POOR) {
            getString(R.string.gps_poor_fmt, location.horizontalAccuracyMeters.toInt())
        } else {
            getString(R.string.gps_locked_fmt, location.horizontalAccuracyMeters.toInt())
        }
    }

    private fun renderInfoPanel(state: CameraUiState) {
        val location = state.location
        if (location != null) {
            val lat = formatCoordinate(location.latitude, true, state.settings.coordinateFormat)
            val lng = formatCoordinate(location.longitude, false, state.settings.coordinateFormat)
            val alt = location.altitudeMeters?.let { "Alt: ${it.toInt()}m" } ?: "Alt: N/A"
            binding.tvCoordinates.text = "$lat, $lng   $alt"
        } else {
            binding.tvCoordinates.text = getString(R.string.gps_waiting)
        }

        binding.tvAddress.text = when {
            state.address != null -> state.address.formatted()
            !state.internetAvailable -> getString(R.string.error_no_internet)
            else -> ""
        }

        val now = Date()
        binding.tvDateTime.text = "${formatDate(now, state.settings.dateFormat)}  " +
            "${formatTime(now, state.settings.timeFormat)}  " +
            TimeZone.getDefault().getDisplayName(false, TimeZone.SHORT)
    }

    private fun renderFlashIcon(mode: FlashMode) {
        val iconRes = when (mode) {
            FlashMode.AUTO -> R.drawable.ic_flash_auto
            FlashMode.ON -> R.drawable.ic_flash_on
            FlashMode.OFF -> R.drawable.ic_flash_off
        }
        binding.btnFlash.setImageResource(iconRes)
    }

    private fun getColorCompat(colorRes: Int) = androidx.core.content.ContextCompat.getColor(this, colorRes)
}

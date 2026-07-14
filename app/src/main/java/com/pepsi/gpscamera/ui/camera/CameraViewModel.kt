package com.pepsi.gpscamera.ui.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pepsi.gpscamera.camera.CameraController
import com.pepsi.gpscamera.camera.CaptureResult
import com.pepsi.gpscamera.camera.FlashMode
import com.pepsi.gpscamera.location.AccuracyLevel
import com.pepsi.gpscamera.location.AddressData
import com.pepsi.gpscamera.location.GeocoderHelper
import com.pepsi.gpscamera.location.LocationData
import com.pepsi.gpscamera.location.LocationRepository
import com.pepsi.gpscamera.storage.AppSettings
import com.pepsi.gpscamera.storage.ImageStorageHelper
import com.pepsi.gpscamera.storage.SaveResult
import com.pepsi.gpscamera.storage.SettingsRepository
import com.pepsi.gpscamera.watermark.WatermarkEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything the Activity needs to render a single frame of UI state. */
data class CameraUiState(
    val location: LocationData? = null,
    val address: AddressData? = null,
    val settings: AppSettings = AppSettings(),
    val flashMode: FlashMode = FlashMode.AUTO,
    val isFrontCamera: Boolean = false,
    val isCapturing: Boolean = false,
    val lastSavedThumbnail: Bitmap? = null,
    val internetAvailable: Boolean = true,
    val locationEnabled: Boolean = true
)

sealed class CameraEvent {
    data class ShowMessage(val message: String) : CameraEvent()
    data class PhotoSaved(val displayName: String) : CameraEvent()
    data class WeakGpsWarning(val currentAccuracy: Float, val threshold: Int) : CameraEvent()
}

@HiltViewModel
class CameraViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val locationRepository: LocationRepository,
    private val geocoderHelper: GeocoderHelper,
    private val settingsRepository: SettingsRepository,
    private val cameraController: CameraController,
    private val watermarkEngine: WatermarkEngine,
    private val imageStorageHelper: ImageStorageHelper
) : ViewModel() {

    private val _location = MutableStateFlow<LocationData?>(null)
    private val _address = MutableStateFlow<AddressData?>(null)
    private val _flashMode = MutableStateFlow(FlashMode.AUTO)
    private val _isFrontCamera = MutableStateFlow(false)
    private val _isCapturing = MutableStateFlow(false)
    private val _lastThumbnail = MutableStateFlow<Bitmap?>(null)

    private val _events = Channel<CameraEvent>(Channel.BUFFERED)
    val events = flow { for (item in _events) emit(item) }

    val uiState: StateFlow<CameraUiState> = combine(
        _location, _address, settingsRepository.settingsFlow, _flashMode,
        _isFrontCamera, _isCapturing, _lastThumbnail
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        CameraUiState(
            location = values[0] as LocationData?,
            address = values[1] as AddressData?,
            settings = values[2] as AppSettings,
            flashMode = values[3] as FlashMode,
            isFrontCamera = values[4] as Boolean,
            isCapturing = values[5] as Boolean,
            lastSavedThumbnail = values[6] as Bitmap?,
            internetAvailable = geocoderHelper.isInternetAvailable(),
            locationEnabled = locationRepository.isLocationEnabled()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraUiState())

    private var lastGeocodedFor: Pair<Double, Double>? = null

    fun startLocationUpdates() {
        viewModelScope.launch {
            locationRepository.observeLocation()
                .catch { /* Permission revoked mid-stream, or provider error — UI falls back to defaults. */ }
                .collect { location ->
                    _location.value = location
                    maybeReverseGeocode(location)
                }
        }
    }

    private fun maybeReverseGeocode(location: LocationData) {
        // Round to ~50m grid cells so we don't hammer Geocoder on every 2s location tick.
        val key = Math.round(location.latitude * 2000).toDouble() to Math.round(location.longitude * 2000).toDouble()
        if (key == lastGeocodedFor) return
        lastGeocodedFor = key
        viewModelScope.launch {
            _address.value = geocoderHelper.reverseGeocode(location.latitude, location.longitude)
        }
    }

    suspend fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        cameraController.bindToLifecycle(lifecycleOwner, previewView, uiState.value.settings.imageResolution)
        _isFrontCamera.value = cameraController.isFrontCamera()
    }

    fun switchCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        cameraController.switchCamera(lifecycleOwner, previewView, uiState.value.settings.imageResolution)
        _isFrontCamera.value = cameraController.isFrontCamera()
    }

    fun cycleFlash() {
        _flashMode.value = cameraController.cycleFlashMode()
    }

    fun focusAt(x: Float, y: Float, width: Int, height: Int) = cameraController.focusAt(x, y, width, height)
    fun setZoom(ratio: Float) = cameraController.setZoomRatio(ratio)
    fun currentZoom() = cameraController.currentZoomRatio()
    fun maxZoom() = cameraController.maxZoomRatio()
    fun minZoom() = cameraController.minZoomRatio()

    /**
     * Attempts to capture. If GPS accuracy hasn't reached the user's configured threshold yet,
     * emits a WeakGpsWarning instead of capturing immediately — the Activity offers
     * "Capture Anyway", which re-invokes this with [force] = true.
     */
    fun onShutterPressed(force: Boolean = false) {
        val state = uiState.value
        val loc = state.location
        val threshold = state.settings.gpsAccuracyThresholdMeters.toFloat()

        if (!force && (loc == null || loc.accuracyLevel(threshold) == AccuracyLevel.POOR)) {
            viewModelScope.launch {
                _events.send(CameraEvent.WeakGpsWarning(loc?.horizontalAccuracyMeters ?: Float.MAX_VALUE, threshold.toInt()))
            }
            return
        }

        capture()
    }

    private fun capture() {
        if (_isCapturing.value) return
        _isCapturing.value = true

        viewModelScope.launch {
            val settings = uiState.value.settings
            when (val result = cameraController.capturePhoto(settings.photoQuality)) {
                is CaptureResult.Success -> {
                    val logoBitmap = loadLogoBitmap(settings.logoUri)
                    val watermarked = watermarkEngine.applyWatermark(
                        source = result.bitmap,
                        location = _location.value,
                        address = _address.value,
                        settings = settings,
                        logo = logoBitmap
                    )
                    when (val saveResult = imageStorageHelper.saveImage(
                        watermarked, settings.photoQuality.jpegQuality, _location.value
                    )) {
                        is SaveResult.Success -> {
                            _lastThumbnail.value = watermarked
                            _events.send(CameraEvent.PhotoSaved(saveResult.displayName))
                        }
                        is SaveResult.Failure -> {
                            _events.send(CameraEvent.ShowMessage(saveResult.reason))
                        }
                    }
                }
                is CaptureResult.Failure -> {
                    _events.send(CameraEvent.ShowMessage(result.message))
                }
            }
            _isCapturing.value = false
        }
    }

    private fun loadLogoBitmap(uriString: String?): Bitmap? {
        if (uriString == null) return null
        return try {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onCleared() {
        super.onCleared()
        cameraController.unbind()
    }
}

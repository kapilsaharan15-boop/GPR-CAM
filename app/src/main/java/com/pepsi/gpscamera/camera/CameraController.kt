package com.pepsi.gpscamera.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.pepsi.gpscamera.storage.ImageResolution
import com.pepsi.gpscamera.storage.PhotoQuality
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class FlashMode { AUTO, ON, OFF }

sealed class CaptureResult {
    data class Success(val bitmap: Bitmap, val rotationDegrees: Int) : CaptureResult()
    data class Failure(val message: String) : CaptureResult()
}

/**
 * Thin, testable wrapper around CameraX. Owns the ProcessCameraProvider lifecycle,
 * exposes simple imperative calls (bindPreview / capture / switchCamera / setFlashMode /
 * setZoomRatio / focusAt) so the ViewModel/Activity don't need to know anything about
 * CameraX's use-case binding internals.
 */
@Singleton
class CameraController @Inject constructor(
    private val context: Context
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var flashMode = FlashMode.AUTO

    suspend fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        resolution: ImageResolution
    ) {
        val provider = getOrCreateProvider()
        cameraProvider = provider

        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }

        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setFlashMode(toCameraXFlashMode(flashMode))
            .also { builder ->
                targetResolutionFor(resolution)?.let { builder.setTargetResolution(it) }
            }
            .build()

        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()

        provider.unbindAll()
        camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
    }

    private fun targetResolutionFor(resolution: ImageResolution): android.util.Size? = when (resolution) {
        ImageResolution.MAX -> null // let CameraX pick the sensor's max supported size
        ImageResolution.HIGH -> android.util.Size(4032, 3024) // ~12MP class
        ImageResolution.MEDIUM -> android.util.Size(3264, 2448) // ~8MP class
        ImageResolution.LOW -> android.util.Size(2048, 1536) // ~4MP class
    }

    private suspend fun getOrCreateProvider(): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                cont.resume(future.get())
            } catch (e: Exception) {
                cont.resumeWithException(e)
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
    }

    fun switchCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView, resolution: ImageResolution) {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        cameraProvider?.let { provider ->
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(toCameraXFlashMode(flashMode))
                .also { builder -> targetResolutionFor(resolution)?.let { builder.setTargetResolution(it) } }
                .build()
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture!!)
        }
    }

    fun isFrontCamera(): Boolean = lensFacing == CameraSelector.LENS_FACING_FRONT

    /** Cycles AUTO -> ON -> OFF -> AUTO and returns the newly active mode. */
    fun cycleFlashMode(): FlashMode {
        flashMode = when (flashMode) {
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.OFF
            FlashMode.OFF -> FlashMode.AUTO
        }
        // Front camera has no physical flash; CameraX will simply no-op if unsupported.
        imageCapture?.flashMode = toCameraXFlashMode(flashMode)
        return flashMode
    }

    private fun toCameraXFlashMode(mode: FlashMode): Int = when (mode) {
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
    }

    /** Tap-to-focus at a normalized point already converted via SurfaceOrientedMeteringPointFactory. */
    fun focusAt(x: Float, y: Float, previewWidth: Int, previewHeight: Int) {
        val cam = camera ?: return
        val factory = SurfaceOrientedMeteringPointFactory(previewWidth.toFloat(), previewHeight.toFloat())
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    /** Pinch-to-zoom: ratio should already be clamped to the camera's [minZoomRatio, maxZoomRatio]. */
    fun setZoomRatio(ratio: Float) {
        camera?.cameraControl?.setZoomRatio(ratio)
    }

    fun currentZoomRatio(): Float = camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f
    fun maxZoomRatio(): Float = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
    fun minZoomRatio(): Float = camera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1f

    suspend fun capturePhoto(quality: PhotoQuality): CaptureResult = suspendCancellableCoroutine { cont ->
        val capture = imageCapture ?: run {
            cont.resume(CaptureResult.Failure("Camera not ready"))
            return@suspendCancellableCoroutine
        }

        capture.takePicture(
            androidx.core.content.ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bitmap = imageProxyToBitmap(image, quality.jpegQuality)
                        val rotation = image.imageInfo.rotationDegrees
                        cont.resume(CaptureResult.Success(bitmap, rotation))
                    } catch (e: Exception) {
                        cont.resume(CaptureResult.Failure(e.message ?: "Failed to decode capture"))
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("CameraController", "Capture failed", exception)
                    cont.resume(CaptureResult.Failure(exception.message ?: "Capture failed"))
                }
            }
        )
    }

    private fun imageProxyToBitmap(image: ImageProxy, jpegQuality: Int): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

        val rotation = image.imageInfo.rotationDegrees
        if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }

        // Re-compress through the user's chosen JPEG quality so file size matches expectations,
        // even though CameraX already gave us maximize-quality capture.
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, stream)
        val recompressed = stream.toByteArray()
        return BitmapFactory.decodeByteArray(recompressed, 0, recompressed.size)
    }

    fun unbind() {
        cameraProvider?.unbindAll()
    }
}

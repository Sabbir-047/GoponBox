package com.cactus.goponbox.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executor

/**
 * Lifecycle-safe silent front-camera capture coordinator for repeated failed PIN attempts.
 *
 * Binds [CameraSelector.DEFAULT_FRONT_CAMERA] and an [ImageCapture] use case briefly in memory,
 * extracts JPEG bytes via [ImageProxyByteExtractor] without writing to MediaStore, DCIM, or
 * `cacheDir`, immediately unbinds all camera use cases in `finally`, and degrades silently if
 * permission is denied or no front camera hardware is present.
 */
class IntruderSnapCapturer(
    context: Context,
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context.applicationContext)
) {

    private val appContext = context.applicationContext

    /**
     * Attempts a brief background front-camera snapshot bound to [lifecycleOwner].
     *
     * Invokes [onCompleted] on [mainExecutor] with extracted JPEG bytes on success or `null` if
     * unavailable/failed, never throwing on missing permission or hardware absence.
     */
    fun captureSilentFrontSnap(
        lifecycleOwner: LifecycleOwner,
        onCompleted: (ByteArray?) -> Unit
    ) {
        val hasPermission = runCatching {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!hasPermission || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            onCompleted(null)
            return
        }

        val providerFuture = runCatching {
            ProcessCameraProvider.getInstance(appContext)
        }.getOrNull()
        if (providerFuture == null) {
            onCompleted(null)
            return
        }

        providerFuture.addListener(
            {
                var provider: ProcessCameraProvider? = null
                var captureDispatched = false
                try {
                    if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        onCompleted(null)
                        return@addListener
                    }
                    provider = providerFuture.get()
                    val frontSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                    if (!provider.hasCamera(frontSelector)) {
                        onCompleted(null)
                        return@addListener
                    }

                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                        .build()

                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, frontSelector, imageCapture)
                    captureDispatched = true

                    PrivateCameraCapture.captureInMemory(
                        imageCapture = imageCapture,
                        executor = mainExecutor,
                        onImageCaptured = { bytes ->
                            try {
                                runCatching { provider.unbindAll() }
                                onCompleted(bytes)
                            } catch (_: Throwable) {
                                bytes.fill(0)
                                onCompleted(null)
                            }
                        },
                        onError = {
                            try {
                                runCatching { provider.unbindAll() }
                            } finally {
                                onCompleted(null)
                            }
                        }
                    )
                } catch (_: Throwable) {
                    onCompleted(null)
                } finally {
                    if (!captureDispatched) {
                        runCatching { provider?.unbindAll() }
                    }
                }
            },
            mainExecutor
        )
    }
}

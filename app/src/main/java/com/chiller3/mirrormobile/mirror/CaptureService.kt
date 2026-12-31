/*
 * SPDX-FileCopyrightText: 2024 Andrew Gunnerson
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.PowerManager.WakeLock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.annotation.MainThread
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.chiller3.mirrormobile.Notifications
import com.chiller3.mirrormobile.Preferences
import com.chiller3.mirrormobile.R

class CaptureService : Service() {
    companion object {
        private val TAG = CaptureService::class.java.simpleName

        private val ACTION_START = "${CaptureService::class.java.canonicalName}.start"
        private val ACTION_CANCEL = "${CaptureService::class.java.canonicalName}.cancel"

        private const val EXTRA_RESULT = "result"
        private const val EXTRA_DATA = "data"

        fun createStartIntent(context: Context, requestResult: Int, requestData: Intent) =
            Intent(context, CaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT, requestResult)
                putExtra(EXTRA_DATA, requestData)
            }

        fun createCancelIntent(context: Context) =
            Intent(context, CaptureService::class.java).apply {
                action = ACTION_CANCEL
            }
    }

    private val binder = CaptureBinder()
    private lateinit var notifications: Notifications
    private var pendingCancel: Boolean = false
    private var wakeLock: WakeLock? = null
    private var projection: MediaProjection? = null
    private var projectionListener: Listener? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var capturedContentWidth = 0
    private var capturedContentHeight = 0
    private var capturedContentVisible = true
    private var outputWidth = 0
    private var outputHeight = 0
    private var outputDpi = 0
    private var scaledRenderer: MirrorGlRenderer? = null
    private var visibleArea: Rect? = null
    private var mirrorSurfaceWidth = 0
    private var mirrorSurfaceHeight = 0

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val renderer = scaledRenderer ?: return@OnSharedPreferenceChangeListener
        val prefs = Preferences(this)
        when (key) {
            Preferences.PREF_MIRROR_SCALE_MODE -> {
                val mode = prefs.mirrorScaleMode
                Log.d(TAG, "Scale mode preference changed: $mode")
                renderer.updateScaleMode(mode)
            }
            Preferences.PREF_MIRROR_PERFORMANCE_MODE ->
                renderer.updateFrameRate(prefs.mirrorPerformanceMode.frameRate)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()

        notifications = Notifications(this)
        Preferences(this).registerListener(prefsListener)
    }

    override fun onDestroy() {
        projectionListener = null
        visibleArea = null
        runCatching { Preferences(this).unregisterListener(prefsListener) }
        virtualDisplay?.surface = null
        releaseScaledRenderer()
        virtualDisplay?.release()
        virtualDisplay = null
        projection?.stop()
        projection = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun releaseScaledRenderer() {
        val renderer = scaledRenderer
        scaledRenderer = null
        renderer?.release()
    }

    /**
     * Visible target used to size the scaled capture. Falls back to the Android Auto surface
     * size when the host has not reported a visible area yet.
     */
    private fun captureTargetSize(): Pair<Int, Int> {
        val area = visibleArea
        if (area != null && area.width() > 0 && area.height() > 0) {
            return area.width() to area.height()
        }
        if (mirrorSurfaceWidth > 0 && mirrorSurfaceHeight > 0) {
            return mirrorSurfaceWidth to mirrorSurfaceHeight
        }
        return 800 to 480
    }

    private fun currentCaptureMetrics(): Triple<Int, Int, Int> {
        val display = getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
        val size = Point()
        val metrics = DisplayMetrics()
        if (display != null) {
            @Suppress("DEPRECATION")
            display.getRealSize(size)
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
        }
        if (size.x <= 0 || size.y <= 0) {
            size.set(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        }
        val dpi = metrics.densityDpi.takeIf { it > 0 } ?: resources.displayMetrics.densityDpi
        val target = captureTargetSize()
        val (width, height) = CaptureSizing.calculate(
            size.x,
            size.y,
            target.first,
            target.second,
        )
        return Triple(width, height, dpi.coerceAtLeast(120))
    }

    @SuppressLint("WakelockTimeout")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Received intent: $intent")

        when (intent?.action) {
            ACTION_START -> {
                if (projection != null) {
                    Log.w(TAG, "Media projection is already running")
                } else {
                    val manager = getSystemService(MediaProjectionManager::class.java)
                    val requestResult = intent.getIntExtra(EXTRA_RESULT, -1)
                    val requestData = IntentCompat.getParcelableExtra(
                        intent, EXTRA_DATA, Intent::class.java)

                    moveToForeground()

                    val prefs = Preferences(this)

                    if (prefs.wakeLock) {
                        val pm = getSystemService(PowerManager::class.java)
                        @Suppress("DEPRECATION")
                        wakeLock = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, TAG)
                        wakeLock!!.acquire()
                    }

                    Log.i(TAG, "Starting media projection: $requestResult: $requestData")
                    projection = manager.getMediaProjection(requestResult, requestData!!)
                    projection!!.registerCallback(ProjectionCallback(), null)

                    notifyReadyOrCancelled()
                }
            }
            ACTION_CANCEL -> {
                Log.i(TAG, "Media projection was cancelled")
                pendingCancel = true

                notifyReadyOrCancelled()
            }
        }

        tryStop()

        return START_NOT_STICKY
    }

    private fun tryStop() {
        if (projection == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    @MainThread
    private fun moveToForeground() {
        val notification = notifications.createPersistentNotification()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }

        ServiceCompat.startForeground(this, Notifications.ID_PERSISTENT, notification, type)
    }

    private fun notifyReadyOrCancelled() {
        projectionListener?.let {
            if (pendingCancel) {
                pendingCancel = false
                it.onCaptureCancelled()
            } else if (projection != null) {
                it.onCaptureReady()
                if (capturedContentWidth > 0 && capturedContentHeight > 0) {
                    it.onCapturedContentResized(capturedContentWidth, capturedContentHeight)
                }
                it.onCapturedContentVisibilityChanged(capturedContentVisible)
            }
        }
    }

    inner class ProjectionCallback : MediaProjection.Callback() {
        override fun onCapturedContentResize(width: Int, height: Int) {
            capturedContentWidth = width
            capturedContentHeight = height

            val renderer = scaledRenderer
            if (renderer != null && width > 0 && height > 0) {
                val target = captureTargetSize()
                val (captureW, captureH) =
                    CaptureSizing.calculate(width, height, target.first, target.second)
                if (captureW != outputWidth || captureH != outputHeight) {
                    Log.d(TAG, "Captured content resized: ${width}x$height -> ${captureW}x$captureH")
                    runCatching {
                        virtualDisplay?.resize(captureW, captureH, outputDpi)
                        outputWidth = captureW
                        outputHeight = captureH
                    }.onFailure {
                        Log.w(TAG, "Failed to resize scaled VirtualDisplay", it)
                    }
                    renderer.updateSourceSize(captureW, captureH)
                }
            }

            projectionListener?.onCapturedContentResized(width, height)
        }

        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            capturedContentVisible = isVisible
            projectionListener?.onCapturedContentVisibilityChanged(isVisible)
        }

        override fun onStop() {
            projectionListener?.onCaptureStopped()

            val stoppedProjection = projection
            projection = null
            runCatching { stoppedProjection?.unregisterCallback(this) }

            virtualDisplay?.surface = null
            releaseScaledRenderer()
            virtualDisplay?.release()
            virtualDisplay = null
            capturedContentWidth = 0
            capturedContentHeight = 0
            capturedContentVisible = true
            outputWidth = 0
            outputHeight = 0
            outputDpi = 0

            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null

            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    interface Listener {
        /** Called when the capture is ready to have a surface attached. */
        fun onCaptureReady()

        /** Called when the capture is fully stopped after [CaptureBinder.stopCapture]. */
        fun onCaptureStopped()

        /** Called when the capture permission request was cancelled by the user. */
        fun onCaptureCancelled()

        /** Called when the captured phone content changes size or orientation. */
        fun onCapturedContentResized(width: Int, height: Int) = Unit

        /** Called when the selected application becomes visible or hidden. */
        fun onCapturedContentVisibilityChanged(isVisible: Boolean) = Unit
    }

    inner class CaptureBinder : Binder() {
        /**
         * Register for capture events.
         *
         * Only one listener can be registered at a time.
         *
         * The listener will receive [Listener.onCaptureReady] or [Listener.onCaptureCancelled]
         * now if the service was already started. Otherwise, it will receive those calls when the
         * service starts.
         *
         * The listener will also receive [Listener.onCaptureStopped] after calling [stopCapture] if
         * a capture was running as long as it does not unregister itself as a listener too soon.
         */
        @MainThread
        fun registerCaptureListener(listener: Listener) {
            if (projectionListener != null && projectionListener !== listener
                && virtualDisplay?.surface != null) {
                throw IllegalArgumentException(
                    "Registering duplicate listener: $projectionListener -> $listener")
            }

            if (projectionListener != null && projectionListener !== listener) {
                Log.w(TAG, "Replacing stale detached listener: $projectionListener -> $listener")
            }
            projectionListener = listener

            // The listener may not have been registered when the service was started.
            notifyReadyOrCancelled()
        }

        /**
         * Unregister capture events listener.
         *
         * [listener] must be the exact listener that was previously registered, if there was one.
         * Calling this without first calling [stopCapture] will cause an [IllegalArgumentException]
         * to be thrown because the [Surface] used by the capture would still be in use.
         */
        @MainThread
        fun unregisterCaptureListener(listener: Listener) {
            if (projectionListener != null) {
                if (projectionListener !== listener) {
                    throw IllegalArgumentException(
                        "Unregistering mismatched listener: $projectionListener != $listener")
                }

                if (virtualDisplay?.surface != null) {
                    throw IllegalArgumentException("Capture still has surface attached")
                }

                projectionListener = null
            } else {
                Log.w(TAG, "Listener not registered: $listener")
            }
        }

        /**
         * Return whether a capture session is present. If it is not, the caller will need to start
         * [CaptureRequestActivity] to request permissions before starting a capture.
         */
        @MainThread
        fun haveCaptureSession() = projection != null

        /**
         * Reports the visible part of the Android Auto surface, in surface pixels (origin
         * top-left). The GL compositor scales the mirrored content inside this rectangle instead
         * of the full surface, which is partly covered by the host's status and action bars.
         * Passing null resets the target to the full surface.
         */
        /** Forgets any previously reported visible area (usually when the surface goes away). */
        @MainThread
        fun clearVisibleArea() {
            visibleArea = null
        }

        @MainThread
        fun setVisibleArea(area: Rect?) {
            val normalized = if (area != null && area.width() > 0 && area.height() > 0) {
                Rect(area)
            } else {
                null
            }
            visibleArea = normalized

            val renderer = scaledRenderer ?: return
            if (normalized != null) {
                Log.d(
                    TAG,
                    "Visible area for scaled capture: " +
                        "${normalized.width()}x${normalized.height()} at " +
                        "(${normalized.left},${normalized.top})",
                )
                renderer.setTargetArea(
                    normalized.left,
                    normalized.top,
                    normalized.width(),
                    normalized.height(),
                )
            } else {
                Log.d(TAG, "Visible area cleared; using full surface")
                renderer.resetTargetArea()
            }
        }

        /**
         * Start capturing into the [surface].
         *
         * This must only be called after receiving [Listener.onCaptureReady] callback. It not not
         * necessary for this to be called inside the callback though. This will either start a new
         * capture or attach the surface to the existing capture if there was one.
         */
        @MainThread
        fun startCapture(width: Int, height: Int, dpi: Int, surface: Surface) {
            if (projection == null) {
                throw IllegalStateException("Projection not started yet")
            }

            // The direct path (phone preview / legacy activity) draws the VirtualDisplay
            // as-is; tear down any GL compositor left over from the Android Auto path.
            releaseScaledRenderer()
            startDirectCaptureLocked(width, height, dpi, surface)
        }

        /**
         * Start or reattach the Android Auto mirror capture with GL scaling.
         *
         * Unlike [startCapture], the VirtualDisplay captures the phone display at its own
         * aspect ratio into an intermediate SurfaceTexture and [MirrorGlRenderer] draws it on
         * the car [surface], honoring the configured [Preferences.mirrorScaleMode]. This is
         * what makes FIT/FILL/STRETCH work on the car display instead of always being
         * letterboxed by MediaProjection.
         */
        @MainThread
        fun startMirrorCapture(width: Int, height: Int, dpi: Int, surface: Surface) {
            if (projection == null) {
                throw IllegalStateException("Projection not started yet")
            }
            if (width <= 0 || height <= 0) {
                throw IllegalArgumentException("Invalid surface size: ${width}x$height")
            }

            releaseScaledRenderer()
            mirrorSurfaceWidth = width
            mirrorSurfaceHeight = height

            val prefs = Preferences(this@CaptureService)
            val (captureW, captureH, captureDpi) = currentCaptureMetrics()
            val target = visibleArea?.takeIf { it.width() > 0 && it.height() > 0 }
            val createdRenderer = try {
                MirrorGlRenderer(
                    outputSurface = surface,
                    surfaceWidth = width,
                    surfaceHeight = height,
                    targetLeft = target?.left ?: 0,
                    targetTop = target?.top ?: 0,
                    targetWidth = target?.width() ?: width,
                    targetHeight = target?.height() ?: height,
                    sourceWidth = captureW,
                    sourceHeight = captureH,
                    scaleMode = prefs.mirrorScaleMode,
                    frameRate = prefs.mirrorPerformanceMode.frameRate,
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to create GL renderer", t)
                null
            }
            val renderer = createdRenderer?.takeIf { it.inputSurface != null }
            if (renderer == null) {
                createdRenderer?.release()
            }

            if (renderer == null) {
                Log.w(TAG, "GL renderer unavailable, falling back to direct VirtualDisplay")
                startDirectCaptureLocked(width, height, dpi, surface)
                return
            }

            val inputSurface = renderer.inputSurface!!
            try {
                if (virtualDisplay != null) {
                    if (captureW != outputWidth || captureH != outputHeight ||
                        captureDpi != outputDpi) {
                        virtualDisplay!!.resize(captureW, captureH, captureDpi)
                    }
                    virtualDisplay!!.surface = inputSurface
                } else {
                    virtualDisplay = projection!!.createVirtualDisplay(
                        getString(R.string.app_name),
                        captureW,
                        captureH,
                        captureDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
                        inputSurface,
                        null,
                        null,
                    )
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to attach scaled VirtualDisplay", t)
                runCatching { virtualDisplay?.surface = null }
                renderer.release()
                throw t
            }

            scaledRenderer = renderer
            outputWidth = captureW
            outputHeight = captureH
            outputDpi = captureDpi
            Log.d(
                TAG,
                "Scaled capture attached: surface=${width}x$height@${dpi}dpi " +
                    "target=${target?.toString() ?: "full"} " +
                    "capture=${captureW}x$captureH@${captureDpi}dpi " +
                    "mode=${prefs.mirrorScaleMode}",
            )
        }

        private fun startDirectCaptureLocked(width: Int, height: Int, dpi: Int, surface: Surface) {
            mirrorSurfaceWidth = 0
            mirrorSurfaceHeight = 0
            if (virtualDisplay != null) {
                if (width != outputWidth || height != outputHeight || dpi != outputDpi) {
                    virtualDisplay!!.resize(width, height, dpi)
                }
                virtualDisplay!!.surface = surface
            } else {
                virtualDisplay = projection!!.createVirtualDisplay(
                    getString(R.string.app_name),
                    width,
                    height,
                    dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
                    surface,
                    null,
                    null,
                )
            }

            outputWidth = width
            outputHeight = height
            outputDpi = dpi
        }

        /**
         * Stop capturing or detach surface from capture.
         *
         * If [detach] is true, then the surface previously provided by [startCapture] is detached,
         * but the capture remains active. [startCapture] can be called again without re-requesting
         * permissions from the user. If [detach] is false, then the capture pipeline is shut down
         * and [CaptureRequestActivity] must be used again to request user permissions.
         */
        @MainThread
        fun stopCapture(detach: Boolean) {
            virtualDisplay?.surface = null
            releaseScaledRenderer()

            if (!detach) {
                projection?.stop()
            }
        }
    }
}

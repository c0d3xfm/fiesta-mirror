/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.chiller3.mirrormobile.Preferences
import com.chiller3.mirrormobile.R

/**
 * Self-contained mirror surface shared by the phone activity and the legacy Android Auto
 * projection activity.
 *
 * Keeping the capture lifecycle here means both entry points use the exact same surface,
 * reconnection and scaling behavior.
 */
class MirrorSurfaceView(context: Context) : FrameLayout(context), ServiceConnection,
    CaptureService.Listener, TextureView.SurfaceTextureListener,
    SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        private const val RETRY_DELAY_MS = 750L
        private const val FIRST_FRAME_TIMEOUT_MS = 5000L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = Preferences(context)
    private val retryConnection = Runnable {
        when {
            captureBinder != null -> ensureListenerAndAttach()
            serviceBound -> {
                runCatching { context.unbindService(this) }
                serviceBound = false
                bindCaptureService()
            }
            else -> bindCaptureService()
        }
    }
    private val firstFrameTimeout = Runnable {
        if (started && awaitingFirstFrame) {
            captureBinder?.let { runCatching { it.stopCapture(true) } }
            surfaceAttached = false
            awaitingFirstFrame = false
            showStatus(R.string.parked_mirror_retrying)
            scheduleRetry()
        }
    }

    private val textureView = TextureView(context).apply {
        surfaceTextureListener = this@MirrorSurfaceView
        isOpaque = true
    }
    private val statusView = messageView(20f, 0xcc101820.toInt()).apply {
        setText(R.string.parked_mirror_connecting)
    }
    private val orientationView = messageView(16f, 0xddb3261e.toInt()).apply {
        setText(R.string.parked_mirror_rotate_phone)
        visibility = View.GONE
    }

    private var captureBinder: CaptureService.CaptureBinder? = null
    private var captureSurface: Surface? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var sourceWidth = 0
    private var sourceHeight = 0
    private var serviceBound = false
    private var listenerRegistered = false
    private var surfaceAttached = false
    private var awaitingFirstFrame = false
    private var capturedContentVisible = true
    private var started = false

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
        addView(textureView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        addView(statusView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        addView(orientationView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP,
        ))
    }

    fun start() {
        if (started) return
        started = true
        prefs.registerListener(this)
        if (serviceBound) ensureListenerAndAttach() else bindCaptureService()
    }

    fun stop() {
        if (!started && !serviceBound) return
        started = false
        mainHandler.removeCallbacks(retryConnection)
        mainHandler.removeCallbacks(firstFrameTimeout)
        prefs.unregisterListener(this)

        captureBinder?.let { binder ->
            runCatching { binder.stopCapture(true) }
            if (listenerRegistered) {
                runCatching { binder.unregisterCaptureListener(this) }
            }
        }
        listenerRegistered = false
        surfaceAttached = false
        awaitingFirstFrame = false
        captureBinder = null

        if (serviceBound) {
            runCatching { context.unbindService(this) }
            serviceBound = false
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        captureBinder = service as CaptureService.CaptureBinder
        listenerRegistered = false
        surfaceAttached = false
        ensureListenerAndAttach()
    }

    override fun onServiceDisconnected(name: ComponentName) {
        captureBinder = null
        listenerRegistered = false
        surfaceAttached = false
        showStatus(R.string.parked_mirror_retrying)
        scheduleRetry()
    }

    override fun onBindingDied(name: ComponentName) {
        captureBinder = null
        listenerRegistered = false
        surfaceAttached = false
        if (serviceBound) {
            runCatching { context.unbindService(this) }
            serviceBound = false
        }
        showStatus(R.string.parked_mirror_retrying)
        scheduleRetry()
    }

    override fun onCaptureReady() = attachCaptureIfReady()

    override fun onCaptureStopped() {
        surfaceAttached = false
        awaitingFirstFrame = false
        mainHandler.removeCallbacks(firstFrameTimeout)
        showStatus(R.string.parked_mirror_stopped)
    }

    override fun onCaptureCancelled() {
        surfaceAttached = false
        awaitingFirstFrame = false
        mainHandler.removeCallbacks(firstFrameTimeout)
        showStatus(R.string.parked_mirror_cancelled)
    }

    override fun onCapturedContentResized(width: Int, height: Int) {
        sourceWidth = width
        sourceHeight = height
        applyScaleAndOrientation()
    }

    override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
        capturedContentVisible = isVisible
        if (isVisible) {
            if (surfaceAttached) {
                awaitingFirstFrame = true
                showStatus(R.string.parked_mirror_waiting_frame)
                scheduleFirstFrameTimeout()
            }
        } else {
            awaitingFirstFrame = false
            mainHandler.removeCallbacks(firstFrameTimeout)
            showStatus(R.string.parked_mirror_content_hidden)
        }
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        surfaceTexture.setDefaultBufferSize(width, height)
        captureSurface?.release()
        captureSurface = Surface(surfaceTexture)
        surfaceWidth = width
        surfaceHeight = height
        surfaceAttached = false
        configureFrameRate()
        applyScaleAndOrientation()
        attachCaptureIfReady()
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        surfaceTexture.setDefaultBufferSize(width, height)
        surfaceWidth = width
        surfaceHeight = height
        surfaceAttached = false
        configureFrameRate()
        applyScaleAndOrientation()
        attachCaptureIfReady()
    }

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        captureBinder?.let { runCatching { it.stopCapture(true) } }
        captureSurface?.release()
        captureSurface = null
        surfaceWidth = 0
        surfaceHeight = 0
        surfaceAttached = false
        awaitingFirstFrame = false
        mainHandler.removeCallbacks(firstFrameTimeout)
        return true
    }

    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
        if (awaitingFirstFrame) {
            awaitingFirstFrame = false
            mainHandler.removeCallbacks(firstFrameTimeout)
            if (capturedContentVisible) statusView.visibility = View.GONE
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            Preferences.PREF_MIRROR_SCALE_MODE -> applyScaleAndOrientation()
            Preferences.PREF_MIRROR_PERFORMANCE_MODE -> configureFrameRate()
        }
    }

    private fun attachCaptureIfReady() {
        if (!started || surfaceAttached) return
        val binder = captureBinder ?: return
        val surface = captureSurface ?: return
        if (!surface.isValid || !binder.haveCaptureSession()
            || surfaceWidth <= 0 || surfaceHeight <= 0) return

        awaitingFirstFrame = true
        showStatus(R.string.parked_mirror_waiting_frame)
        val attached = runCatching {
            binder.startCapture(
                surfaceWidth,
                surfaceHeight,
                resources.configuration.densityDpi,
                surface,
            )
        }.isSuccess

        if (attached) {
            surfaceAttached = true
            mainHandler.removeCallbacks(retryConnection)
            scheduleFirstFrameTimeout()
            applyScaleAndOrientation()
        } else {
            awaitingFirstFrame = false
            showStatus(R.string.parked_mirror_retrying)
            scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        if (!started) return
        mainHandler.removeCallbacks(retryConnection)
        mainHandler.postDelayed(retryConnection, RETRY_DELAY_MS)
    }

    private fun scheduleFirstFrameTimeout() {
        mainHandler.removeCallbacks(firstFrameTimeout)
        mainHandler.postDelayed(firstFrameTimeout, FIRST_FRAME_TIMEOUT_MS)
    }

    private fun bindCaptureService() {
        if (!started || serviceBound) return
        serviceBound = runCatching {
            context.bindService(
                Intent(context, CaptureService::class.java),
                this,
                Context.BIND_AUTO_CREATE,
            )
        }.getOrDefault(false)
        if (!serviceBound) {
            showStatus(R.string.parked_mirror_retrying)
            scheduleRetry()
        }
    }

    private fun ensureListenerAndAttach() {
        if (!started) return
        val binder = captureBinder ?: return
        if (!listenerRegistered) {
            listenerRegistered = runCatching {
                binder.registerCaptureListener(this)
            }.isSuccess
            if (!listenerRegistered) {
                showStatus(R.string.parked_mirror_retrying)
                scheduleRetry()
                return
            }
        }

        if (binder.haveCaptureSession()) {
            attachCaptureIfReady()
        } else {
            showStatus(R.string.parked_mirror_waiting)
        }
    }

    private fun configureFrameRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            captureSurface?.let { surface ->
                if (surface.isValid) {
                    runCatching {
                        surface.setFrameRate(
                            prefs.mirrorPerformanceMode.frameRate,
                            Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                        )
                    }
                }
            }
        }
    }

    private fun applyScaleAndOrientation() {
        if (surfaceWidth <= 0 || surfaceHeight <= 0) return
        val scale = MirrorTransform.calculate(
            sourceWidth,
            sourceHeight,
            surfaceWidth,
            surfaceHeight,
            prefs.mirrorScaleMode,
        )

        textureView.setTransform(Matrix().apply {
            setScale(
                scale.x,
                scale.y,
                surfaceWidth / 2f,
                surfaceHeight / 2f,
            )
        })
        orientationView.visibility = if (sourceHeight > sourceWidth && sourceWidth > 0) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun showStatus(message: Int) {
        statusView.setText(message)
        statusView.visibility = View.VISIBLE
    }

    private fun messageView(size: Float, background: Int) = TextView(context).apply {
        setTextColor(Color.WHITE)
        setBackgroundColor(background)
        gravity = Gravity.CENTER
        textSize = size
        setPadding(48, 24, 48, 24)
    }
}

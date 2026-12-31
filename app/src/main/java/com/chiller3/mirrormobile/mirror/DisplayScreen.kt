/*
 * SPDX-FileCopyrightText: 2024-2026 Andrew Gunnerson
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.IBinder
import android.util.Log
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.annotations.ExperimentalCarApi
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.chiller3.mirrormobile.Preferences
import com.chiller3.mirrormobile.R

class DisplayScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver,
    SharedPreferences.OnSharedPreferenceChangeListener, ServiceConnection, CaptureService.Listener,
    SurfaceCallback {
    companion object {
        private val TAG = DisplayScreen::class.java.simpleName
    }

    private val prefs = Preferences(carContext)
    private val appManager = carContext.getCarService(AppManager::class.java)
    private var captureBinder: CaptureService.CaptureBinder? = null
    private var lastVisibleArea: Rect? = null

    // Keep the capture in the parked state flow regardless of vehicle speed. The navigation
    // template's raw surface is not detached by Android Auto when the vehicle moves, so mirroring
    // requested in the parked flow simply stays active while driving.
    private var state: DisplayState = DisplayState.ParkedInitial
        set(s) {
            Log.d(TAG, "Updating state: $field -> $s")
            field = s
            invalidate()
        }

    init {
        lifecycle.addObserver(this)
        prefs.registerListener(this)
    }

    @ExperimentalCarApi
    override fun onGetTemplate(): Template {
        val (titleResId, listener, enabled) = when (state) {
            // Navigation template must have an action button.
            DisplayState.ParkedInitial,
            DisplayState.DrivingInitial,
            is DisplayState.ParkedHaveService,
            is DisplayState.DrivingHaveService,
            is DisplayState.ParkedHaveSurface,
            is DisplayState.DrivingHaveSurface,
            is DisplayState.CancelledHaveService,
            is DisplayState.Driving,
            is DisplayState.Requesting ->
                Triple(R.string.mirror_bottom_unavailable, {}, false)
            is DisplayState.Cancelled,
            is DisplayState.Inactive ->
                Triple(R.string.mirror_button_start, ::onStartPressed, true)
            is DisplayState.Mirroring ->
                Triple(R.string.mirror_button_stop, ::onStopPressed, true)
        }

        val action = Action.Builder()
            .setTitle(carContext.getString(titleResId))
            .setOnClickListener(listener)
            .setEnabled(enabled)
            .build()

        val actionStrip = ActionStrip.Builder()
            .addAction(action)
            .apply {
                // With Android Auto, exiting is really restarting the app, so only show the button
                // when debug mode is enabled to avoid confusion.
                if (Preferences(carContext).isDebugMode) {
                    addAction(
                        Action.Builder()
                            .setTitle(carContext.getString(R.string.mirror_button_exit))
                            .setOnClickListener(carContext::finishCarApp)
                            .build()
                    )
                }
            }
            .build()

        // Always a NavigationTemplate with an action strip, like aabrowser-drive and Love-Drive:
        // its raw surface is the one Android Auto keeps available while the vehicle is moving.
        return NavigationTemplate.Builder()
            .setActionStrip(actionStrip)
            .build()
    }

    override fun onCreate(owner: LifecycleOwner) {
        Log.d(TAG, "onCreate()")

        appManager.setSurfaceCallback(this)

        val intent = Intent(carContext, CaptureService::class.java)
        carContext.bindService(intent, this, Context.BIND_AUTO_CREATE)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        Log.d(TAG, "onDestroy()")

        state.getTransitionOrNull(DisplayState.StopMirroring::class.java)
            ?.stopMirroring()
            ?.let { state = it }

        onBinderGone()
        carContext.unbindService(this)

        appManager.setSurfaceCallback(null)

        prefs.unregisterListener(this)

        lifecycle.removeObserver(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == Preferences.PREF_DEBUG_MODE) {
            invalidate()
        }
    }

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        Log.d(TAG, "Connected to service: $name")

        val binder = service as CaptureService.CaptureBinder
        captureBinder = binder
        lastVisibleArea?.let { binder.setVisibleArea(it) }

        state = state.getTransition(DisplayState.AttachService::class.java)
            .attachService(binder, this, carContext, prefs.autoStart)
    }

    override fun onServiceDisconnected(name: ComponentName) {
        Log.d(TAG, "Disconnected from service (crash?): $name")
        onBinderGone()
    }

    private fun onBinderGone() {
        state = state.getTransition(DisplayState.DetachService::class.java).detachService(this)
        captureBinder = null
    }

    override fun onCaptureReady() {
        Log.d(TAG, "Capture is ready")

        state.getTransitionOrNull(DisplayState.StartMirroring::class.java)
            ?.tryStartMirroring(carContext, prefs.autoStart)
            ?.let { state = it }
    }

    override fun onCaptureStopped() {
        Log.d(TAG, "Capture was stopped")

        // This is fallible because we could potentially receive this in any state where the service
        // is connected, but only some states require a transition.
        state.getTransitionOrNull(DisplayState.CaptureStopped::class.java)
            ?.captureStopped()
            ?.let { state = it }
    }

    override fun onCaptureCancelled() {
        Log.d(TAG, "Capture was cancelled")

        state = state.getTransition(DisplayState.RequestCancelled::class.java).requestCancelled()
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        Log.d(
            TAG,
            "Surface is available: ${surfaceContainer.width}x${surfaceContainer.height} " +
                "@${surfaceContainer.dpi}dpi",
        )

        // This is fallible because Android Auto sometimes calls this twice without first calling
        // onSurfaceDestroyed(). We don't allow no-op attachSurface() state transitions.
        state.getTransitionOrNull(DisplayState.AttachSurface::class.java)
            ?.attachSurface(surfaceContainer, carContext, prefs.autoStart)
            ?.let { state = it }
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        Log.d(TAG, "Surface is being destroyed")

        lastVisibleArea = null
        captureBinder?.clearVisibleArea()
        state = state.getTransition(DisplayState.DetachSurface::class.java).detachSurface()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        Log.d(TAG, "Visible area: $visibleArea")
        lastVisibleArea = Rect(visibleArea)
        captureBinder?.setVisibleArea(visibleArea)
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        Log.d(TAG, "Stable area: $stableArea")
    }

    override fun onCapturedContentResized(width: Int, height: Int) {
        Log.d(TAG, "Captured content resized: ${width}x$height")
    }

    private fun onStartPressed() {
        Log.d(TAG, "Start button pressed")

        state = state.getTransition(DisplayState.StartMirroring::class.java)
            .tryStartMirroring(carContext, true)
    }

    private fun onStopPressed() {
        Log.d(TAG, "Stop button pressed")

        state = state.getTransition(DisplayState.StopMirroring::class.java).stopMirroring()
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * Phone-side mirror preview.
 *
 * Phone-side mirror preview. The Android Auto entry point is [DisplayService] (navigation-category
 * template service); Android Auto never sees this activity. Both the car surface and this preview
 * share [MirrorSurfaceView].
 */
class ParkedMirrorActivity : ComponentActivity() {
    private lateinit var mirrorView: MirrorSurfaceView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mirrorView = MirrorSurfaceView(this)
        setContentView(mirrorView)
    }

    override fun onStart() {
        super.onStart()
        mirrorView.start()
    }

    override fun onStop() {
        mirrorView.stop()
        super.onStop()
    }
}

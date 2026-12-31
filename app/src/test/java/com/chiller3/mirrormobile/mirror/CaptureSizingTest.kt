/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureSizingTest {
    @Test
    fun syncVisibleAreaLimitsLandscapeCapture() {
        // Visible area 784x300 -> cap 1176, landscape phone 2424x1080.
        val (w, h) = CaptureSizing.calculate(2424, 1080, 784, 300)

        assertEquals(1176, w)
        assertEquals(522, h)
    }

    @Test
    fun syncVisibleAreaLimitsPortraitCapture() {
        val (w, h) = CaptureSizing.calculate(1080, 2424, 784, 300)

        assertEquals(522, w)
        assertEquals(1176, h)
    }

    @Test
    fun expandedSyncVisibleAreaKeepsSameCap() {
        // Visible area 784x376 -> 1176 as well.
        val (w, h) = CaptureSizing.calculate(2424, 1080, 784, 376)

        assertEquals(1176, w)
        assertEquals(522, h)
    }

    @Test
    fun neverUpscalesSmallScreens() {
        val (w, h) = CaptureSizing.calculate(800, 480, 784, 300)

        assertEquals(800, w)
        assertEquals(480, h)
    }

    @Test
    fun largeTargetsStillCappedAt1920() {
        val (w, h) = CaptureSizing.calculate(2424, 1080, 1400, 900)

        assertEquals(1920, w)
        assertEquals(854, h)
    }

    @Test
    fun unknownTargetFallsBackToMaximum() {
        assertEquals(1920, CaptureSizing.longEdgeForTarget(0, 0))
        val (w, h) = CaptureSizing.calculate(2424, 1080, 0, 0)

        assertEquals(1920, w)
        assertEquals(854, h)
    }

    @Test
    fun tinyTargetsClampToMinimum() {
        assertEquals(960, CaptureSizing.longEdgeForTarget(320, 200))
        val (w, h) = CaptureSizing.calculate(2424, 1080, 320, 200)

        assertEquals(960, w)
        assertEquals(426, h)
    }

    @Test
    fun oddDimensionsAreRoundedDownToEven() {
        val (w, h) = CaptureSizing.calculate(1001, 999, 784, 300)

        assertEquals(1000, w)
        assertEquals(998, h)
    }
}

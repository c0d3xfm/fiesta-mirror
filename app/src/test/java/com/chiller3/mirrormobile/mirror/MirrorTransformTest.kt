/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import com.chiller3.mirrormobile.MirrorScaleMode
import org.junit.Assert.assertEquals
import org.junit.Test

class MirrorTransformTest {
    @Test
    fun fitDoesNotAlterTargetSurface() {
        val scale = MirrorTransform.calculate(1080, 2400, 800, 480, MirrorScaleMode.FIT)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun fillScalesPortraitContentUniformly() {
        val scale = MirrorTransform.calculate(1080, 2400, 800, 480, MirrorScaleMode.FILL)

        assertEquals(3.7037f, scale.x, 0.001f)
        assertEquals(scale.x, scale.y, 0.0001f)
    }

    @Test
    fun stretchExpandsOnlyTheLetterboxedAxis() {
        val scale = MirrorTransform.calculate(2400, 1080, 800, 480, MirrorScaleMode.STRETCH)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1.3333f, scale.y, 0.001f)
    }

    @Test
    fun unknownSourceSizeUsesIdentity() {
        val scale = MirrorTransform.calculate(0, 0, 800, 480, MirrorScaleMode.FILL)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glFitLetterboxesWideLandscapeContent() {
        val scale = MirrorTransform.calculateGl(2400, 1080, 800, 480, MirrorScaleMode.FIT)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(0.75f, scale.y, 0.001f)
    }

    @Test
    fun glFitPillarboxesPortraitContent() {
        val scale = MirrorTransform.calculateGl(1080, 2400, 800, 480, MirrorScaleMode.FIT)

        assertEquals(0.27f, scale.x, 0.001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glFillCropsSidesOfWideLandscapeContent() {
        val scale = MirrorTransform.calculateGl(2400, 1080, 800, 480, MirrorScaleMode.FILL)

        assertEquals(1.3333f, scale.x, 0.001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glFillCropsTopAndBottomOfPortraitContent() {
        val scale = MirrorTransform.calculateGl(1080, 2400, 800, 480, MirrorScaleMode.FILL)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(3.7037f, scale.y, 0.001f)
    }

    @Test
    fun glFillFillsExactAspectMatch() {
        val scale = MirrorTransform.calculateGl(1600, 960, 800, 480, MirrorScaleMode.FILL)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glStretchAlwaysUsesWholeTarget() {
        val scale = MirrorTransform.calculateGl(2400, 1080, 800, 480, MirrorScaleMode.STRETCH)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glUnknownSourceSizeUsesIdentity() {
        val scale = MirrorTransform.calculateGl(0, 0, 800, 480, MirrorScaleMode.FILL)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glFitLandscapePhoneInsideSyn3VisibleAreaPillarboxesSides() {
        // Surface 800x480, Android Auto visible area Rect(8, 84 - 792, 384) = 784x300.
        val scale = MirrorTransform.calculateGl(1920, 854, 784, 300, MirrorScaleMode.FIT)

        assertEquals(0.8603f, scale.x, 0.001f)
        assertEquals(1f, scale.y, 0.0001f)
    }

    @Test
    fun glFillLandscapePhoneInsideSyn3VisibleAreaCropsMinimally() {
        val scale = MirrorTransform.calculateGl(1920, 854, 784, 300, MirrorScaleMode.FILL)

        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1.1624f, scale.y, 0.001f)
    }

    @Test
    fun glFillLandscapePhoneInsideExpandedVisibleAreaCropsSides() {
        // With the host bars hidden the visible area grows to Rect(8, 8 - 792, 384) = 784x376.
        val scale = MirrorTransform.calculateGl(1920, 854, 784, 376, MirrorScaleMode.FILL)

        assertEquals(1.0783f, scale.x, 0.001f)
        assertEquals(1f, scale.y, 0.0001f)
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import com.chiller3.mirrormobile.MirrorScaleMode
import kotlin.math.max

data class MirrorScale(val x: Float, val y: Float)

object MirrorTransform {
    /**
     * Scale factors for the GL compositor used by the Android Auto surface.
     *
     * The captured phone frame is drawn on a full-screen quad (texture 0..1 mapped to NDC
     * -1..1), so with (1, 1) it is stretched to the whole target. [MirrorScaleMode.FIT] shrinks
     * one axis to keep the source aspect inside the target, [MirrorScaleMode.FILL] grows one
     * axis so the source covers the target and the overflow is clipped, and
     * [MirrorScaleMode.STRETCH] fills without preserving aspect.
     */
    fun calculateGl(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        mode: MirrorScaleMode,
    ): MirrorScale {
        if (targetWidth <= 0 || targetHeight <= 0) return MirrorScale(1f, 1f)
        if (sourceWidth <= 0 || sourceHeight <= 0) return MirrorScale(1f, 1f)

        val sourceAspect = sourceWidth.toFloat() / sourceHeight
        val targetAspect = targetWidth.toFloat() / targetHeight

        return when (mode) {
            MirrorScaleMode.FIT -> if (sourceAspect > targetAspect) {
                MirrorScale(1f, targetAspect / sourceAspect)
            } else {
                MirrorScale(sourceAspect / targetAspect, 1f)
            }
            MirrorScaleMode.FILL -> if (sourceAspect > targetAspect) {
                MirrorScale(sourceAspect / targetAspect, 1f)
            } else {
                MirrorScale(1f, targetAspect / sourceAspect)
            }
            MirrorScaleMode.STRETCH -> MirrorScale(1f, 1f)
        }
    }

    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        mode: MirrorScaleMode,
    ): MirrorScale {
        if (targetWidth <= 0 || targetHeight <= 0) return MirrorScale(1f, 1f)

        val sourceAspect = if (sourceWidth > 0 && sourceHeight > 0) {
            sourceWidth.toFloat() / sourceHeight
        } else {
            targetWidth.toFloat() / targetHeight
        }
        val targetAspect = targetWidth.toFloat() / targetHeight
        val correction = max(sourceAspect / targetAspect, targetAspect / sourceAspect)

        return when (mode) {
            MirrorScaleMode.FIT -> MirrorScale(1f, 1f)
            MirrorScaleMode.FILL -> MirrorScale(correction, correction)
            MirrorScaleMode.STRETCH -> {
                if (sourceAspect < targetAspect) {
                    MirrorScale(correction, 1f)
                } else {
                    MirrorScale(1f, correction)
                }
            }
        }
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

/**
 * Chooses the resolution of the scaled capture VirtualDisplay.
 *
 * The mirrored phone screen is downscaled in the VirtualDisplay, uploaded to the GL compositor
 * and downscaled again onto the visible Android Auto rectangle (784x300 on SYNC 3.4). Capturing
 * at the phone's 2424x1080 wastes a lot of bandwidth and GPU time for pixels that are thrown
 * away, so the long edge is capped to 1.5x the longest edge of the visible target, clamped
 * between [MIN_LONG_EDGE] and [MAX_LONG_EDGE]. The extra headroom keeps text crisp when the
 * host chrome hides and the visible area grows, without capturing at full phone resolution.
 */
object CaptureSizing {
    const val MIN_LONG_EDGE = 960
    const val MAX_LONG_EDGE = 1920

    private const val TARGET_HEADROOM = 1.5f

    fun longEdgeForTarget(targetWidth: Int, targetHeight: Int): Int {
        val targetLongEdge = maxOf(targetWidth, targetHeight)
        if (targetLongEdge <= 0) return MAX_LONG_EDGE
        return (targetLongEdge * TARGET_HEADROOM).toInt()
            .coerceIn(MIN_LONG_EDGE, MAX_LONG_EDGE)
    }

    /**
     * Returns the even, non-upscaled capture size for [rawWidth] x [rawHeight] given the visible
     * target area. A target of zero falls back to the 1920 maximum.
     */
    fun calculate(
        rawWidth: Int,
        rawHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): Pair<Int, Int> {
        var width = rawWidth.coerceAtLeast(2)
        var height = rawHeight.coerceAtLeast(2)

        val longEdge = maxOf(width, height)
        val cap = longEdgeForTarget(targetWidth, targetHeight)
        if (longEdge > cap) {
            val scale = cap.toFloat() / longEdge
            width = (width * scale).toInt().coerceAtLeast(2)
            height = (height * scale).toInt().coerceAtLeast(2)
        }

        width = width and 1.inv()
        height = height and 1.inv()
        return width.coerceAtLeast(2) to height.coerceAtLeast(2)
    }
}

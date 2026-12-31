/*
 * SPDX-FileCopyrightText: 2026 Fiesta Mirror contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.chiller3.mirrormobile.MirrorScaleMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Composites the MediaProjection output onto an Android Auto surface.
 *
 * The [android.hardware.display.VirtualDisplay] writes into a [SurfaceTexture] instead of
 * directly into the car surface. Frames are then drawn with an EGL window surface, which lets
 * [MirrorScaleMode] actually crop or stretch the mirrored phone content on the car display. A
 * VirtualDisplay attached directly to the car surface always letterboxes the phone content, no
 * matter what the app does.
 *
 * Android Auto gives the app a surface of [surfaceWidth] x [surfaceHeight], but draws its own
 * status bar and action strip on top. Only the rectangle reported through
 * `SurfaceCallback.onVisibleAreaChanged` is actually visible to the user (on SYNC 3.4 that is
 * 784x300 inside 800x480). The quad is therefore laid out inside a target rectangle within the
 * surface, and the aspect ratio is computed against that rectangle, not against the full surface.
 */
class MirrorGlRenderer(
    outputSurface: Surface,
    surfaceWidth: Int,
    surfaceHeight: Int,
    targetLeft: Int,
    targetTop: Int,
    targetWidth: Int,
    targetHeight: Int,
    sourceWidth: Int,
    sourceHeight: Int,
    scaleMode: MirrorScaleMode,
    frameRate: Float,
) {
    companion object {
        private const val TAG = "MirrorGlRenderer"
        private const val SYNC_TIMEOUT_SECONDS = 3L
        private const val STATS_INTERVAL_NANOS = 5_000_000_000L

        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )

        private val QUAD_TEX_COORDS = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f,
        )

        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uSTMatrix;
            uniform vec2 uOffset;
            uniform vec2 uAreaScale;
            uniform vec2 uScale;
            varying vec2 vTexCoord;
            void main() {
                vec2 p = aPosition.xy * uAreaScale * uScale;
                gl_Position = vec4(uOffset + p, 0.0, 1.0);
                vTexCoord = (uSTMatrix * aTexCoord).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """
    }

    private val thread = HandlerThread(TAG).apply { start() }
    private val handler = Handler(thread.looper)

    // Everything below is only touched on the GL thread.
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var programId = 0
    private var positionHandle = 0
    private var texCoordHandle = 0
    private var stMatrixHandle = 0
    private var offsetHandle = 0
    private var areaScaleHandle = 0
    private var scaleHandle = 0
    private var textureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    @Volatile
    private var inputSurfaceRef: Surface? = null
    private var sourceW = sourceWidth
    private var sourceH = sourceHeight
    private var destW = surfaceWidth
    private var destH = surfaceHeight
    private var targetL = 0
    private var targetT = 0
    private var targetW = 0
    private var targetH = 0
    private var mode = scaleMode
    private var fps = frameRate.coerceAtLeast(1f)
    private var hasFrame = false
    private var framePending = false
    private val stMatrix = FloatArray(16)
    private var lastDrawNanos = 0L
    private var deferredDrawScheduled = false
    private var released = false
    private var failed = false
    private var statsWindowStartNanos = 0L
    private var statsDraws = 0
    private var statsNewFrames = 0

    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(QUAD_VERTICES)
        .apply { position(0) }

    private val texCoordBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_TEX_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(QUAD_TEX_COORDS)
        .apply { position(0) }

    private val deferredDraw = Runnable {
        deferredDrawScheduled = false
        if (!released && !failed && framePending) {
            lastDrawNanos = SystemClock.elapsedRealtimeNanos()
            drawLocked()
        }
    }

    /** Surface to hand to the MediaProjection VirtualDisplay, or null if GL setup failed. */
    val inputSurface: Surface?
        get() = if (failed) null else inputSurfaceRef

    init {
        val target = normalizeTarget(targetLeft, targetTop, targetWidth, targetHeight)
        targetL = target[0]
        targetT = target[1]
        targetW = target[2]
        targetH = target[3]

        runSync {
            try {
                initEglLocked(outputSurface)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize GL renderer", t)
                failed = true
                cleanupLocked()
            }
        }
    }

    /**
     * Clamps a rectangle in surface coordinates (origin top-left) to the surface bounds.
     * An empty or inverted rectangle falls back to the full surface.
     */
    private fun normalizeTarget(left: Int, top: Int, width: Int, height: Int): IntArray {
        if (destW <= 0 || destH <= 0) return intArrayOf(0, 0, destW, destH)
        if (width <= 0 || height <= 0) return intArrayOf(0, 0, destW, destH)
        val w = width.coerceAtMost(destW)
        val h = height.coerceAtMost(destH)
        val l = left.coerceIn(0, destW - w)
        val t = top.coerceIn(0, destH - h)
        return intArrayOf(l, t, w, h)
    }

    /**
     * Sets the part of the surface that is actually visible to the user, in surface pixels
     * (origin top-left). Android Auto covers the rest with its own chrome. Passing a null or
     * empty rectangle resets the target to the full surface.
     */
    fun setTargetArea(left: Int, top: Int, width: Int, height: Int) {
        post {
            val target = normalizeTarget(left, top, width, height)
            if (target[0] == targetL && target[1] == targetT &&
                target[2] == targetW && target[3] == targetH) {
                return@post
            }
            targetL = target[0]
            targetT = target[1]
            targetW = target[2]
            targetH = target[3]
            Log.d(
                TAG,
                "Target area: ${targetW}x$targetH at (${targetL},${targetT}) " +
                    "of ${destW}x$destH mode=$mode",
            )
            if (hasFrame) {
                lastDrawNanos = SystemClock.elapsedRealtimeNanos()
                drawLocked()
            }
        }
    }

    /** Resets the target area to the full surface. */
    fun resetTargetArea() {
        setTargetArea(0, 0, destW, destH)
    }

    fun updateSourceSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        post {
            if (sourceW == width && sourceH == height) return@post
            sourceW = width
            sourceH = height
            surfaceTexture?.setDefaultBufferSize(width, height)
            if (hasFrame) {
                lastDrawNanos = SystemClock.elapsedRealtimeNanos()
                drawLocked()
            }
        }
    }

    fun updateScaleMode(newMode: MirrorScaleMode) {
        post {
            if (mode == newMode) return@post
            mode = newMode
            Log.d(TAG, "Scale mode changed: $mode")
            if (hasFrame) {
                lastDrawNanos = SystemClock.elapsedRealtimeNanos()
                drawLocked()
            }
        }
    }

    fun updateFrameRate(frameRate: Float) {
        post { fps = frameRate.coerceAtLeast(1f) }
    }

    fun release() {
        val latch = CountDownLatch(1)
        val posted = handler.post {
            try {
                released = true
                handler.removeCallbacks(deferredDraw)
                deferredDrawScheduled = false
                framePending = false
                cleanupLocked()
            } finally {
                latch.countDown()
            }
        }
        if (posted) {
            try {
                latch.await(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        thread.quitSafely()
    }

    private fun post(block: () -> Unit) {
        handler.post {
            if (released || failed) return@post
            try {
                block()
            } catch (t: Throwable) {
                Log.e(TAG, "GL operation failed", t)
            }
        }
    }

    private fun runSync(block: () -> Unit) {
        val latch = CountDownLatch(1)
        val posted = handler.post {
            try {
                if (!released) block()
            } catch (t: Throwable) {
                Log.e(TAG, "GL operation failed", t)
            } finally {
                latch.countDown()
            }
        }
        if (!posted) return
        try {
            latch.await(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun initEglLocked(outputSurface: Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL display" }

        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            "eglInitialize failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
        }
        eglConfig = chooseConfigLocked()

        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE,
        )
        eglContext = EGL14.eglCreateContext(
            eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) {
            "eglCreateContext failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
        }

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        windowSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, eglConfig, outputSurface, surfaceAttribs, 0,
        )
        check(windowSurface != EGL14.EGL_NO_SURFACE) {
            "eglCreateWindowSurface failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
        }
        check(EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)) {
            "eglMakeCurrent failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
        }
        EGL14.eglSwapInterval(eglDisplay, 0)

        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        programId = GLES20.glCreateProgram()
        GLES20.glAttachShader(programId, vertexShader)
        GLES20.glAttachShader(programId, fragmentShader)
        GLES20.glLinkProgram(programId)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(programId, GLES20.GL_LINK_STATUS, linkStatus, 0)
        check(linkStatus[0] != 0) {
            "Program link failed: ${GLES20.glGetProgramInfoLog(programId)}"
        }
        positionHandle = GLES20.glGetAttribLocation(programId, "aPosition")
        texCoordHandle = GLES20.glGetAttribLocation(programId, "aTexCoord")
        stMatrixHandle = GLES20.glGetUniformLocation(programId, "uSTMatrix")
        offsetHandle = GLES20.glGetUniformLocation(programId, "uOffset")
        areaScaleHandle = GLES20.glGetUniformLocation(programId, "uAreaScale")
        scaleHandle = GLES20.glGetUniformLocation(programId, "uScale")

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE,
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE,
        )
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        val st = SurfaceTexture(textureId).apply {
            setDefaultBufferSize(sourceW, sourceH)
            setOnFrameAvailableListener({ onFrameAvailable() }, handler)
        }
        surfaceTexture = st
        inputSurfaceRef = Surface(st)

        Log.d(
            TAG,
            "GL renderer ready: dest=${destW}x$destH target=${targetW}x$targetH" +
                "@($targetL,$targetT) source=${sourceW}x$sourceH mode=$mode fps=$fps",
        )
    }

    private fun chooseConfigLocked(): EGLConfig {
        val candidates = listOf(
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            ),
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            ),
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            ),
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        for (attribs in candidates) {
            val matched = EGL14.eglChooseConfig(
                eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0,
            )
            if (matched && numConfigs[0] > 0 && configs[0] != null) {
                return configs[0]!!
            }
        }
        error("No compatible EGL config found")
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) {
            "Shader compilation failed: ${GLES20.glGetShaderInfoLog(shader)}"
        }
        return shader
    }

    private fun makeCurrentLocked(): Boolean {
        if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglContext == EGL14.EGL_NO_CONTEXT) {
            return false
        }
        if (windowSurface == EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)
    }

    private fun onFrameAvailable() {
        if (released || failed) return
        if (surfaceTexture == null || windowSurface == EGL14.EGL_NO_SURFACE) return
        // Only flag the frame here. updateTexImage() is deferred to drawLocked() so frames
        // dropped by the fps cap never touch the EGL context, and a burst of frames results
        // in a single texture update to the newest one.
        framePending = true

        val now = SystemClock.elapsedRealtimeNanos()
        val interval = (1_000_000_000L / fps).toLong()
        val elapsed = now - lastDrawNanos
        if (lastDrawNanos == 0L || elapsed >= interval) {
            if (deferredDrawScheduled) {
                handler.removeCallbacks(deferredDraw)
                deferredDrawScheduled = false
            }
            lastDrawNanos = now
            drawLocked()
        } else if (!deferredDrawScheduled) {
            deferredDrawScheduled = true
            val delayMs = ((interval - elapsed) / 1_000_000L).coerceAtLeast(1L)
            handler.postDelayed(deferredDraw, delayMs)
        }
    }

    private fun drawLocked() {
        if (released || failed) return
        if (windowSurface == EGL14.EGL_NO_SURFACE) return
        if (!makeCurrentLocked()) return

        var consumedFrame = false
        if (framePending) {
            val st = surfaceTexture
            if (st != null) {
                try {
                    st.updateTexImage()
                    st.getTransformMatrix(stMatrix)
                    hasFrame = true
                    consumedFrame = true
                } catch (t: Throwable) {
                    Log.e(TAG, "updateTexImage failed", t)
                }
            }
            framePending = false
        }

        GLES20.glViewport(0, 0, destW, destH)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (hasFrame && textureId != 0) {
            // Scale against the visible target rectangle, not the full surface. The quad is
            // first placed on the target rectangle (uAreaScale/uOffset in normalized device
            // coordinates) and then FIT/FILL/STRETCH is applied around its center.
            val scale = MirrorTransform.calculateGl(sourceW, sourceH, targetW, targetH, mode)
            val areaScaleX = targetW.toFloat() / destW
            val areaScaleY = targetH.toFloat() / destH
            val offsetX = ((targetL + targetW / 2f) / destW) * 2f - 1f
            val offsetY = 1f - ((targetT + targetH / 2f) / destH) * 2f

            GLES20.glUseProgram(programId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)

            GLES20.glEnableVertexAttribArray(positionHandle)
            GLES20.glVertexAttribPointer(
                positionHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer,
            )
            GLES20.glEnableVertexAttribArray(texCoordHandle)
            GLES20.glVertexAttribPointer(
                texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer,
            )
            GLES20.glUniformMatrix4fv(stMatrixHandle, 1, false, stMatrix, 0)
            GLES20.glUniform2f(offsetHandle, offsetX, offsetY)
            GLES20.glUniform2f(areaScaleHandle, areaScaleX, areaScaleY)
            GLES20.glUniform2f(scaleHandle, scale.x, scale.y)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(positionHandle)
            GLES20.glDisableVertexAttribArray(texCoordHandle)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
            GLES20.glUseProgram(0)
        }

        if (!EGL14.eglSwapBuffers(eglDisplay, windowSurface)) {
            Log.w(TAG, "eglSwapBuffers failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
        } else {
            recordRenderStats(consumedFrame)
        }
    }

    private fun recordRenderStats(consumedFrame: Boolean) {
        val now = SystemClock.elapsedRealtimeNanos()
        if (statsWindowStartNanos == 0L) {
            statsWindowStartNanos = now
            statsDraws = 0
            statsNewFrames = 0
        }
        statsDraws++
        if (consumedFrame) statsNewFrames++

        val elapsed = now - statsWindowStartNanos
        if (elapsed < STATS_INTERVAL_NANOS) return

        val seconds = elapsed / 1_000_000_000.0
        Log.d(
            TAG,
            String.format(
                Locale.US,
                "Render stats: %.1f draws/s, %.1f new frames/s, source=%dx%d, " +
                    "target=%dx%d, mode=%s, cap=%.0f fps",
                statsDraws / seconds,
                statsNewFrames / seconds,
                sourceW,
                sourceH,
                targetW,
                targetH,
                mode,
                fps,
            ),
        )
        statsWindowStartNanos = now
        statsDraws = 0
        statsNewFrames = 0
    }

    private fun cleanupLocked() {
        inputSurfaceRef?.let { runCatching { it.release() } }
        inputSurfaceRef = null
        surfaceTexture?.let {
            runCatching { it.setOnFrameAvailableListener(null) }
            runCatching { it.release() }
        }
        surfaceTexture = null
        hasFrame = false
        framePending = false

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (windowSurface != EGL14.EGL_NO_SURFACE) {
                runCatching {
                    EGL14.eglMakeCurrent(
                        eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT,
                    )
                    EGL14.eglDestroySurface(eglDisplay, windowSurface)
                }
                windowSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            runCatching { EGL14.eglTerminate(eglDisplay) }
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
        programId = 0
        textureId = 0
    }
}

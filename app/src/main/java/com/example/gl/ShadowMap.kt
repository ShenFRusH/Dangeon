package com.example.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Lightweight depth-only OpenGL ES 2.0 shader that packs normalized `[0, 1]` clip depth
 * into 24-bit RGB channels so dynamic shadow maps work on every GLES 2.0+ GPU without
 * requiring `GL_OES_depth_texture`.
 */
class ShadowProgram {
    val programId: Int
    val aPos: Int
    val uMvp: Int

    init {
        val vs = compileGlShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileGlShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        programId = linkGlProgram(vs, fs)
        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
    }

    fun dispose() {
        if (programId != 0) GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPos;
            uniform mat4 uMvp;
            varying float vDepth;
            void main() {
                vec4 clip = uMvp * vec4(aPos, 1.0);
                vDepth = clip.z / clip.w * 0.5 + 0.5;
                gl_Position = clip;
            }
        """

        private const val FRAGMENT_SRC = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            varying float vDepth;
            void main() {
                float d = clamp(vDepth, 0.0, 0.99999);
                vec3 enc = fract(vec3(1.0, 255.0, 65025.0) * d);
                enc.xy -= enc.yz / 255.0;
                gl_FragColor = vec4(enc, 1.0);
            }
        """
    }
}

/**
 * Real-time texel-snapped orthographic directional shadow map backed by an RGBA8 FBO
 * (with a 16-bit depth renderbuffer) for universal OpenGL ES 2.0 compatibility.
 * Softness is performed via 3x3 PCF in `LitProgram` while the packed texture uses `GL_NEAREST`.
 */
class ShadowMap(val size: Int = DEFAULT_SIZE) {
    val program = ShadowProgram()
    val fboId: Int
    val depthTexId: Int
    val depthRboId: Int
    val isAvailable: Boolean

    val lightSpaceMatrix = FloatArray(16)
    private val lightView = FloatArray(16)
    private val lightOrtho = FloatArray(16)
    private val originClip = FloatArray(4)

    init {
        val fbos = IntArray(1)
        val texs = IntArray(1)
        val rbos = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        GLES20.glGenTextures(1, texs, 0)
        GLES20.glGenRenderbuffers(1, rbos, 0)

        fboId = fbos[0]
        depthTexId = texs[0]
        depthRboId = rbos[0]

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )

        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depthRboId)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, size, size)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D, depthTexId, 0
        )
        GLES20.glFramebufferRenderbuffer(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT,
            GLES20.GL_RENDERBUFFER, depthRboId
        )

        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        isAvailable = (status == GLES20.GL_FRAMEBUFFER_COMPLETE)

        if (isAvailable) {
            GLES20.glViewport(0, 0, size, size)
            GLES20.glClearColor(1f, 1f, 1f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    fun updateLightMatrix(centerX: Float, centerY: Float, centerZ: Float, halfExtent: Float = DEFAULT_HALF_EXTENT) {
        buildSnappedLightMatrix(
            outMatrix = lightSpaceMatrix,
            lightView = lightView,
            lightOrtho = lightOrtho,
            originClip = originClip,
            centerX = centerX,
            centerY = centerY,
            centerZ = centerZ,
            halfExtent = halfExtent,
            mapSize = size
        )
    }

    fun begin() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glViewport(0, 0, size, size)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
        GLES20.glClearColor(1f, 1f, 1f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program.programId)
    }

    fun end(viewportWidth: Int, viewportHeight: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    fun dispose() {
        program.dispose()
        if (fboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        if (depthTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(depthTexId), 0)
        if (depthRboId != 0) GLES20.glDeleteRenderbuffers(1, intArrayOf(depthRboId), 0)
    }

    companion object {
        const val DEFAULT_SIZE = 1024
        const val DEFAULT_HALF_EXTENT = 8.6f

        /** Upper-back-left dominant key light direction (sweeps dramatic shadows forward-right across floors). */
        val KEY_LIGHT_DIR: FloatArray = normalize3(-0.46f, 0.78f, -0.44f)

        internal fun normalize3(x: Float, y: Float, z: Float): FloatArray {
            val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
            return floatArrayOf(x / len, y / len, z / len)
        }

        internal fun buildSnappedLightMatrix(
            outMatrix: FloatArray,
            lightView: FloatArray,
            lightOrtho: FloatArray,
            originClip: FloatArray,
            centerX: Float,
            centerY: Float,
            centerZ: Float,
            halfExtent: Float,
            mapSize: Int
        ) {
            val lx = KEY_LIGHT_DIR[0]
            val ly = KEY_LIGHT_DIR[1]
            val lz = KEY_LIGHT_DIR[2]
            val dist = 14.5f
            Matrix.setLookAtM(
                lightView, 0,
                centerX + lx * dist, centerY + ly * dist, centerZ + lz * dist,
                centerX, centerY, centerZ,
                0f, 1f, 0f
            )
            Matrix.orthoM(lightOrtho, 0, -halfExtent, halfExtent, -halfExtent, halfExtent, 1.5f, 32f)
            Matrix.multiplyMM(outMatrix, 0, lightOrtho, 0, lightView, 0)

            // Snap world origin to exact shadow-map texel grid to eliminate shadow crawling during movement
            val halfTex = mapSize * 0.5f
            originClip[0] = outMatrix[12] * halfTex
            originClip[1] = outMatrix[13] * halfTex
            val snapX = (round(originClip[0]) - originClip[0]) / halfTex
            val snapY = (round(originClip[1]) - originClip[1]) / halfTex
            outMatrix[12] += snapX
            outMatrix[13] += snapY
        }

        /** Pure-Kotlin mirror of GLSL `packDepth` (quantized to 8-bit RGBA8 bytes) for unit testing. */
        internal fun packDepthRgb(depth: Float): IntArray {
            val d = depth.coerceIn(0f, 0.99999f)
            val e0 = d - floor(d)
            val e1 = (d * 255f) - floor(d * 255f)
            val e2 = (d * 65025f) - floor(d * 65025f)
            val r = round((e0 - e1 / 255f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            val g = round((e1 - e2 / 255f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            val b = round(e2.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            return intArrayOf(r, g, b)
        }

        internal fun unpackDepthRgb(r: Int, g: Int, b: Int): Float =
            (r / 255f) + (g / 255f) / 255f + (b / 255f) / 65025f
    }
}

/**
 * Progressive EGLConfigChooser honoring [preferredSamples] (0 = off, 2 = 2x MSAA, 4 = 4x MSAA)
 * with graceful downward fallback on GPUs or emulators without multisampling or 24-bit depth buffers.
 */
internal class MsaaEglConfigChooser(
    private val preferredSamples: Int = 4
) : GLSurfaceView.EGLConfigChooser {

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val candidates = buildCandidateSpecs(preferredSamples)
        val numConfig = IntArray(1)
        val configs = arrayOfNulls<EGLConfig>(1)
        for (spec in candidates) {
            if (egl.eglChooseConfig(display, spec, configs, 1, numConfig) && numConfig[0] > 0 && configs[0] != null) {
                return configs[0]!!
            }
        }
        throw IllegalStateException("No matching OpenGL ES 2.0 EGLConfig found")
    }

    companion object {
        internal fun buildCandidateSpecs(preferredSamples: Int): Array<IntArray> {
            val msaa4 = intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 4, EGL10.EGL_NONE
            )
            val msaa2 = intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 2, EGL10.EGL_NONE
            )
            val noMsaa24 = intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE
            )
            val noMsaa16 = intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE
            )
            val minimal = intArrayOf(
                EGL10.EGL_RED_SIZE, 5, EGL10.EGL_GREEN_SIZE, 6, EGL10.EGL_BLUE_SIZE, 5,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE
            )
            return when {
                preferredSamples >= 4 -> arrayOf(msaa4, msaa2, noMsaa24, noMsaa16, minimal)
                preferredSamples >= 2 -> arrayOf(msaa2, noMsaa24, noMsaa16, minimal)
                else -> arrayOf(noMsaa24, noMsaa16, minimal)
            }
        }
    }
}

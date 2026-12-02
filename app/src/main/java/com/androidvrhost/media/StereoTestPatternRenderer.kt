package com.androidvrhost.media

import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Minimal packed-stereo test chart renderer for the MediaCodec input Surface.
 * The left and right halves deliberately use different patterns and colors so
 * the end-to-end stereo transport can be checked before a real scene renderer.
 */
class StereoTestPatternRenderer(
    private val target: Surface,
    private val width: Int,
    private val height: Int,
    private val onError: (String) -> Unit = {}
) {
    @Volatile private var running = false
    private var worker: Thread? = null

    fun start() {
        check(!running) { "Test renderer already running" }
        require(width > 0 && height > 0 && width % 2 == 0)
        running = true
        worker = Thread({ renderLoop() }, "AndroidVR-Stereo-Test-Renderer")
            .apply { isDaemon = true; start() }
    }

    private fun renderLoop() {
        var display = EGL14.EGL_NO_DISPLAY
        var eglContext = EGL14.EGL_NO_CONTEXT
        var eglSurface = EGL14.EGL_NO_SURFACE
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(display != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL display" }
            val versions = IntArray(2)
            check(EGL14.eglInitialize(display, versions, 0, versions, 1)) {
                "Unable to initialize EGL"
            }

            val configAttributes = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val configCount = IntArray(1)
            check(EGL14.eglChooseConfig(
                display, configAttributes, 0, configs, 0, configs.size, configCount, 0
            ) && configCount[0] > 0) { "No recordable EGL config found" }
            val config = checkNotNull(configs[0])

            eglContext = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            check(eglContext != EGL14.EGL_NO_CONTEXT) { "Unable to create GLES context" }
            eglSurface = EGL14.eglCreateWindowSurface(
                display, config, target, intArrayOf(EGL14.EGL_NONE), 0
            )
            check(eglSurface != EGL14.EGL_NO_SURFACE) { "Unable to create encoder EGL surface" }
            check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) {
                "Unable to make encoder EGL context current"
            }

            val program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            val positionLocation = GLES20.glGetAttribLocation(program, "aPosition")
            val timeLocation = GLES20.glGetUniformLocation(program, "uTime")
            val resolutionLocation = GLES20.glGetUniformLocation(program, "uResolution")
            val vertices: FloatBuffer = ByteBuffer.allocateDirect(6 * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                    put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
                    position(0)
                }

            GLES20.glViewport(0, 0, width, height)
            GLES20.glUseProgram(program)
            GLES20.glEnableVertexAttribArray(positionLocation)
            GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, vertices)
            GLES20.glUniform2f(resolutionLocation, width.toFloat(), height.toFloat())

            val startNs = System.nanoTime()
            while (running) {
                val elapsed = (System.nanoTime() - startNs) / 1_000_000_000f
                GLES20.glUniform1f(timeLocation, elapsed)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
                EGLExt.eglPresentationTimeANDROID(display, eglSurface, System.nanoTime())
                check(EGL14.eglSwapBuffers(display, eglSurface)) { "Encoder surface swap failed" }
                try { Thread.sleep(16) } catch (_: InterruptedException) {
                    if (!running) break
                }
            }
            GLES20.glDisableVertexAttribArray(positionLocation)
            GLES20.glDeleteProgram(program)
        } catch (error: Exception) {
            running = false
            onError(error.message ?: error.javaClass.simpleName)
        } finally {
            if (display != EGL14.EGL_NO_DISPLAY) {
                try { EGL14.eglMakeCurrent(
                    display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                ) } catch (_: Exception) {}
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    try { EGL14.eglDestroySurface(display, eglSurface) } catch (_: Exception) {}
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    try { EGL14.eglDestroyContext(display, eglContext) } catch (_: Exception) {}
                }
                try { EGL14.eglTerminate(display) } catch (_: Exception) {}
            }
        }
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "GLES program link failed: " + GLES20.glGetProgramInfoLog(program)
        }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "GLES shader compile failed: " + GLES20.glGetShaderInfoLog(shader)
        }
        return shader
    }

    fun stop() {
        running = false
        worker?.interrupt()
        try { worker?.join(1_000) } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        worker = null
    }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
        private val VERTEX_SHADER = """
            attribute vec2 aPosition;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """.trimIndent()
        private val FRAGMENT_SHADER = """
            precision mediump float;
            uniform float uTime;
            uniform vec2 uResolution;
            void main() {
                float halfWidth = uResolution.x * 0.5;
                float isRight = step(halfWidth, gl_FragCoord.x);
                vec2 uv = vec2(mod(gl_FragCoord.x, halfWidth) / halfWidth,
                               gl_FragCoord.y / uResolution.y);
                vec3 leftColor = vec3(0.05 + uv.x * 0.15, 0.18 + uv.y * 0.55, 0.88);
                vec3 rightColor = vec3(0.88, 0.12 + uv.y * 0.45, 0.04 + uv.x * 0.18);
                float gridX = step(0.965, fract(uv.x * 12.0));
                float gridY = step(0.97, fract(uv.y * 8.0));
                float grid = max(gridX, gridY) * 0.35;
                float markerX = fract(uTime * 0.17);
                float marker = 1.0 - step(0.035, distance(uv, vec2(markerX, 0.5)));
                vec3 color = mix(leftColor, rightColor, isRight);
                color = mix(color, vec3(1.0), max(grid, marker));
                gl_FragColor = vec4(color, 1.0);
            }
        """.trimIndent()
    }
}

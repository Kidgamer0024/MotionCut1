package com.example.engine.gpu

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView
import android.os.Looper
import android.view.Choreographer
import android.view.TextureView
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import javax.microedition.khronos.opengles.GL10

/**
 * Hardware-composited TextureView backed by an EGL10 OpenGL ES 2.0 render thread.
 * Supports on-demand renders (paused/scrubbing) and hardware VSync Choreographer pacing
 * during active playback so GL frames never wait on Compose Main-Thread recompositions.
 */
class GLTextureView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    private var renderer: GLSurfaceView.Renderer? = null
    private var glThread: GLThread? = null

    @Volatile
    private var continuousRender = false
    private var vsyncScheduled = false

    private val vsyncCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!continuousRender || !isAvailable || glThread == null) {
                vsyncScheduled = false
                return
            }
            glThread?.requestRender()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun setRenderer(renderer: GLSurfaceView.Renderer) {
        this.renderer = renderer
        val existingSurface = surfaceTexture
        if (existingSurface != null && isAvailable && glThread == null) {
            startThread(existingSurface, width, height)
        }
    }

    fun setContinuousRender(enabled: Boolean) {
        if (continuousRender == enabled) return
        continuousRender = enabled
        val updateSchedule = Runnable {
            runCatching {
                val choreographer = Choreographer.getInstance()
                if (enabled && isAvailable && glThread != null) {
                    if (!vsyncScheduled) {
                        vsyncScheduled = true
                        choreographer.postFrameCallback(vsyncCallback)
                    }
                } else {
                    vsyncScheduled = false
                    choreographer.removeFrameCallback(vsyncCallback)
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            updateSchedule.run()
        } else {
            post(updateSchedule)
        }
    }

    fun requestRender() {
        glThread?.requestRender()
    }

    fun requestRenderIfIdle() {
        if (!continuousRender) {
            glThread?.requestRender()
        }
    }

    fun queueEvent(runnable: Runnable) {
        glThread?.queueEvent(runnable)
    }

    fun shutdown() {
        setContinuousRender(false)
        glThread?.requestExitAndWait()
        glThread = null
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (renderer != null) {
            startThread(surface, width, height)
            if (continuousRender) {
                post {
                    runCatching {
                        if (continuousRender && !vsyncScheduled && glThread != null) {
                            vsyncScheduled = true
                            Choreographer.getInstance().postFrameCallback(vsyncCallback)
                        }
                    }
                }
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        glThread?.onResize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        setContinuousRender(false)
        glThread?.requestExitAndWait()
        glThread = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onDetachedFromWindow() {
        shutdown()
        super.onDetachedFromWindow()
    }

    private fun startThread(surface: SurfaceTexture, width: Int, height: Int) {
        val activeRenderer = renderer ?: return
        glThread?.requestExitAndWait()
        glThread = GLThread(surface, activeRenderer, width.coerceAtLeast(1), height.coerceAtLeast(1)).apply {
            start()
        }
    }

    private class GLThread(
        private val surfaceTexture: SurfaceTexture,
        private val renderer: GLSurfaceView.Renderer,
        initialWidth: Int,
        initialHeight: Int
    ) : Thread("NovaCut-GLThread") {

        private val lock = Object()
        private val eventQueue = ConcurrentLinkedQueue<Runnable>()

        private var width = initialWidth
        private var height = initialHeight
        private var sizeChanged = true
        private var renderRequested = true
        private var shouldExit = false
        private var exited = false

        fun requestRender() {
            synchronized(lock) {
                renderRequested = true
                lock.notifyAll()
            }
        }

        fun onResize(w: Int, h: Int) {
            synchronized(lock) {
                width = w.coerceAtLeast(1)
                height = h.coerceAtLeast(1)
                sizeChanged = true
                renderRequested = true
                lock.notifyAll()
            }
        }

        fun queueEvent(r: Runnable) {
            eventQueue.add(r)
            synchronized(lock) {
                lock.notifyAll()
            }
        }

        fun requestExitAndWait() {
            synchronized(lock) {
                shouldExit = true
                lock.notifyAll()
                while (!exited) {
                    try {
                        lock.wait(500L)
                    } catch (_: InterruptedException) {
                        currentThread().interrupt()
                        break
                    }
                }
            }
        }

        override fun run() {
            val egl = EGLContext.getEGL() as EGL10
            var display: EGLDisplay = EGL10.EGL_NO_DISPLAY
            var context: EGLContext = EGL10.EGL_NO_CONTEXT
            var surface: EGLSurface = EGL10.EGL_NO_SURFACE
            var chosenConfig: EGLConfig? = null

            try {
                display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
                if (display == EGL10.EGL_NO_DISPLAY) return
                val version = IntArray(2)
                if (!egl.eglInitialize(display, version)) return

                val configSpec = intArrayOf(
                    EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 0,
                    EGL10.EGL_STENCIL_SIZE, 0,
                    EGL10.EGL_NONE
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfigs = IntArray(1)
                if (!egl.eglChooseConfig(display, configSpec, configs, 1, numConfigs) || numConfigs[0] <= 0) {
                    return
                }
                chosenConfig = configs[0] ?: return

                val attribList = intArrayOf(0x3098, 2, EGL10.EGL_NONE) // EGL_CONTEXT_CLIENT_VERSION = 2
                context = egl.eglCreateContext(display, chosenConfig, EGL10.EGL_NO_CONTEXT, attribList)
                if (context == EGL10.EGL_NO_CONTEXT) return

                surface = egl.eglCreateWindowSurface(display, chosenConfig, surfaceTexture, null)
                if (surface == EGL10.EGL_NO_SURFACE) return

                if (!egl.eglMakeCurrent(display, surface, surface, context)) return

                val gl = context.gl as? GL10
                renderer.onSurfaceCreated(gl, chosenConfig)

                while (true) {
                    var drawW = 0
                    var drawH = 0
                    var resizeNeeded = false
                    var shouldDraw = false

                    while (true) {
                        val event = eventQueue.poll()
                        if (event != null) {
                            event.run()
                            continue
                        }
                        synchronized(lock) {
                            if (shouldExit) return
                            if (renderRequested || sizeChanged) {
                                drawW = width
                                drawH = height
                                resizeNeeded = sizeChanged
                                sizeChanged = false
                                renderRequested = false
                                shouldDraw = true
                            }
                            if (!shouldDraw) {
                                try {
                                    lock.wait()
                                } catch (_: InterruptedException) {
                                    shouldExit = true
                                    return
                                }
                            }
                        }
                        if (shouldDraw) break
                    }

                    if (resizeNeeded) {
                        renderer.onSurfaceChanged(gl, drawW, drawH)
                    }
                    renderer.onDrawFrame(gl)
                    egl.eglSwapBuffers(display, surface)
                }
            } finally {
                val gpuRenderer = renderer as? GpuTimelineRenderer
                if (gpuRenderer != null && display != EGL10.EGL_NO_DISPLAY && context != EGL10.EGL_NO_CONTEXT && surface != EGL10.EGL_NO_SURFACE) {
                    try {
                        egl.eglMakeCurrent(display, surface, surface, context)
                        gpuRenderer.releaseOnGlThread()
                    } catch (_: Throwable) {
                    }
                }
                while (true) {
                    val event = eventQueue.poll() ?: break
                    try {
                        event.run()
                    } catch (_: Throwable) {
                    }
                }
                if (display != EGL10.EGL_NO_DISPLAY) {
                    egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                    if (surface != EGL10.EGL_NO_SURFACE) egl.eglDestroySurface(display, surface)
                    if (context != EGL10.EGL_NO_CONTEXT) egl.eglDestroyContext(display, context)
                    egl.eglTerminate(display)
                }
                synchronized(lock) {
                    exited = true
                    lock.notifyAll()
                }
            }
        }
    }
}

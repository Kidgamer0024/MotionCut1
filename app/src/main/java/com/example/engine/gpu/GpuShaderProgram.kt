package com.example.engine.gpu

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * OpenGL ES 2.0 Shader Program for hardware-accelerated timeline compositing:
 * - GPU vertex matrix transform (pivot-anchored rotation, scale, translation, camera rig)
 * - GPU fragment color grading (exposure, contrast, saturation, temperature/tint, lift/gain)
 * - GPU fragment procedural Light synthesis (Point, Spotlight, Sunbeam, Light Leak, Ambient)
 * - Supports both GL_TEXTURE_2D (cached bitmaps/proxies) and GL_TEXTURE_EXTERNAL_OES (MediaCodec SurfaceTexture)
 */
class GpuShaderProgram(
    private val useExternalOes: Boolean = false
) {
    var programId: Int = 0
        private set

    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uMvpMatrixLoc = -1
    private var uTexMatrixLoc = -1
    private var uTextureLoc = -1
    private var uSolidColorLoc = -1
    private var uUseTextureLoc = -1
    private var uOpacityLoc = -1
    private var uWipeProgressLoc = -1
    private var uExposureScaleLoc = -1
    private var uContrastLoc = -1
    private var uSaturationLoc = -1
    private var uColorOffsetLoc = -1
    private var uChannelScaleLoc = -1
    private var uIsLightLoc = -1
    private var uLightTypeLoc = -1
    private var uLightParamsLoc = -1

    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_VERTICES)
            position(0)
        }

    fun compile(): Boolean {
        if (programId != 0) return true
        val fragSrc = if (useExternalOes) FRAGMENT_SHADER_OES else FRAGMENT_SHADER_2D
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        if (vs == 0) return false
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return false
        }

        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return false
        }

        programId = prog
        aPositionLoc = GLES20.glGetAttribLocation(prog, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(prog, "aTexCoord")
        uMvpMatrixLoc = GLES20.glGetUniformLocation(prog, "uMvpMatrix")
        uTexMatrixLoc = GLES20.glGetUniformLocation(prog, "uTexMatrix")
        uTextureLoc = GLES20.glGetUniformLocation(prog, "uTexture")
        uSolidColorLoc = GLES20.glGetUniformLocation(prog, "uSolidColor")
        uUseTextureLoc = GLES20.glGetUniformLocation(prog, "uUseTexture")
        uOpacityLoc = GLES20.glGetUniformLocation(prog, "uOpacity")
        uWipeProgressLoc = GLES20.glGetUniformLocation(prog, "uWipeProgress")
        uExposureScaleLoc = GLES20.glGetUniformLocation(prog, "uExposureScale")
        uContrastLoc = GLES20.glGetUniformLocation(prog, "uContrast")
        uSaturationLoc = GLES20.glGetUniformLocation(prog, "uSaturation")
        uColorOffsetLoc = GLES20.glGetUniformLocation(prog, "uColorOffset")
        uChannelScaleLoc = GLES20.glGetUniformLocation(prog, "uChannelScale")
        uIsLightLoc = GLES20.glGetUniformLocation(prog, "uIsLight")
        uLightTypeLoc = GLES20.glGetUniformLocation(prog, "uLightType")
        uLightParamsLoc = GLES20.glGetUniformLocation(prog, "uLightParams")
        return true
    }

    fun drawQuad(
        mvpMatrix: FloatArray,
        textureId: Int,
        solidColorRgba: FloatArray,
        useTexture: Boolean,
        opacity: Float,
        wipeProgress: Float,
        colorMatrixValues: FloatArray,
        saturation: Float,
        texMatrix: FloatArray = IDENTITY_MATRIX,
        isLight: Boolean = false,
        lightTypeIndex: Int = 0,
        lightIntensity: Float = 1f,
        lightFeather: Float = 0.65f,
        lightAngleRad: Float = 0f,
        lightConeHalfRad: Float = 0.5f
    ) {
        if (programId == 0 && !compile()) return
        GLES20.glUseProgram(programId)

        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        vertexBuffer.position(2)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        GLES20.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        if (uTexMatrixLoc >= 0) {
            GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
        }
        GLES20.glUniform4fv(uSolidColorLoc, 1, solidColorRgba, 0)
        GLES20.glUniform1f(uUseTextureLoc, if (useTexture && textureId != 0) 1f else 0f)
        GLES20.glUniform1f(uOpacityLoc, opacity.coerceIn(0f, 1f))
        GLES20.glUniform1f(uWipeProgressLoc, wipeProgress.coerceIn(0.01f, 1f))

        // Extract RGB diagonal scales & normalized offsets from the 4x5 ColorMatrix
        val rScale = colorMatrixValues.getOrElse(0) { 1f }
        val gScale = colorMatrixValues.getOrElse(6) { 1f }
        val bScale = colorMatrixValues.getOrElse(12) { 1f }
        val rOff = colorMatrixValues.getOrElse(4) { 0f } / 255f
        val gOff = colorMatrixValues.getOrElse(9) { 0f } / 255f
        val bOff = colorMatrixValues.getOrElse(14) { 0f } / 255f

        GLES20.glUniform1f(uExposureScaleLoc, 1f)
        GLES20.glUniform1f(uContrastLoc, 1f)
        GLES20.glUniform1f(uSaturationLoc, saturation.coerceIn(0f, 2.5f))
        GLES20.glUniform3f(uChannelScaleLoc, rScale, gScale, bScale)
        GLES20.glUniform3f(uColorOffsetLoc, rOff, gOff, bOff)

        GLES20.glUniform1f(uIsLightLoc, if (isLight) 1f else 0f)
        GLES20.glUniform1i(uLightTypeLoc, lightTypeIndex)
        GLES20.glUniform4f(uLightParamsLoc, lightIntensity, lightFeather, lightAngleRad, lightConeHalfRad)

        if (useTexture && textureId != 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            val target = if (useExternalOes) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES20.GL_TEXTURE_2D
            GLES20.glBindTexture(target, textureId)
            GLES20.glUniform1i(uTextureLoc, 0)
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
    }

    fun release() {
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val TAG = "GpuShaderProgram"

        val IDENTITY_MATRIX = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )

        // x, y, u, v
        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )

        private const val VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uMvpMatrix;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
                gl_Position = uMvpMatrix * vec4(aPosition, 0.0, 1.0);
            }
        """

        private fun buildFragmentShader(header: String, samplerType: String): String = """
            $header
            precision mediump float;
            varying vec2 vTexCoord;
            uniform $samplerType uTexture;
            uniform vec4 uSolidColor;
            uniform float uUseTexture;
            uniform float uOpacity;
            uniform float uWipeProgress;
            uniform float uExposureScale;
            uniform float uContrast;
            uniform float uSaturation;
            uniform vec3 uChannelScale;
            uniform vec3 uColorOffset;
            uniform float uIsLight;
            uniform int uLightType;
            uniform vec4 uLightParams;

            void main() {
                if (vTexCoord.x > uWipeProgress) {
                    discard;
                }

                if (uIsLight > 0.5) {
                    vec2 p = vTexCoord * 2.0 - 1.0;
                    float intensity = uLightParams.x;
                    float feather = clamp(uLightParams.y, 0.1, 0.95);
                    float angle = uLightParams.z;
                    float coneHalf = max(uLightParams.w, 0.12);
                    float falloff = 0.0;

                    if (uLightType == 0) {
                        // POINT radial glow
                        float d = length(p);
                        falloff = smoothstep(1.0, 1.0 - feather, d);
                    } else if (uLightType == 1) {
                        // SPOTLIGHT directional cone
                        float c = cos(angle);
                        float s = sin(angle);
                        vec2 rp = vec2(p.x * c + p.y * s, -p.x * s + p.y * c);
                        float dist = length(rp);
                        float angDiff = abs(atan(rp.y, max(rp.x, 0.001)));
                        float coneMask = smoothstep(coneHalf, coneHalf * (1.0 - feather * 0.65), angDiff);
                        float radialMask = smoothstep(1.1, 0.05, dist) * step(-0.02, rp.x);
                        falloff = coneMask * radialMask;
                    } else if (uLightType == 2) {
                        // SUNBEAM parallel volumetric rays
                        float c = cos(angle);
                        float s = sin(angle);
                        vec2 rp = vec2(p.x * c + p.y * s, -p.x * s + p.y * c);
                        float bands = 0.5 + 0.5 * cos(rp.y * 14.0);
                        float sweep = smoothstep(1.0, -0.4, rp.x) * smoothstep(1.0, 0.2, abs(rp.y));
                        falloff = bands * sweep * 0.85;
                    } else if (uLightType == 3) {
                        // LIGHT_LEAK warm corner flare
                        float d1 = length(p - vec2(-0.38, -0.30));
                        falloff = smoothstep(1.05, 0.0, d1);
                    } else {
                        // AMBIENT atmospheric wash
                        float d2 = length(p);
                        falloff = smoothstep(1.25, 0.0, d2) * 0.55;
                    }

                    float a = clamp(falloff * intensity * uOpacity, 0.0, 1.0);
                    vec3 glowRgb = mix(uSolidColor.rgb, vec3(1.0), falloff * 0.45);
                    gl_FragColor = vec4(glowRgb * a, a);
                    return;
                }

                vec4 base = (uUseTexture > 0.5) ? texture2D(uTexture, vTexCoord) : uSolidColor;
                vec3 rgb = (uUseTexture > 0.5 && base.a > 0.001) ? (base.rgb / base.a) : base.rgb;
                rgb = rgb * uExposureScale;
                rgb = (rgb - 0.5) * uContrast + 0.5;
                rgb = clamp(rgb * uChannelScale + uColorOffset, 0.0, 1.0);
                float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
                rgb = clamp(mix(vec3(luma), rgb, uSaturation), 0.0, 1.0);
                float outAlpha = clamp(base.a * uOpacity, 0.0, 1.0);
                gl_FragColor = vec4(rgb * outAlpha, outAlpha);
            }
        """

        private val FRAGMENT_SHADER_2D = buildFragmentShader("", "sampler2D")
        private val FRAGMENT_SHADER_OES = buildFragmentShader(
            "#extension GL_OES_EGL_image_external : require",
            "samplerExternalOES"
        )
    }
}

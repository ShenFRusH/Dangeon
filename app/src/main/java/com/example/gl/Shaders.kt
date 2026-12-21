package com.example.gl

import android.graphics.Color
import android.opengl.GLES20
import android.opengl.Matrix

/**
 * OpenGL ES 2.0 Cook-Torrance GGX PBR shader with:
 * - Screen-space cotangent-frame tangent-space normal mapping (`GL_OES_standard_derivatives`)
 * - Packed ORM maps (R = AO, G = Roughness, B = Metallic) with rust/brass/gap profiles
 * - Procedural dark-medieval dungeon IBL reflections
 * - World-space macro noise & dampness breakup on stone surfaces
 * - 3x3 PCF soft real-time directional shadow mapping (24-bit RGB packed depth)
 * - Linear-space lighting with ACES filmic tone mapping and radial fog-of-war
 *
 * Also manages an indexed material registry keyed by albedo texture ID and transparently
 * redirects `draw(...)` calls to `activeShadowProgram` during the shadow-map depth pass.
 */
class LitProgram {
    val programId: Int
    val aPos: Int
    val aNormal: Int
    val aUv: Int
    val aColor: Int

    val uMvp: Int
    val uModel: Int
    val uLightSpace: Int
    val uTex: Int
    val uNormalMap: Int
    val uOrmMap: Int
    val uShadowMap: Int
    val uTint: Int
    val uAmbient: Int
    val uFogColor: Int
    val uCameraPos: Int
    val uHeroPos: Int
    val uKeyLightDir: Int
    val uLightPos: Int
    val uLightColor: Int
    val uLightRadius: Int
    val uLightCount: Int
    val uLightShaderOpt: Int
    val uNormalMapsEnabled: Int
    val uSpecStrength: Int
    val uHitFlash: Int
    val uFogStart: Int
    val uFogEnd: Int
    val uNormalScale: Int
    val uUseOrmMap: Int
    val uMacroNoise: Int
    val uShadowStrength: Int
    val uShadowTexelSize: Int
    val uAlphaCutoff: Int
    val uMoonIntensity: Int
    val uExposure: Int
    val uMinBrightness: Int
    val uOpacity: Int
    val uBayer: Int
    val uCutTarget: Int
    val uCutDir: Int
    val uFloorY: Int
    val uFloorBand: Int
    val uBehindMargin: Int
    val uRInner: Int
    val uROuter: Int
    val uRoofHide: Int
    val uCutMode: Int
    val uCutDebugZone: Int
    val uObjFogDensity: Int
    val uObjFogFactor: Int
    val uFogGroundHeight: Int
    val uHeroClearRadius: Int
    val uObjFogTint: Int

    private var lastCutMode = -1
    private var lastRoofHide = Float.NaN
    private var activeObjFogDensity = 0f
    private var lastObjFogDensity = Float.NaN

    private val defaultFlatNormalId: Int
    private val defaultOrmId: Int

    private var normalMapIds = IntArray(64)
    private var ormMapIds = IntArray(64)
    private var normalScales = FloatArray(64)
    private var useOrm = BooleanArray(64)
    private var useMacro = BooleanArray(64)
    private var lastBoundAlbedo = -1

    private val scratchMvp = FloatArray(16)

    /** When non-null, `draw(...)` writes clip-space depth into the active shadow pass instead of lit shading. */
    var activeShadowProgram: ShadowProgram? = null
    var drawCalls: Int = 0
        private set
    var triangleCount: Int = 0
        private set
    var shadowDrawCalls: Int = 0
        private set
    var shadowTriangleCount: Int = 0
        private set

    fun resetDrawCalls() {
        drawCalls = 0
        triangleCount = 0
        shadowDrawCalls = 0
        shadowTriangleCount = 0
    }

    init {
        val vs = compileGlShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileGlShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        programId = linkGlProgram(vs, fs)

        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        aNormal = GLES20.glGetAttribLocation(programId, "aNormal")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
        aColor = GLES20.glGetAttribLocation(programId, "aColor")

        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uModel = GLES20.glGetUniformLocation(programId, "uModel")
        uLightSpace = GLES20.glGetUniformLocation(programId, "uLightSpace")
        uTex = GLES20.glGetUniformLocation(programId, "uTex")
        uNormalMap = GLES20.glGetUniformLocation(programId, "uNormalMap")
        uOrmMap = GLES20.glGetUniformLocation(programId, "uOrmMap")
        uShadowMap = GLES20.glGetUniformLocation(programId, "uShadowMap")
        uTint = GLES20.glGetUniformLocation(programId, "uTint")
        uAmbient = GLES20.glGetUniformLocation(programId, "uAmbient")
        uFogColor = GLES20.glGetUniformLocation(programId, "uFogColor")
        uCameraPos = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uHeroPos = GLES20.glGetUniformLocation(programId, "uHeroPos")
        uKeyLightDir = GLES20.glGetUniformLocation(programId, "uKeyLightDir")
        uLightPos = GLES20.glGetUniformLocation(programId, "uLightPos")
        uLightColor = GLES20.glGetUniformLocation(programId, "uLightColor")
        uLightRadius = GLES20.glGetUniformLocation(programId, "uLightRadius")
        uLightCount = GLES20.glGetUniformLocation(programId, "uLightCount")
        uLightShaderOpt = GLES20.glGetUniformLocation(programId, "uLightShaderOpt")
        uNormalMapsEnabled = GLES20.glGetUniformLocation(programId, "uNormalMapsEnabled")
        uSpecStrength = GLES20.glGetUniformLocation(programId, "uSpecStrength")
        uHitFlash = GLES20.glGetUniformLocation(programId, "uHitFlash")
        uFogStart = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEnd = GLES20.glGetUniformLocation(programId, "uFogEnd")
        uNormalScale = GLES20.glGetUniformLocation(programId, "uNormalScale")
        uUseOrmMap = GLES20.glGetUniformLocation(programId, "uUseOrmMap")
        uMacroNoise = GLES20.glGetUniformLocation(programId, "uMacroNoise")
        uShadowStrength = GLES20.glGetUniformLocation(programId, "uShadowStrength")
        uShadowTexelSize = GLES20.glGetUniformLocation(programId, "uShadowTexelSize")
        uAlphaCutoff = GLES20.glGetUniformLocation(programId, "uAlphaCutoff")
        uMoonIntensity = GLES20.glGetUniformLocation(programId, "uMoonIntensity")
        uExposure = GLES20.glGetUniformLocation(programId, "uExposure")
        uMinBrightness = GLES20.glGetUniformLocation(programId, "uMinBrightness")
        uOpacity = GLES20.glGetUniformLocation(programId, "uOpacity")
        uBayer = GLES20.glGetUniformLocation(programId, "uBayer")
        uCutTarget = GLES20.glGetUniformLocation(programId, "uCutTarget")
        uCutDir = GLES20.glGetUniformLocation(programId, "uCutDir")
        uFloorY = GLES20.glGetUniformLocation(programId, "uFloorY")
        uFloorBand = GLES20.glGetUniformLocation(programId, "uFloorBand")
        uBehindMargin = GLES20.glGetUniformLocation(programId, "uBehindMargin")
        uRInner = GLES20.glGetUniformLocation(programId, "uRInner")
        uROuter = GLES20.glGetUniformLocation(programId, "uROuter")
        uRoofHide = GLES20.glGetUniformLocation(programId, "uRoofHide")
        uCutMode = GLES20.glGetUniformLocation(programId, "uCutMode")
        uCutDebugZone = GLES20.glGetUniformLocation(programId, "uCutDebugZone")
        uObjFogDensity = GLES20.glGetUniformLocation(programId, "uObjFogDensity")
        uObjFogFactor = GLES20.glGetUniformLocation(programId, "uObjFogFactor")
        uFogGroundHeight = GLES20.glGetUniformLocation(programId, "uFogGroundHeight")
        uHeroClearRadius = GLES20.glGetUniformLocation(programId, "uHeroClearRadius")
        uObjFogTint = GLES20.glGetUniformLocation(programId, "uObjFogTint")

        defaultFlatNormalId = GlTextureHelper.upload2D(
            GlTextureHelper.createSolidBitmap(1, Color.rgb(128, 128, 255)),
            repeat = true,
            mipmap = false
        )
        defaultOrmId = GlTextureHelper.upload2D(
            GlTextureHelper.createSolidBitmap(1, Color.rgb(255, 200, 0)),
            repeat = true,
            mipmap = false
        )
    }

    /**
     * Associates a paired tangent-space normal map and packed ORM map with `albedoId`.
     * Note that `PbrMapGenerator` already bakes `PbrSurfaceProfile.normalScale` into the normal
     * map, so `normalScale` should normally be `1.0f` (a multiplier on top of the baked map).
     */
    fun registerMaterial(
        albedoId: Int,
        normalId: Int,
        ormId: Int,
        normalScale: Float = 1.0f,
        macroNoise: Boolean = false
    ) {
        if (albedoId <= 0) return
        if (albedoId >= normalMapIds.size) {
            var next = normalMapIds.size
            while (next <= albedoId) next *= 2
            normalMapIds = normalMapIds.copyOf(next)
            ormMapIds = ormMapIds.copyOf(next)
            normalScales = normalScales.copyOf(next)
            useOrm = useOrm.copyOf(next)
            useMacro = useMacro.copyOf(next)
        }
        normalMapIds[albedoId] = normalId
        ormMapIds[albedoId] = ormId
        normalScales[albedoId] = normalScale
        useOrm[albedoId] = ormId != 0
        useMacro[albedoId] = macroNoise
    }

    fun resetFrameState() {
        lastBoundAlbedo = -1
        lastCutMode = 0
        lastRoofHide = 0f
        activeObjFogDensity = 0f
        lastObjFogDensity = 0f
        GLES20.glUniform1f(uCutMode, 0f)
        GLES20.glUniform1f(uRoofHide, 0f)
        GLES20.glUniform1f(uCutDebugZone, 0f)
        GLES20.glUniform1f(uObjFogDensity, 0f)
    }

    fun setObjectFogParams(
        density: Float,
        factor: Float,
        groundHeight: Float,
        heroClearRadius: Float,
        tintR: Float,
        tintG: Float,
        tintB: Float
    ) {
        val safeDensity = density.coerceAtLeast(0f)
        activeObjFogDensity = safeDensity
        lastObjFogDensity = safeDensity
        GLES20.glUniform1f(uObjFogDensity, safeDensity)
        GLES20.glUniform1f(uObjFogFactor, factor.coerceAtLeast(0f))
        GLES20.glUniform1f(uFogGroundHeight, groundHeight.coerceAtLeast(0.05f))
        GLES20.glUniform1f(uHeroClearRadius, heroClearRadius.coerceAtLeast(0f))
        GLES20.glUniform3f(uObjFogTint, tintR, tintG, tintB)
    }

    fun setObjectFogEnabled(enabled: Boolean) {
        val target = if (enabled) activeObjFogDensity else 0f
        if (target != lastObjFogDensity) {
            GLES20.glUniform1f(uObjFogDensity, target)
            lastObjFogDensity = target
        }
    }

    fun setCutParams(
        targetX: Float,
        targetY: Float,
        targetZ: Float,
        dirX: Float,
        dirY: Float,
        dirZ: Float,
        floorY: Float,
        floorBandM: Float,
        behindMarginM: Float,
        rInnerM: Float,
        rOuterM: Float,
        debugZone: Boolean
    ) {
        GLES20.glUniform3f(uCutTarget, targetX, targetY, targetZ)
        GLES20.glUniform3f(uCutDir, dirX, dirY, dirZ)
        GLES20.glUniform1f(uFloorY, floorY)
        GLES20.glUniform1f(uFloorBand, floorBandM.coerceAtLeast(0f))
        GLES20.glUniform1f(uBehindMargin, behindMarginM.coerceAtLeast(0f))
        val safeInner = rInnerM.coerceAtLeast(0f)
        val safeOuter = rOuterM.coerceAtLeast(safeInner + 0.001f)
        GLES20.glUniform1f(uRInner, safeInner)
        GLES20.glUniform1f(uROuter, safeOuter)
        GLES20.glUniform1f(uCutDebugZone, if (debugZone) 1f else 0f)
    }

    /** mode: 0 = off, 1 = LOS cylinder cutaway, 2 = building roof hide + LOS cutaway. */
    fun setCutMode(mode: Int, roofHide: Float = 0f) {
        if (lastCutMode != mode) {
            GLES20.glUniform1f(uCutMode, mode.toFloat())
            lastCutMode = mode
        }
        if (mode == 2 && roofHide != lastRoofHide) {
            GLES20.glUniform1f(uRoofHide, roofHide.coerceIn(0f, 1f))
            lastRoofHide = roofHide
        }
    }

    fun draw(
        mesh: GlMesh,
        modelMatrix: FloatArray,
        vpMatrix: FloatArray,
        texId: Int,
        r: Float,
        g: Float,
        b: Float,
        spec: Float,
        flash: Float,
        alphaCutoff: Float = 0f,
        opacity: Float = 1f
    ) {
        val sp = activeShadowProgram
        if (sp != null) {
            Matrix.multiplyMM(scratchMvp, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(sp.uMvp, 1, false, scratchMvp, 0)
            mesh.drawShadow(sp)
            shadowDrawCalls++
            shadowTriangleCount += mesh.vertexCount / 3
            return
        }

        bindMaterial(texId)

        Matrix.multiplyMM(scratchMvp, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, scratchMvp, 0)
        GLES20.glUniform3f(uTint, r, g, b)
        GLES20.glUniform1f(uSpecStrength, spec)
        GLES20.glUniform1f(uHitFlash, flash)
        GLES20.glUniform1f(uAlphaCutoff, alphaCutoff)
        GLES20.glUniform1f(uOpacity, opacity)
        mesh.drawLit(this)
        drawCalls++
        triangleCount += mesh.vertexCount / 3
    }

    fun drawBatched(
        mesh: BatchedGlMesh,
        modelMatrix: FloatArray,
        vpMatrix: FloatArray,
        texId: Int,
        r: Float = 1f,
        g: Float = 1f,
        b: Float = 1f,
        spec: Float = 0.08f,
        flash: Float = 0f,
        alphaCutoff: Float = 0f,
        opacity: Float = 1f
    ) {
        if (mesh.vertexCount == 0) return
        val sp = activeShadowProgram
        if (sp != null) {
            Matrix.multiplyMM(scratchMvp, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(sp.uMvp, 1, false, scratchMvp, 0)
            mesh.drawShadow(sp)
            shadowDrawCalls++
            shadowTriangleCount += mesh.vertexCount / 3
            return
        }

        bindMaterial(texId)

        Matrix.multiplyMM(scratchMvp, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, scratchMvp, 0)
        GLES20.glUniform3f(uTint, r, g, b)
        GLES20.glUniform1f(uSpecStrength, spec)
        GLES20.glUniform1f(uHitFlash, flash)
        GLES20.glUniform1f(uAlphaCutoff, alphaCutoff)
        GLES20.glUniform1f(uOpacity, opacity)
        mesh.drawLit(this)
        drawCalls++
        triangleCount += mesh.vertexCount / 3
    }

    private fun bindMaterial(texId: Int) {
        if (texId != lastBoundAlbedo) {
            val hasEntry = texId > 0 && texId < normalMapIds.size
            val nId = if (hasEntry && normalMapIds[texId] != 0) normalMapIds[texId] else defaultFlatNormalId
            val oId = if (hasEntry && ormMapIds[texId] != 0) ormMapIds[texId] else defaultOrmId
            val nScale = if (hasEntry) normalScales[texId] else 0f
            val hasOrm = hasEntry && useOrm[texId]
            val macro = hasEntry && useMacro[texId]

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, nId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, oId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

            GLES20.glUniform1f(uNormalScale, nScale)
            GLES20.glUniform1f(uUseOrmMap, if (hasOrm) 1f else 0f)
            GLES20.glUniform1f(uMacroNoise, if (macro) 1f else 0f)
            lastBoundAlbedo = texId
        }
    }

    fun dispose() {
        val ids = intArrayOf(defaultFlatNormalId, defaultOrmId)
        GLES20.glDeleteTextures(ids.size, ids, 0)
        if (programId != 0) GLES20.glDeleteProgram(programId)
    }

    companion object {
        const val MAX_LIGHTS = 8
        private const val VERTEX_SRC = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            attribute vec3 aColor;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            uniform mat4 uLightSpace;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUv;
            varying vec3 vColor;
            varying vec4 vLightSpacePos;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vec3 wn = (uModel * vec4(aNormal, 0.0)).xyz;
                float wnLen = max(length(wn), 0.0001);
                vNormal = wn / wnLen;
                vUv = aUv;
                vColor = aColor;
                vLightSpacePos = uLightSpace * wp;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        // `#extension` must appear before any precision qualifier or declaration in GLSL ES 1.00.
        private const val FRAGMENT_SRC = "#extension GL_OES_standard_derivatives : enable\n" +
            """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

const float PI = 3.14159265;

uniform sampler2D uTex;
uniform sampler2D uNormalMap;
uniform sampler2D uOrmMap;
uniform sampler2D uShadowMap;

uniform vec3 uTint;
uniform vec3 uAmbient;
uniform vec3 uFogColor;
uniform vec3 uCameraPos;
uniform vec3 uHeroPos;
uniform vec3 uKeyLightDir;
uniform vec3 uLightPos[8];
uniform vec3 uLightColor[8];
uniform float uLightRadius[8];
uniform int uLightCount;
uniform float uLightShaderOpt;
uniform float uNormalMapsEnabled;
uniform float uSpecStrength;
uniform float uHitFlash;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uNormalScale;
uniform float uUseOrmMap;
uniform float uMacroNoise;
uniform float uShadowStrength;
uniform float uShadowTexelSize;
uniform float uAlphaCutoff;
uniform float uMoonIntensity;
uniform float uExposure;
uniform float uMinBrightness;
uniform float uOpacity;
uniform sampler2D uBayer;
uniform vec3 uCutTarget;
uniform vec3 uCutDir;
uniform float uFloorY;
uniform float uFloorBand;
uniform float uBehindMargin;
uniform float uRInner;
uniform float uROuter;
uniform float uRoofHide;
uniform float uCutMode;
uniform float uCutDebugZone;
uniform float uObjFogDensity;
uniform float uObjFogFactor;
uniform float uFogGroundHeight;
uniform float uHeroClearRadius;
uniform vec3 uObjFogTint;

varying vec3 vWorldPos;
varying vec3 vNormal;
varying vec2 vUv;
varying vec3 vColor;
varying vec4 vLightSpacePos;

float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

vec3 perturbNormal(vec3 N, vec3 p, vec2 uv, vec3 mapN) {
#ifdef GL_OES_standard_derivatives
    vec3 dp1 = dFdx(p);
    vec3 dp2 = dFdy(p);
    vec2 duv1 = dFdx(uv);
    vec2 duv2 = dFdy(uv);
    vec3 dp2perp = cross(dp2, N);
    vec3 dp1perp = cross(N, dp1);
    vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
    vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
    float invmax = inversesqrt(max(max(dot(T, T), dot(B, B)), 0.0000001));
    mat3 TBN = mat3(T * invmax, B * invmax, N);
    vec3 pn = TBN * mapN;
    return pn / max(length(pn), 0.0001);
#else
    return N;
#endif
}

float distributionGGX(float ndh, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float denom = ndh * ndh * (a2 - 1.0) + 1.0;
    return a2 / max(PI * denom * denom, 0.00001);
}

float geometrySchlickGGX(float ndv, float k) {
    return ndv / max(ndv * (1.0 - k) + k, 0.00001);
}

float geometrySmith(float ndv, float ndl, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) / 8.0;
    return geometrySchlickGGX(ndv, k) * geometrySchlickGGX(ndl, k);
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    float u = clamp(1.0 - cosTheta, 0.0, 1.0);
    float u2 = u * u;
    return F0 + (1.0 - F0) * (u2 * u2 * u);
}

vec3 fresnelSchlickRoughness(float cosTheta, vec3 F0, float roughness) {
    float u = clamp(1.0 - cosTheta, 0.0, 1.0);
    float u2 = u * u;
    return F0 + (max(vec3(1.0 - roughness), F0) - F0) * (u2 * u2 * u);
}

float unpackDepth(vec3 rgb) {
    return dot(rgb, vec3(1.0, 1.0 / 255.0, 1.0 / 65025.0));
}

float sampleShadow(float ndlKey) {
    if (uShadowStrength <= 0.001) return 1.0;
    vec3 proj = vLightSpacePos.xyz / max(vLightSpacePos.w, 0.0001) * 0.5 + 0.5;
    if (proj.z >= 0.998 || proj.z <= 0.001) return 1.0;
    vec2 edgeD = abs(proj.xy - vec2(0.5)) * 2.0;
    float edge = max(edgeD.x, edgeD.y);
    if (edge >= 1.0) return 1.0;

    float bias = max(0.0052 * (1.0 - ndlKey), 0.0018);
    float current = proj.z - bias;
    float litSum = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 off = vec2(float(x), float(y)) * uShadowTexelSize;
            float closest = unpackDepth(texture2D(uShadowMap, proj.xy + off).rgb);
            litSum += (current <= closest) ? 1.0 : 0.0;
        }
    }
    float pcf = litSum / 9.0;
    float fade = 1.0 - smoothstep(0.80, 0.98, edge);
    float shadow = mix(1.0 - uShadowStrength, 1.0, pcf);
    return mix(1.0, shadow, fade);
}

vec3 sampleDungeonEnv(vec3 R, float roughness, vec3 ambLin) {
    float up = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 floorCol = ambLin * vec3(0.70, 0.52, 0.38) + vec3(0.025, 0.015, 0.009);
    vec3 horizCol = ambLin * vec3(1.18, 0.94, 0.72) + vec3(0.055, 0.036, 0.022);
    vec3 vaultCol = ambLin * vec3(0.92, 1.06, 1.32) + vec3(0.032, 0.044, 0.068);
    vec3 env = mix(floorCol, horizCol, smoothstep(0.0, 0.52, up));
    env = mix(env, vaultCol, smoothstep(0.48, 1.0, up));
    // Soft broad warm glaze on grazing reflections so forged steel & brass read cleanly
    float band = pow(max(1.0 - abs(R.y), 0.0001), mix(6.0, 1.6, roughness));
    env += vec3(0.11, 0.072, 0.040) * band * (1.0 - roughness * 0.65);
    return env;
}

vec3 acesFilm(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
    bool cutHit = false;
    if (uCutMode > 0.5) {
        float bayer = texture2D(uBayer, gl_FragCoord.xy / 4.0).r;
        if (uCutMode > 1.5 && uRoofHide > bayer) {
            cutHit = true;
        } else if (vWorldPos.y > uFloorY + uFloorBand) {
            vec3 rel = vWorldPos - uCutTarget;
            float along = dot(rel, uCutDir);
            vec3 perp = rel - uCutDir * along;
            float r = length(perp);
            float front = clamp((-along - uBehindMargin) / 0.6, 0.0, 1.0);
            float k = (1.0 - smoothstep(uRInner, max(uROuter, uRInner + 0.001), r)) * front;
            if (k > bayer) {
                cutHit = true;
            }
        }
        if (cutHit && uCutDebugZone < 0.5) {
            discard;
        }
    }
    vec4 texel = texture2D(uTex, vUv);
    if (uAlphaCutoff > 0.001 && texel.a < uAlphaCutoff) discard;
    vec3 albedoSrgb = clamp(texel.rgb * uTint * vColor, 0.0, 1.0);
    vec3 albedo = pow(max(albedoSrgb, vec3(0.0001)), vec3(2.2));

    vec3 geomN = normalize(vNormal);
    if (uCutMode > 0.5 && !gl_FrontFacing) {
        geomN = -geomN;
    }
    vec3 N = geomN;
    if (uNormalMapsEnabled > 0.5 && uNormalScale > 0.001) {
        vec3 mapN = texture2D(uNormalMap, vUv).xyz * 2.0 - 1.0;
        mapN.xy *= uNormalScale;
        N = perturbNormal(geomN, vWorldPos, vUv, normalize(mapN));
    }

    float texAo = 1.0;
    float roughness = 0.78;
    float metallic = 0.0;
    if (uUseOrmMap > 0.5) {
        vec3 orm = texture2D(uOrmMap, vUv).rgb;
        texAo = orm.r;
        roughness = clamp(orm.g, 0.08, 0.98);
        metallic = clamp(orm.b, 0.0, 1.0);
    } else {
        float sp = clamp(uSpecStrength, 0.0, 1.0);
        roughness = clamp(mix(0.86, 0.24, sp), 0.12, 0.95);
        metallic = smoothstep(0.32, 0.72, sp) * 0.85;
    }

    // World-space macro variation & dampness patches to break up stone tile repetition
    if (uMacroNoise > 0.5) {
        vec2 nCoord = vWorldPos.xz * 0.34 + vec2(vWorldPos.y * 0.27);
        float n1 = valueNoise(nCoord);
        float n2 = valueNoise(nCoord * 2.3 + vec2(17.1, 31.7));
        float macro = n1 * 0.65 + n2 * 0.35;
        albedo *= mix(0.76, 1.18, macro);
        float damp = smoothstep(0.56, 0.84, n1) * clamp(1.25 - vWorldPos.y * 0.55, 0.0, 1.0);
        roughness = clamp(roughness - damp * 0.26, 0.18, 0.96);
        albedo *= (1.0 - damp * 0.16);
    }

    vec3 V = normalize(uCameraPos - vWorldPos);
    float ndv = max(dot(N, V), 0.001);

    // Lift metallic F0 floor slightly so dark forged steel keeps authentic metallic glint
    vec3 metalF0 = max(albedo, vec3(0.18));
    vec3 F0 = mix(vec3(0.04), metalF0, metallic);

    vec3 ambLin = pow(max(uAmbient, vec3(0.0001)), vec3(1.5)) * 1.65;

    // 1. Directional moonlight/vault key light modulated by 3x3 PCF shadow map
    vec3 keyL = normalize(uKeyLightDir);
    float ndlKeyGeom = max(dot(geomN, keyL), 0.0);
    float ndlKey = max(dot(N, keyL), 0.0);
    float shadow = sampleShadow(ndlKeyGeom);

    vec3 keyRadiance = vec3(0.62, 0.72, 0.94) * uMoonIntensity * shadow;
    vec3 Lo = vec3(0.0);
    if (ndlKey > 0.001) {
        vec3 H = normalize(V + keyL);
        float ndh = max(dot(N, H), 0.0);
        float hdv = max(dot(H, V), 0.0);
        float NDF = distributionGGX(ndh, roughness);
        float G = geometrySmith(ndv, ndlKey, roughness);
        vec3 F = fresnelSchlick(hdv, F0);
        vec3 spec = (NDF * G * F) / max(4.0 * ndv * ndlKey, 0.0001);
        vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
        Lo += (kD * albedo / PI + spec) * keyRadiance * ndlKey;
    }

    // 2. Eight dynamic point lights: hero torch + nearest lit environment torches
    vec3 warmBounce = vec3(0.0);
    float lightScale = 4.4;
    for (int i = 0; i < 8; i++) {
        if (uLightShaderOpt > 0.5 && i >= uLightCount) break;
        float rad = uLightRadius[i];
        if (rad > 0.01) {
            vec3 toL = uLightPos[i] - vWorldPos;
            float distSq = dot(toL, toL);
            if (distSq < rad * rad) {
                float dist = sqrt(distSq);
                vec3 L = toL / max(dist, 0.001);
                float normD = dist / rad;
                float s = clamp(1.0 - normD, 0.0, 1.0);
                float att = (s * s * (3.0 - 2.0 * s)) / (1.0 + normD * normD * 1.45);

                // Gently couple hero lantern (i == 0) to directional shadow for grounded depth
                float shadowWeight = (i == 0) ? 0.38 : 0.14;
                float ptShadow = mix(1.0, shadow, shadowWeight);

                vec3 lColLin = pow(max(uLightColor[i], vec3(0.0001)), vec3(1.32));
                vec3 radiance = lColLin * lightScale * att * ptShadow;

                float ndl = max(dot(N, L), 0.0);
                // Mild wrap diffuse prevents dead-black vertical faces right beside a flickering torch
                float wrap = (dot(N, L) + 0.16) / 1.16;
                float diffFactor = max(ndl, max(wrap, 0.0) * 0.45);

                vec3 H = normalize(V + L);
                float ndh = max(dot(N, H), 0.0);
                float hdv = max(dot(H, V), 0.0);
                float NDF = distributionGGX(ndh, roughness);
                float G = geometrySmith(ndv, max(ndl, 0.001), roughness);
                vec3 F = fresnelSchlick(hdv, F0);
                vec3 spec = (NDF * G * F) / max(4.0 * ndv * max(ndl, 0.05), 0.0001);
                vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);

                Lo += (kD * albedo / PI) * radiance * diffFactor + spec * radiance * ndl;

                float bounceMask = clamp(1.0 - N.y * 0.65, 0.20, 1.0) * clamp(1.25 - vWorldPos.y * 0.45, 0.10, 1.0);
                warmBounce += lColLin * att * bounceMask * 0.055;
            }
        }
    }

    // 3. Hemisphere ambient diffuse + procedural dungeon IBL specular reflection
    float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 hemiTint = mix(vec3(0.76, 0.64, 0.56), vec3(0.88, 0.96, 1.12), hemi);
    vec3 fillL = normalize(vec3(0.55, 0.42, 0.72));
    float fillDiff = max(dot(N, fillL), 0.0);
    vec3 F_ibl = fresnelSchlickRoughness(ndv, F0, roughness);
    vec3 kD_ibl = (vec3(1.0) - F_ibl) * (1.0 - metallic);

    vec3 irradiance = ambLin * hemiTint * (0.86 + 0.14 * shadow) + vec3(0.022, 0.030, 0.048) * fillDiff + warmBounce;
    vec3 R = reflect(-V, N);
    vec3 prefiltered = sampleDungeonEnv(R, roughness, ambLin);
    float specAtten = mix(1.0, 0.30, roughness * roughness);
    float heightAo = clamp(0.78 + vWorldPos.y * 0.16, 0.78, 1.04);
    float ao = clamp(texAo * heightAo, 0.12, 1.04);

    vec3 ambient = (kD_ibl * albedo * irradiance + F_ibl * prefiltered * specAtten * (0.72 + 0.28 * shadow)) * ao;
    vec3 color = ambient + Lo * (0.55 + 0.45 * texAo);
    // Minimum brightness floor (prevents dead-black patches under moonlight)
    color = max(color, albedo * uMinBrightness);
    color *= uExposure;

    // ACES filmic tone mapping & linear -> sRGB
    color = acesFilm(color);
    color = pow(max(color, vec3(0.0001)), vec3(1.0 / 2.2));

    // Restrained warm impact flash
    color = mix(color, vec3(0.86, 0.78, 0.70), clamp(uHitFlash * 0.50, 0.0, 0.50));

    // Radial distance around hero shared by analytical object fog and distance fog
    float heroDist = length(vWorldPos.xz - uHeroPos.xz);
    // Analytical low-lying ground fog on world objects (MAX mode only; hero sets density to 0)
    if (uObjFogDensity > 0.001) {
        float h = vWorldPos.y - uFloorY;
        float farFade = 1.0 - smoothstep(uFogStart * 0.85, uFogEnd * 0.95, heroDist);
        float heroClear = (uHeroClearRadius > 0.01) ? smoothstep(uHeroClearRadius * 0.22, uHeroClearRadius, heroDist) : 1.0;
        float fogObj = uObjFogDensity * uObjFogFactor * exp(-max(h, 0.0) / max(uFogGroundHeight, 0.05)) * farFade * heroClear;
        color = mix(color, uObjFogTint, clamp(fogObj, 0.0, 0.75));
    }
    // Radial fog-of-war centered around hero (blended in sRGB to match glClearColor)
    float fogFactor = clamp((heroDist - uFogStart) / max(uFogEnd - uFogStart, 0.1), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * (3.0 - 2.0 * fogFactor);
    color = mix(color, uFogColor, fogFactor);

    if (cutHit && uCutDebugZone > 0.5) {
        color = mix(color, vec3(0.98, 0.14, 0.12), 0.55);
    }

    gl_FragColor = vec4(color, uOpacity);
}
"""
    }
}

class UnlitProgram {
    val programId: Int
    val aPos: Int
    val aUv: Int
    val uMvp: Int
    val uTex: Int
    val uColor: Int

    init {
        val vs = compileGlShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileGlShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        programId = linkGlProgram(vs, fs)
        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uTex = GLES20.glGetUniformLocation(programId, "uTex")
        uColor = GLES20.glGetUniformLocation(programId, "uColor")
    }

    fun dispose() {
        if (programId != 0) GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPos;
            attribute vec2 aUv;
            uniform mat4 uMvp;
            varying vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec4 uColor;
            varying vec2 vUv;
            void main() {
                vec4 t = texture2D(uTex, vUv);
                gl_FragColor = vec4(t.rgb * uColor.rgb, t.a * uColor.a);
            }
        """
    }
}

class TerrainProgram {
    val programId: Int
    val aPos: Int
    val aNormal: Int
    val aUv: Int
    val aWeights: Int

    val uMvp: Int
    val uModel: Int
    val uLightSpace: Int
    val uMudTex: Int
    val uGrassTex: Int
    val uLeavesTex: Int
    val uMud2Tex: Int
    val uMudNorm: Int
    val uGrassNorm: Int
    val uLeavesNorm: Int
    val uShadowMap: Int
    val uAmbient: Int
    val uFogColor: Int
    val uCameraPos: Int
    val uHeroPos: Int
    val uKeyLightDir: Int
    val uLightPos: Int
    val uLightColor: Int
    val uLightRadius: Int
    val uLightCount: Int
    val uLightShaderOpt: Int
    val uNormalMapsEnabled: Int
    val uFogStart: Int
    val uFogEnd: Int
    val uShadowStrength: Int
    val uShadowTexelSize: Int
    val uMoonIntensity: Int
    val uExposure: Int
    val uMinBrightness: Int
    val uGroundDetail: Int
    val uFogGroundDensity: Int
    val uGroundMistStrength: Int
    val uHeroClearRadius: Int
    val uFogDriftSpeed: Int
    val uTime: Int
    val uPerfFogLight: Int
    val uFogTint: Int
    val uNoiseTex: Int
    val uFogDrift1: Int
    val uFogDrift2: Int
    val supportsNoiseTex: Boolean
    val supportsFragHighp: Boolean

    init {
        val maxUnits = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_IMAGE_UNITS, maxUnits, 0)
        supportsNoiseTex = maxUnits[0] >= 9
        val hpRange = IntArray(2)
        val hpPrec = IntArray(1)
        GLES20.glGetShaderPrecisionFormat(GLES20.GL_FRAGMENT_SHADER, GLES20.GL_HIGH_FLOAT, hpRange, 0, hpPrec, 0)
        supportsFragHighp = hpPrec[0] > 0

        val fragHighpDef = "#define FRAG_HIGHP ${if (supportsFragHighp) 1 else 0}\n"
        val noiseTexDef = "#define HAS_NOISE_TEX ${if (supportsNoiseTex) 1 else 0}\n"
        val vs = compileGlShader(GLES20.GL_VERTEX_SHADER, fragHighpDef + VERTEX_SRC)
        val fs = compileGlShader(
            GLES20.GL_FRAGMENT_SHADER,
            "#extension GL_OES_standard_derivatives : enable\n" + noiseTexDef + fragHighpDef + FRAGMENT_SRC
        )
        programId = linkGlProgram(vs, fs)

        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        aNormal = GLES20.glGetAttribLocation(programId, "aNormal")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
        aWeights = GLES20.glGetAttribLocation(programId, "aWeights")

        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uModel = GLES20.glGetUniformLocation(programId, "uModel")
        uLightSpace = GLES20.glGetUniformLocation(programId, "uLightSpace")
        uMudTex = GLES20.glGetUniformLocation(programId, "uMudTex")
        uGrassTex = GLES20.glGetUniformLocation(programId, "uGrassTex")
        uLeavesTex = GLES20.glGetUniformLocation(programId, "uLeavesTex")
        uMud2Tex = GLES20.glGetUniformLocation(programId, "uMud2Tex")
        uMudNorm = GLES20.glGetUniformLocation(programId, "uMudNorm")
        uGrassNorm = GLES20.glGetUniformLocation(programId, "uGrassNorm")
        uLeavesNorm = GLES20.glGetUniformLocation(programId, "uLeavesNorm")
        uShadowMap = GLES20.glGetUniformLocation(programId, "uShadowMap")
        uAmbient = GLES20.glGetUniformLocation(programId, "uAmbient")
        uFogColor = GLES20.glGetUniformLocation(programId, "uFogColor")
        uCameraPos = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uHeroPos = GLES20.glGetUniformLocation(programId, "uHeroPos")
        uKeyLightDir = GLES20.glGetUniformLocation(programId, "uKeyLightDir")
        uLightPos = GLES20.glGetUniformLocation(programId, "uLightPos")
        uLightColor = GLES20.glGetUniformLocation(programId, "uLightColor")
        uLightRadius = GLES20.glGetUniformLocation(programId, "uLightRadius")
        uLightCount = GLES20.glGetUniformLocation(programId, "uLightCount")
        uLightShaderOpt = GLES20.glGetUniformLocation(programId, "uLightShaderOpt")
        uNormalMapsEnabled = GLES20.glGetUniformLocation(programId, "uNormalMapsEnabled")
        uFogStart = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEnd = GLES20.glGetUniformLocation(programId, "uFogEnd")
        uShadowStrength = GLES20.glGetUniformLocation(programId, "uShadowStrength")
        uShadowTexelSize = GLES20.glGetUniformLocation(programId, "uShadowTexelSize")
        uMoonIntensity = GLES20.glGetUniformLocation(programId, "uMoonIntensity")
        uExposure = GLES20.glGetUniformLocation(programId, "uExposure")
        uMinBrightness = GLES20.glGetUniformLocation(programId, "uMinBrightness")
        uGroundDetail = GLES20.glGetUniformLocation(programId, "uGroundDetail")
        uFogGroundDensity = GLES20.glGetUniformLocation(programId, "uFogGroundDensity")
        uGroundMistStrength = GLES20.glGetUniformLocation(programId, "uGroundMistStrength")
        uHeroClearRadius = GLES20.glGetUniformLocation(programId, "uHeroClearRadius")
        uFogDriftSpeed = GLES20.glGetUniformLocation(programId, "uFogDriftSpeed")
        uTime = GLES20.glGetUniformLocation(programId, "uTime")
        uPerfFogLight = GLES20.glGetUniformLocation(programId, "uPerfFogLight")
        uFogTint = GLES20.glGetUniformLocation(programId, "uFogTint")
        uNoiseTex = GLES20.glGetUniformLocation(programId, "uNoiseTex")
        uFogDrift1 = GLES20.glGetUniformLocation(programId, "uFogDrift1")
        uFogDrift2 = GLES20.glGetUniformLocation(programId, "uFogDrift2")
    }

    fun dispose() {
        if (programId != 0) GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            attribute vec4 aWeights;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            uniform mat4 uLightSpace;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUv;
            varying vec4 vWeights;
            varying vec4 vLightSpacePos;
#if FRAG_HIGHP == 0
            uniform highp vec2 uFogDrift1;
            uniform highp vec2 uFogDrift2;
            varying mediump vec2 vFogUv1;
            varying mediump vec2 vFogUv2;
#endif
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vec3 wn = (uModel * vec4(aNormal, 0.0)).xyz;
                vNormal = wn / max(length(wn), 0.0001);
                vUv = aUv;
                vWeights = aWeights;
                vLightSpacePos = uLightSpace * wp;
#if FRAG_HIGHP == 0
                vFogUv1 = wp.xz * 0.0264 + uFogDrift1;
                vFogUv2 = wp.xz * 0.0594 + uFogDrift2;
#endif
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

const float PI = 3.14159265;

uniform sampler2D uMudTex;
uniform sampler2D uGrassTex;
uniform sampler2D uLeavesTex;
uniform sampler2D uMud2Tex;
uniform sampler2D uMudNorm;
uniform sampler2D uGrassNorm;
uniform sampler2D uLeavesNorm;
uniform sampler2D uShadowMap;

uniform vec3 uAmbient;
uniform vec3 uFogColor;
uniform vec3 uCameraPos;
uniform vec3 uHeroPos;
uniform vec3 uKeyLightDir;
uniform vec3 uLightPos[8];
uniform vec3 uLightColor[8];
uniform float uLightRadius[8];
uniform int uLightCount;
uniform float uLightShaderOpt;
uniform float uNormalMapsEnabled;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uShadowStrength;
uniform float uShadowTexelSize;
uniform float uMoonIntensity;
uniform float uExposure;
uniform float uMinBrightness;
uniform float uGroundDetail;
uniform float uFogGroundDensity;
uniform float uGroundMistStrength;
uniform float uHeroClearRadius;
uniform float uFogDriftSpeed;
uniform float uTime;
uniform float uPerfFogLight;
uniform vec3 uFogTint;
#if HAS_NOISE_TEX == 1
uniform sampler2D uNoiseTex;
#endif
#if FRAG_HIGHP == 1
uniform highp vec2 uFogDrift1;
uniform highp vec2 uFogDrift2;
#else
varying mediump vec2 vFogUv1;
varying mediump vec2 vFogUv2;
#endif

varying vec3 vWorldPos;
varying vec3 vNormal;
varying vec2 vUv;
varying vec4 vWeights;
varying vec4 vLightSpacePos;

float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

vec3 perturbNormal(vec3 N, vec3 p, vec2 uv, vec3 mapN) {
#ifdef GL_OES_standard_derivatives
    vec3 dp1 = dFdx(p);
    vec3 dp2 = dFdy(p);
    vec2 duv1 = dFdx(uv);
    vec2 duv2 = dFdy(uv);
    vec3 dp2perp = cross(dp2, N);
    vec3 dp1perp = cross(N, dp1);
    vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
    vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
    float invmax = inversesqrt(max(max(dot(T, T), dot(B, B)), 0.0000001));
    mat3 TBN = mat3(T * invmax, B * invmax, N);
    vec3 pn = TBN * mapN;
    return pn / max(length(pn), 0.0001);
#else
    return N;
#endif
}

float unpackDepth(vec3 rgb) {
    return dot(rgb, vec3(1.0, 1.0 / 255.0, 1.0 / 65025.0));
}

float sampleShadow(float ndlKey) {
    if (uShadowStrength <= 0.001) return 1.0;
    vec3 proj = vLightSpacePos.xyz / max(vLightSpacePos.w, 0.0001) * 0.5 + 0.5;
    if (proj.z >= 0.998 || proj.z <= 0.001) return 1.0;
    vec2 edgeD = abs(proj.xy - vec2(0.5)) * 2.0;
    float edge = max(edgeD.x, edgeD.y);
    if (edge >= 1.0) return 1.0;
    float bias = max(0.0052 * (1.0 - ndlKey), 0.0018);
    float current = proj.z - bias;
    float litSum = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 off = vec2(float(x), float(y)) * uShadowTexelSize;
            float closest = unpackDepth(texture2D(uShadowMap, proj.xy + off).rgb);
            litSum += (current <= closest) ? 1.0 : 0.0;
        }
    }
    float pcf = litSum / 9.0;
    float fade = 1.0 - smoothstep(0.80, 0.98, edge);
    float shadow = mix(1.0 - uShadowStrength, 1.0, pcf);
    return mix(1.0, shadow, fade);
}

vec3 acesFilm(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
    float nMacro = valueNoise(vWorldPos.xz * 0.42);
    float nDetail = valueNoise(vWorldPos.xz * 1.45 + vec2(11.3, 27.9));
    vec4 w = max(vWeights, vec4(0.0));
    // Organic breakup on grass/leaves/mud edges using world noise
    w.x *= mix(0.82, 1.18, nDetail);
    w.y *= mix(0.76, 1.24, nMacro);
    w.z *= mix(0.72, 1.28, nDetail * 0.6 + nMacro * 0.4);
    w.w *= mix(0.80, 1.20, nMacro);
    float wSum = max(w.x + w.y + w.z + w.w, 0.0001);
    w /= wSum;

    vec3 cMud = texture2D(uMudTex, vUv).rgb;
    vec3 cGrass = texture2D(uGrassTex, vUv).rgb;
    vec3 cLeaves = texture2D(uLeavesTex, vUv).rgb;
    vec3 cMud2 = texture2D(uMud2Tex, vUv * 0.85 + vec2(0.17, 0.31)).rgb;

    vec3 albedoSrgb = cMud * w.x + cGrass * w.y + cLeaves * w.z + cMud2 * w.w;
    albedoSrgb *= mix(0.86, 1.10, nMacro);
    vec3 albedo = pow(max(albedoSrgb, vec3(0.0001)), vec3(2.2));

    vec3 nMud = texture2D(uMudNorm, vUv).xyz * 2.0 - 1.0;
    vec3 nGrass = texture2D(uGrassNorm, vUv).xyz * 2.0 - 1.0;
    vec3 nLeaves = texture2D(uLeavesNorm, vUv).xyz * 2.0 - 1.0;
    // Wet mud puddles dampen fine normal bumps for a slick surface
    vec3 nMud2 = vec3(nMud.xy * 0.28, 1.0);
    vec3 mapN = normalize(nMud * w.x + nGrass * w.y + nLeaves * w.z + nMud2 * w.w);

    if (uGroundDetail > 0.5) {
        // Micro-normal layer tiled at 0.5m (vUv tiles at 4m -> * 8.0) + noise variation + stronger normal contrast
        vec2 microUv = vUv * 8.0;
        vec3 nMicro = texture2D(uMudNorm, microUv).xyz * 2.0 - 1.0;
        float nFine = valueNoise(vWorldPos.xz * 3.8 + vec2(5.1, 19.7));
        float wetDamp = clamp(1.0 - w.w * 0.72, 0.25, 1.0);
        albedo *= mix(0.84, 1.16, nFine);
        mapN.xy = (mapN.xy * 1.38 + nMicro.xy * 0.48) * wetDamp;
        mapN = normalize(vec3(mapN.xy, max(mapN.z, 0.25)));
    }

    vec3 geomN = normalize(vNormal);
    vec3 N = (uNormalMapsEnabled > 0.5) ? perturbNormal(geomN, vWorldPos, vUv, mapN) : geomN;

    float roughness = clamp(0.72 * w.x + 0.88 * w.y + 0.78 * w.z + 0.22 * w.w, 0.14, 0.94);
    vec3 V = normalize(uCameraPos - vWorldPos);
    float ndv = max(dot(N, V), 0.001);
    float F0 = 0.04;

    vec3 ambLin = pow(max(uAmbient, vec3(0.0001)), vec3(1.5)) * 1.65;
    vec3 keyL = normalize(uKeyLightDir);
    float ndlKey = max(dot(N, keyL), 0.0);
    float shadow = sampleShadow(max(dot(geomN, keyL), 0.0));
    vec3 keyRadiance = vec3(0.60, 0.70, 0.92) * uMoonIntensity * shadow;
    vec3 Lo = (albedo / PI) * keyRadiance * ndlKey;

    float shininess = mix(52.0, 6.0, roughness);
    float specBoost = (1.0 - roughness) * 0.42;

    for (int i = 0; i < 8; i++) {
        if (uLightShaderOpt > 0.5 && i >= uLightCount) break;
        float rad = uLightRadius[i];
        if (rad > 0.01) {
            vec3 toL = uLightPos[i] - vWorldPos;
            float distSq = dot(toL, toL);
            if (distSq < rad * rad) {
                float dist = sqrt(distSq);
                vec3 L = toL / max(dist, 0.001);
                float normD = dist / rad;
                float s = clamp(1.0 - normD, 0.0, 1.0);
                float att = (s * s * (3.0 - 2.0 * s)) / (1.0 + normD * normD * 1.45);
                float ptShadow = mix(1.0, shadow, (i == 0) ? 0.36 : 0.14);
                vec3 lColLin = pow(max(uLightColor[i], vec3(0.0001)), vec3(1.32)) * 4.2 * att * ptShadow;
                float ndl = max(dot(N, L), 0.0);
                vec3 H = normalize(V + L);
                float spec = pow(max(dot(N, H), 0.0), shininess) * specBoost + F0 * 0.0;
                Lo += (albedo / PI * ndl + vec3(spec) * ndl) * lColLin;
            }
        }
    }

    float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 hemiTint = mix(vec3(0.76, 0.66, 0.60), vec3(0.86, 0.94, 1.12), hemi);
    vec3 color = albedo * ambLin * hemiTint * (0.86 + 0.14 * shadow) + Lo;
    color = max(color, albedo * uMinBrightness);
    color *= uExposure;
    color = acesFilm(color);
    color = pow(max(color, vec3(0.0001)), vec3(1.0 / 2.2));

    float heroDist = length(vWorldPos.xz - uHeroPos.xz);
    float heroClear = (uHeroClearRadius > 0.01) ? smoothstep(uHeroClearRadius * 0.22, uHeroClearRadius, heroDist) : 1.0;

    // Integrated ground fog (PERF_FOG_LIGHT) or legacy ground mist seam
    if (uPerfFogLight > 0.5) {
        if (uFogGroundDensity > 0.001) {
#if FRAG_HIGHP == 1
            highp vec2 fUv1 = vWorldPos.xz * 0.0264 + uFogDrift1;
            highp vec2 fUv2 = vWorldPos.xz * 0.0594 + uFogDrift2;
#else
            vec2 fUv1 = vFogUv1;
            vec2 fUv2 = vFogUv2;
#endif
#if HAS_NOISE_TEX == 1
            float n = texture2D(uNoiseTex, fUv1).r * 0.62 + texture2D(uNoiseTex, fUv2).r * 0.38;
#else
            float n = valueNoise(fUv1 * 4.5454545) * 0.62 + valueNoise(fUv2 * 4.5454545) * 0.38;
#endif
            float wispy = smoothstep(0.12, 0.70, n);
            float farFade = 1.0 - smoothstep(uFogStart * 0.85, uFogEnd * 0.95, heroDist);
            float mist = clamp((wispy * farFade + n * uGroundMistStrength) * uFogGroundDensity * heroClear, 0.0, 0.75);
            color = mix(color, uFogTint, mist);
        }
    } else if (uFogGroundDensity > 0.001 && uGroundMistStrength > 0.001) {
        // Legacy drifting cold blue-grey ground mist seam (paired with GroundFogProgram pass)
        float t = uTime * uFogDriftSpeed;
        vec2 fUv = vWorldPos.xz * 0.13 + vec2(t * 0.032, -t * 0.021);
        float fn1 = valueNoise(fUv);
        float fn2 = valueNoise(fUv * 2.1 - vec2(t * 0.024, t * 0.017));
        float gMist = clamp((fn1 * 0.62 + fn2 * 0.38) * uFogGroundDensity * uGroundMistStrength * heroClear, 0.0, 0.60);
        color = mix(color, vec3(0.55, 0.62, 0.72), gMist);
    }

    float fogFactor = clamp((heroDist - uFogStart) / max(uFogEnd - uFogStart, 0.1), 0.0, 1.0);
    fogFactor = fogFactor * fogFactor * (3.0 - 2.0 * fogFactor);
    color = mix(color, uFogColor, fogFactor);
    gl_FragColor = vec4(color, 1.0);
}
"""
    }
}

/**
 * Lightweight mobile-friendly shader rendering drifting cold blue-grey ground fog sheets
 * hugging the terrain heightmap up to FOG_GROUND_HEIGHT = 0.4m (zero raymarching).
 */
class GroundFogProgram {
    val programId: Int
    val aPos: Int
    val uMvp: Int
    val uLayerOffsetY: Int
    val uTime: Int
    val uDensity: Int
    val uHeroPos: Int
    val uFogStart: Int
    val uFogEnd: Int
    val uHeroClearRadius: Int
    val uDriftSpeed: Int
    val uFogTint: Int
    val uNoiseTex: Int
    val uUseNoiseTex: Int

    init {
        val vs = compileGlShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileGlShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        programId = linkGlProgram(vs, fs)
        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uLayerOffsetY = GLES20.glGetUniformLocation(programId, "uLayerOffsetY")
        uTime = GLES20.glGetUniformLocation(programId, "uTime")
        uDensity = GLES20.glGetUniformLocation(programId, "uDensity")
        uHeroPos = GLES20.glGetUniformLocation(programId, "uHeroPos")
        uFogStart = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEnd = GLES20.glGetUniformLocation(programId, "uFogEnd")
        uHeroClearRadius = GLES20.glGetUniformLocation(programId, "uHeroClearRadius")
        uDriftSpeed = GLES20.glGetUniformLocation(programId, "uDriftSpeed")
        uFogTint = GLES20.glGetUniformLocation(programId, "uFogTint")
        uNoiseTex = GLES20.glGetUniformLocation(programId, "uNoiseTex")
        uUseNoiseTex = GLES20.glGetUniformLocation(programId, "uUseNoiseTex")
    }

    fun dispose() {
        if (programId != 0) GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPos;
            uniform mat4 uMvp;
            uniform float uLayerOffsetY;
            varying vec3 vWorldPos;
            void main() {
                vec3 wp = vec3(aPos.x, aPos.y + uLayerOffsetY, aPos.z);
                vWorldPos = wp;
                gl_Position = uMvp * vec4(wp, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;
            uniform float uTime;
            uniform float uDensity;
            uniform vec3 uHeroPos;
            uniform float uFogStart;
            uniform float uFogEnd;
            uniform float uHeroClearRadius;
            uniform float uDriftSpeed;
            uniform vec3 uFogTint;
            uniform sampler2D uNoiseTex;
            uniform float uUseNoiseTex;
            varying vec3 vWorldPos;

            float hash21(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            float valueNoise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                return mix(
                    mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
                    mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
                    u.y
                );
            }

            void main() {
                float t = uTime * uDriftSpeed;
                vec2 p1 = vWorldPos.xz * 0.12 + vec2(t * 0.038, -t * 0.025);
                vec2 p2 = vWorldPos.xz * 0.27 - vec2(t * 0.022, t * 0.019);
                float n;
                if (uUseNoiseTex > 0.5) {
                    n = texture2D(uNoiseTex, p1 * 0.22).r * 0.62 + texture2D(uNoiseTex, p2 * 0.22).r * 0.38;
                } else {
                    n = valueNoise(p1) * 0.62 + valueNoise(p2) * 0.38;
                }
                float wispy = smoothstep(0.12, 0.70, n);
                float dist = length(vWorldPos.xz - uHeroPos.xz);
                float heroClear = (uHeroClearRadius > 0.01) ? smoothstep(uHeroClearRadius * 0.22, uHeroClearRadius, dist) : 1.0;
                float farFade = 1.0 - smoothstep(uFogStart * 0.85, uFogEnd * 0.95, dist);
                float alpha = clamp(wispy * uDensity * farFade * heroClear, 0.0, 0.75);
                if (alpha < 0.008) discard;
                gl_FragColor = vec4(uFogTint, alpha);
            }
        """
    }
}

internal fun compileGlShader(type: Int, src: String): Int {
    val shader = GLES20.glCreateShader(type)
    GLES20.glShaderSource(shader, src)
    GLES20.glCompileShader(shader)
    val status = IntArray(1)
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
        val log = GLES20.glGetShaderInfoLog(shader)
        GLES20.glDeleteShader(shader)
        throw RuntimeException("Shader compile error: $log")
    }
    return shader
}

internal fun linkGlProgram(vs: Int, fs: Int): Int {
    val program = GLES20.glCreateProgram()
    GLES20.glAttachShader(program, vs)
    GLES20.glAttachShader(program, fs)
    GLES20.glLinkProgram(program)
    val status = IntArray(1)
    GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
    if (status[0] == 0) {
        val log = GLES20.glGetProgramInfoLog(program)
        GLES20.glDeleteProgram(program)
        throw RuntimeException("Program link error: $log")
    }
    GLES20.glDeleteShader(vs)
    GLES20.glDeleteShader(fs)
    return program
}

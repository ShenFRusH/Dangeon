package com.example.gl

import android.opengl.GLES20

class LitProgram {
    val programId: Int
    val aPos: Int
    val aNormal: Int
    val aUv: Int
    val uMvp: Int
    val uModel: Int
    val uTex: Int
    val uTint: Int
    val uAmbient: Int
    val uFogColor: Int
    val uCameraPos: Int
    val uLightPos: Int
    val uLightColor: Int
    val uLightRadius: Int
    val uSpecStrength: Int
    val uHitFlash: Int
    val uFogStart: Int
    val uFogEnd: Int
    val uHeroPos: Int

    init {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        programId = linkProgram(vs, fs)
        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        aNormal = GLES20.glGetAttribLocation(programId, "aNormal")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uModel = GLES20.glGetUniformLocation(programId, "uModel")
        uTex = GLES20.glGetUniformLocation(programId, "uTex")
        uTint = GLES20.glGetUniformLocation(programId, "uTint")
        uAmbient = GLES20.glGetUniformLocation(programId, "uAmbient")
        uFogColor = GLES20.glGetUniformLocation(programId, "uFogColor")
        uCameraPos = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uLightPos = GLES20.glGetUniformLocation(programId, "uLightPos")
        uLightColor = GLES20.glGetUniformLocation(programId, "uLightColor")
        uLightRadius = GLES20.glGetUniformLocation(programId, "uLightRadius")
        uSpecStrength = GLES20.glGetUniformLocation(programId, "uSpecStrength")
        uHitFlash = GLES20.glGetUniformLocation(programId, "uHitFlash")
        uFogStart = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEnd = GLES20.glGetUniformLocation(programId, "uFogEnd")
        uHeroPos = GLES20.glGetUniformLocation(programId, "uHeroPos")
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUv;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = normalize((uModel * vec4(aNormal, 0.0)).xyz);
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uTint;
            uniform vec3 uAmbient;
            uniform vec3 uFogColor;
            uniform vec3 uCameraPos;
            uniform vec3 uHeroPos;
            uniform vec3 uLightPos[5];
            uniform vec3 uLightColor[5];
            uniform float uLightRadius[5];
            uniform float uSpecStrength;
            uniform float uHitFlash;
            uniform float uFogStart;
            uniform float uFogEnd;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUv;

            void main() {
                vec4 texel = texture2D(uTex, vUv);
                vec3 albedo = texel.rgb * uTint;
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uCameraPos - vWorldPos);

                // Subtle warm-cool hemisphere ambient fill + directional moonlight from upper-left
                float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 hemiTint = mix(vec3(0.86, 0.78, 0.72), vec3(0.92, 0.96, 1.06), hemi);
                vec3 dirL = normalize(vec3(-0.35, 0.85, -0.4));
                float dirDiff = max(dot(N, dirL), 0.0) * 0.34;
                vec3 lighting = uAmbient * hemiTint * (0.76 + dirDiff * 1.38);

                // Point lights: 0 = hero lantern/torch, 1..4 = nearest dungeon braziers
                for (int i = 0; i < 5; i++) {
                    float rad = uLightRadius[i];
                    if (rad > 0.01) {
                        vec3 toL = uLightPos[i] - vWorldPos;
                        float dist = length(toL);
                        if (dist < rad) {
                            vec3 L = toL / max(dist, 0.001);
                            float att = 1.0 - (dist / rad);
                            att = att * att * (1.25 - 0.25 * (dist / rad));
                            float ndl = max(dot(N, L), 0.0);
                            // Soft wrap lighting for rich isometric readability
                            float wrap = (ndl + 0.28) / 1.28;
                            lighting += uLightColor[i] * wrap * att;
                            if (uSpecStrength > 0.01) {
                                vec3 H = normalize(L + V);
                                float spec = pow(max(dot(N, H), 0.0), 18.0);
                                lighting += uLightColor[i] * spec * uSpecStrength * att;
                            }
                        }
                    }
                }

                // Subtle height grounding darkening near floor corners
                float ao = clamp(0.78 + vWorldPos.y * 0.16, 0.78, 1.05);
                vec3 color = albedo * lighting * ao;

                // Subtle Fresnel rim highlight (gentle on skin/cloth, crisp on forged steel)
                float rim = pow(clamp(1.0 - max(dot(N, V), 0.0), 0.0, 1.0), 3.1);
                if (uSpecStrength > 0.12) {
                    color += vec3(0.46, 0.38, 0.30) * rim * uSpecStrength;
                } else {
                    float rimMask = clamp(0.05 + uSpecStrength * 0.65, 0.05, 0.12);
                    color += mix(vec3(0.26, 0.22, 0.20), vec3(0.32, 0.34, 0.38), hemi) * rim * rimMask;
                }

                // Restrained hit flash (subtle warm impact glint)
                color = mix(color, vec3(0.84, 0.76, 0.68), clamp(uHitFlash * 0.52, 0.0, 0.52));

                // Classic Diablo radial fog-of-war centered around hero
                float heroDist = length(vWorldPos.xz - uHeroPos.xz);
                float fogFactor = clamp((heroDist - uFogStart) / max(uFogEnd - uFogStart, 0.1), 0.0, 1.0);
                fogFactor = fogFactor * fogFactor * (3.0 - 2.0 * fogFactor);
                color = mix(color, uFogColor, fogFactor);

                gl_FragColor = vec4(color, 1.0);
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
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        programId = linkProgram(vs, fs)
        aPos = GLES20.glGetAttribLocation(programId, "aPos")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uTex = GLES20.glGetUniformLocation(programId, "uTex")
        uColor = GLES20.glGetUniformLocation(programId, "uColor")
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

private fun compileShader(type: Int, src: String): Int {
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

private fun linkProgram(vs: Int, fs: Int): Int {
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

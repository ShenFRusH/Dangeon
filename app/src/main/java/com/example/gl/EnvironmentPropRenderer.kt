package com.example.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.game.BrazierLight
import com.example.game.MoonWindow
import com.example.game.ObstacleKind
import com.example.game.ObstacleSim
import com.example.game.PropKind
import com.example.game.PropSim
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Allocation-free renderer for architectural wall fixtures (wall-mounted iron torch sconces,
 * barred gothic moonlit windows with volumetric shafts and floor light pools) and persistent
 * material-accurate debris piles left behind when furniture or breakable props shatter.
 */
internal class EnvironmentPropRenderer(
    private val cube: GlMesh,
    private val cylinder: GlMesh,
    private val groundQuad: GlMesh,
    private val verticalQuad: GlMesh,
    private val textures: TextureAtlas,
    private val heroTextures: HeroTextures
) {
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)

    private fun drawLitBoxLocal(
        lit: LitProgram,
        vpMatrix: FloatArray,
        baseX: Float, baseY: Float, baseZ: Float, baseYawDeg: Float,
        lx: Float, ly: Float, lz: Float,
        sx: Float, sy: Float, sz: Float,
        texId: Int, r: Float, g: Float, b: Float, spec: Float,
        yawDeg: Float = 0f, pitchDeg: Float = 0f, rollDeg: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, baseX, baseY, baseZ)
        if (baseYawDeg != 0f) Matrix.rotateM(model, 0, baseYawDeg, 0f, 1f, 0f)
        Matrix.translateM(model, 0, lx, ly, lz)
        if (yawDeg != 0f) Matrix.rotateM(model, 0, yawDeg, 0f, 1f, 0f)
        if (pitchDeg != 0f) Matrix.rotateM(model, 0, pitchDeg, 1f, 0f, 0f)
        if (rollDeg != 0f) Matrix.rotateM(model, 0, rollDeg, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        lit.draw(cube, model, vpMatrix, texId, r, g, b, spec, 0f)
    }

    private fun drawLitCylLocal(
        lit: LitProgram,
        vpMatrix: FloatArray,
        baseX: Float, baseY: Float, baseZ: Float, baseYawDeg: Float,
        lx: Float, ly: Float, lz: Float,
        diam: Float, height: Float,
        texId: Int, r: Float, g: Float, b: Float, spec: Float,
        pitchDeg: Float = 0f, rollDeg: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, baseX, baseY, baseZ)
        if (baseYawDeg != 0f) Matrix.rotateM(model, 0, baseYawDeg, 0f, 1f, 0f)
        Matrix.translateM(model, 0, lx, ly, lz)
        if (pitchDeg != 0f) Matrix.rotateM(model, 0, pitchDeg, 1f, 0f, 0f)
        if (rollDeg != 0f) Matrix.rotateM(model, 0, rollDeg, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, diam, height, diam)
        lit.draw(cylinder, model, vpMatrix, texId, r, g, b, spec, 0f)
    }

    private fun drawUnlitQuad(
        unlit: UnlitProgram,
        vpMatrix: FloatArray,
        mesh: GlMesh,
        baseX: Float, baseY: Float, baseZ: Float, baseYawDeg: Float,
        lx: Float, ly: Float, lz: Float,
        sx: Float, sy: Float, sz: Float,
        texId: Int, r: Float, g: Float, b: Float, a: Float,
        pitchDeg: Float = 0f, rollDeg: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, baseX, baseY, baseZ)
        if (baseYawDeg != 0f) Matrix.rotateM(model, 0, baseYawDeg, 0f, 1f, 0f)
        Matrix.translateM(model, 0, lx, ly, lz)
        if (pitchDeg != 0f) Matrix.rotateM(model, 0, pitchDeg, 1f, 0f, 0f)
        if (rollDeg != 0f) Matrix.rotateM(model, 0, rollDeg, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        Matrix.multiplyMM(mvp, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvp, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        mesh.drawUnlit(unlit)
    }

    /** Wrought-iron wall sconce, riveted backplate, angled wooden torch shaft & pitch-soaked head. */
    fun drawWallTorch(lit: LitProgram, vpMatrix: FloatArray, b: BrazierLight) {
        val nx = b.wallNormalX
        val nz = b.wallNormalZ
        val wallX = b.x - nx * 0.135f
        val wallZ = b.z - nz * 0.135f
        val yawDeg = atan2(nx, nz) * (180f / PI.toFloat())
        val my = b.mountY

        // Backplate + rivets flush against stone wall face
        drawLitBoxLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, -0.02f, 0.015f, 0.12f, 0.34f, 0.03f, textures.iron, 0.38f, 0.36f, 0.34f, 0.48f)
        drawLitBoxLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, 0.11f, 0.034f, 0.038f, 0.038f, 0.018f, textures.iron, 0.56f, 0.52f, 0.48f, 0.62f)
        drawLitBoxLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, -0.14f, 0.034f, 0.038f, 0.038f, 0.018f, textures.iron, 0.56f, 0.52f, 0.48f, 0.62f)

        // Bracket arm + diagonal lower support strut + iron ring collar
        drawLitBoxLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, -0.01f, 0.10f, 0.040f, 0.040f, 0.18f, textures.iron, 0.42f, 0.39f, 0.36f, 0.50f)
        drawLitBoxLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, -0.09f, 0.075f, 0.032f, 0.18f, 0.032f, textures.iron, 0.36f, 0.34f, 0.32f, 0.46f, pitchDeg = -40f)
        drawLitCylLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, 0.00f, 0.19f, 0.11f, 0.062f, textures.iron, 0.44f, 0.40f, 0.38f, 0.55f, pitchDeg = 22f)
        drawLitCylLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, -0.10f, 0.15f, 0.078f, 0.040f, textures.iron, 0.40f, 0.36f, 0.34f, 0.50f, pitchDeg = 22f)

        // Wooden handle & charred pitch-wrapped burning head leaning outward (+Z)
        drawLitCylLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, 0.05f, 0.205f, 0.056f, 0.40f, textures.wood, 0.44f, 0.29f, 0.18f, 0.10f, pitchDeg = 22f)
        drawLitCylLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, 0.23f, 0.275f, 0.108f, 0.13f, heroTextures.linen, 0.24f, 0.16f, 0.13f, 0.06f, pitchDeg = 22f)
        drawLitCylLocal(lit, vpMatrix, wallX, my, wallZ, yawDeg, 0f, 0.28f, 0.295f, 0.088f, 0.045f, textures.iron, 0.85f, 0.32f, 0.08f, 0.25f, pitchDeg = 22f)
    }

    /** Recessed gothic stone frame, sill, arch lintel, and wrought-iron bars (lit pass). */
    fun drawMoonWindowFrame(lit: LitProgram, vpMatrix: FloatArray, w: MoonWindow) {
        val yawDeg = atan2(w.normalX, w.normalZ) * (180f / PI.toFloat())
        val midY = w.sillY + w.height * 0.5f

        // Beveled stone sill & side jambs
        drawLitBoxLocal(lit, vpMatrix, w.x, w.sillY, w.z, yawDeg, 0f, -0.045f, 0.065f, w.width + 0.24f, 0.095f, 0.16f, textures.stoneWall, 0.66f, 0.69f, 0.78f, 0.14f)
        drawLitBoxLocal(lit, vpMatrix, w.x, midY, w.z, yawDeg, -(w.width * 0.5f + 0.055f), 0f, 0.045f, 0.11f, w.height + 0.06f, 0.12f, textures.stoneWall, 0.56f, 0.59f, 0.68f, 0.10f)
        drawLitBoxLocal(lit, vpMatrix, w.x, midY, w.z, yawDeg, w.width * 0.5f + 0.055f, 0f, 0.045f, 0.11f, w.height + 0.06f, 0.12f, textures.stoneWall, 0.56f, 0.59f, 0.68f, 0.10f)

        // Stepped gothic crown lintel & keystone
        val topY = w.sillY + w.height
        drawLitBoxLocal(lit, vpMatrix, w.x, topY, w.z, yawDeg, 0f, 0.052f, 0.052f, w.width + 0.24f, 0.105f, 0.135f, textures.stoneWall, 0.58f, 0.61f, 0.70f, 0.10f)
        drawLitBoxLocal(lit, vpMatrix, w.x, topY, w.z, yawDeg, 0f, 0.12f, 0.058f, w.width * 0.56f, 0.075f, 0.145f, textures.stoneWall, 0.62f, 0.66f, 0.76f, 0.12f)
        drawLitBoxLocal(lit, vpMatrix, w.x, topY, w.z, yawDeg, 0f, 0.115f, 0.072f, 0.14f, 0.12f, 0.15f, textures.stoneWall, 0.68f, 0.72f, 0.82f, 0.14f)

        // Dark iron security bars sitting at z = 0.052f so they cleanly silhouette the glowing pane at z = 0.018f
        val barOffsets = floatArrayOf(-w.width * 0.26f, 0f, w.width * 0.26f)
        for (bx in barOffsets) {
            drawLitBoxLocal(lit, vpMatrix, w.x, midY, w.z, yawDeg, bx, 0f, 0.052f, 0.028f, w.height + 0.02f, 0.028f, textures.iron, 0.22f, 0.23f, 0.27f, 0.42f)
        }
        drawLitBoxLocal(lit, vpMatrix, w.x, w.sillY + w.height * 0.35f, w.z, yawDeg, 0f, 0f, 0.052f, w.width + 0.02f, 0.026f, 0.026f, textures.iron, 0.22f, 0.23f, 0.27f, 0.42f)
        drawLitBoxLocal(lit, vpMatrix, w.x, w.sillY + w.height * 0.70f, w.z, yawDeg, 0f, 0f, 0.052f, w.width + 0.02f, 0.026f, 0.026f, textures.iron, 0.22f, 0.23f, 0.27f, 0.42f)
    }

    /** Glowing moonlit night-sky pane + projected cool floor light patch with faint iron bar shadows (alpha pass). */
    fun drawMoonWindowAlpha(unlit: UnlitProgram, vpMatrix: FloatArray, w: MoonWindow, time: Float) {
        val yawDeg = atan2(w.normalX, w.normalZ) * (180f / PI.toFloat())
        val shimmer = 0.94f + sin(time * 0.85f + w.x * 1.7f + w.z * 2.3f) * 0.06f

        // Night pane recessed behind the iron bars (z = 0.018f < 0.052f)
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, w.sillY, w.z, yawDeg, 0f, 0f, 0.018f, w.width, w.height, 1f, textures.white, 0.50f * shimmer, 0.64f * shimmer, 0.90f * shimmer, 0.88f)
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, w.sillY + 0.08f, w.z, yawDeg, 0f, 0f, 0.021f, w.width * 0.84f, w.height * 0.82f, 1f, textures.radialGlow, 0.82f * shimmer, 0.90f * shimmer, 1.0f, 0.68f)

        // Subtle cool rectangular moonlight patch on the dungeon flagstones
        val poolDist = 1.42f
        val poolLen = 2.05f
        val poolW = w.width * 1.18f
        drawUnlitQuad(unlit, vpMatrix, groundQuad, w.x, 0.027f, w.z, yawDeg, 0f, 0f, poolDist, poolW, 1f, poolLen, textures.white, 0.54f, 0.70f, 0.98f, 0.14f * shimmer)
        drawUnlitQuad(unlit, vpMatrix, groundQuad, w.x, 0.028f, w.z, yawDeg, 0f, 0f, poolDist, poolW * 1.75f, 1f, poolLen * 1.45f, textures.radialGlow, 0.46f, 0.64f, 0.96f, 0.24f * shimmer)

        // Faint iron bar shadow strips cast across the moonlit floor patch
        val barShadowX = floatArrayOf(-poolW * 0.25f, 0f, poolW * 0.25f)
        for (bx in barShadowX) {
            drawUnlitQuad(unlit, vpMatrix, groundQuad, w.x, 0.029f, w.z, yawDeg, bx, 0f, poolDist, 0.045f, 1f, poolLen * 0.96f, textures.white, 0.05f, 0.07f, 0.12f, 0.18f)
        }
        drawUnlitQuad(unlit, vpMatrix, groundQuad, w.x, 0.029f, w.z, yawDeg, 0f, 0f, poolDist - poolLen * 0.18f, poolW * 0.96f, 1f, 0.048f, textures.white, 0.05f, 0.07f, 0.12f, 0.16f)
        drawUnlitQuad(unlit, vpMatrix, groundQuad, w.x, 0.029f, w.z, yawDeg, 0f, 0f, poolDist + poolLen * 0.20f, poolW * 0.96f, 1f, 0.048f, textures.white, 0.05f, 0.07f, 0.12f, 0.16f)
    }

    /** Soft layered diagonal volumetric moonlight shafts streaming down into the room (additive pass). */
    fun drawMoonWindowShafts(unlit: UnlitProgram, vpMatrix: FloatArray, w: MoonWindow, time: Float) {
        val yawDeg = atan2(w.normalX, w.normalZ) * (180f / PI.toFloat())
        val shimmer = 0.92f + sin(time * 0.85f + w.x * 1.7f + w.z * 2.3f) * 0.08f
        val topY = w.sillY + w.height * 0.92f
        val midY = w.sillY + w.height * 0.56f

        // Broad soft atmospheric beam (pitch 133 deg slopes +Y downward and inward along +Z)
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, topY, w.z, yawDeg, 0f, 0f, 0.06f, w.width * 1.15f, 2.75f, 1f, textures.radialGlow, 0.52f, 0.68f, 1.0f, 0.11f * shimmer, pitchDeg = 133f)
        // Twin narrower shaft ribbons separated by the window mullions
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, topY - 0.08f, w.z, yawDeg, -w.width * 0.16f, 0f, 0.08f, w.width * 0.30f, 2.55f, 1f, textures.radialGlow, 0.66f, 0.80f, 1.0f, 0.09f * shimmer, pitchDeg = 134f, rollDeg = -2f)
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, topY - 0.08f, w.z, yawDeg, w.width * 0.16f, 0f, 0.08f, w.width * 0.30f, 2.55f, 1f, textures.radialGlow, 0.66f, 0.80f, 1.0f, 0.09f * shimmer, pitchDeg = 134f, rollDeg = 2f)
        // Lower softer beam originating near the sill
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, midY, w.z, yawDeg, 0f, 0f, 0.08f, w.width * 0.96f, 2.10f, 1f, textures.radialGlow, 0.56f, 0.72f, 1.0f, 0.08f * shimmer, pitchDeg = 131f)
        // Cool bloom halo around the window opening
        drawUnlitQuad(unlit, vpMatrix, verticalQuad, w.x, w.sillY - 0.25f, w.z, yawDeg, 0f, 0f, 0.09f, w.width * 1.95f, w.height * 1.65f, 1f, textures.radialGlow, 0.44f, 0.62f, 0.98f, 0.15f * shimmer)
        // Gentle silver floor sheen
        drawUnlitQuad(unlit, vpMatrix, groundQuad, w.x, 0.032f, w.z, yawDeg, 0f, 0f, 1.42f, w.width * 1.45f, 1f, 2.25f, textures.radialGlow, 0.50f, 0.68f, 1.0f, 0.12f * shimmer)
    }

    /** Persistent low solid pile of broken materials matching the destroyed obstacle's construction. */
    fun drawObstacleDebris(lit: LitProgram, vpMatrix: FloatArray, o: ObstacleSim) {
        val yawDeg = o.rotY * (180f / PI.toFloat())
        val isRotated = abs(sin(o.rotY)) > 0.5f
        val lw = (if (isRotated) o.halfD else o.halfW) * 1.55f
        val ld = (if (isRotated) o.halfW else o.halfD) * 1.55f
        val j = ((o.id * 37) % 11 - 5) * 2.2f

        fun plank(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, tex: Int, r: Float, g: Float, b: Float, spec: Float, yD: Float, pD: Float = 0f, rD: Float = 0f) {
            drawLitBoxLocal(lit, vpMatrix, o.x, 0f, o.z, yawDeg, lx, ly, lz, sx, sy, sz, tex, r, g, b, spec, yD + j, pD, rD)
        }

        // Shared crushed splinter base mound
        plank(0f, 0.035f, 0f, lw * 0.92f, 0.065f, ld * 0.88f, textures.wood, 0.36f, 0.25f, 0.17f, 0.03f, 0f)

        when (o.kind) {
            ObstacleKind.SHELF -> {
                // Splintered oak shelf planks
                plank(-lw * 0.20f, 0.085f, -ld * 0.08f, lw * 0.66f, 0.048f, 0.14f, textures.wood, 0.58f, 0.42f, 0.28f, 0.05f, 18f, 6f, -9f)
                plank(lw * 0.18f, 0.105f, ld * 0.06f, lw * 0.58f, 0.046f, 0.13f, textures.wood, 0.52f, 0.37f, 0.24f, 0.05f, -24f, -7f, 11f)
                plank(0.02f, 0.145f, -0.02f, lw * 0.46f, 0.042f, 0.11f, textures.wood, 0.64f, 0.46f, 0.30f, 0.05f, 34f, 12f, 8f)
                plank(-lw * 0.08f, 0.07f, ld * 0.22f, lw * 0.38f, 0.038f, 0.09f, textures.wood, 0.46f, 0.33f, 0.22f, 0.04f, -46f, 4f, -5f)
                // Fallen torn books & parchment pages
                plank(-lw * 0.28f, 0.08f, ld * 0.18f, 0.16f, 0.06f, 0.20f, textures.white, 0.44f, 0.15f, 0.13f, 0.04f, 26f, 5f, 0f)
                plank(lw * 0.24f, 0.09f, -ld * 0.14f, 0.18f, 0.05f, 0.16f, textures.white, 0.20f, 0.26f, 0.36f, 0.04f, -32f, 0f, 7f)
                plank(0.06f, 0.11f, ld * 0.14f, 0.20f, 0.02f, 0.15f, heroTextures.linen, 0.78f, 0.70f, 0.54f, 0.02f, 14f, 8f, -6f)
                plank(-lw * 0.04f, 0.06f, -ld * 0.24f, 0.17f, 0.02f, 0.13f, heroTextures.linen, 0.74f, 0.66f, 0.50f, 0.02f, -19f, -4f, 4f)
            }
            ObstacleKind.CABINET -> {
                // Heavy shattered dark-oak wardrobe doors & boards
                plank(-lw * 0.18f, 0.095f, 0.02f, lw * 0.64f, 0.058f, 0.22f, textures.wood, 0.48f, 0.34f, 0.23f, 0.06f, 16f, 9f, -11f)
                plank(lw * 0.18f, 0.11f, -0.04f, lw * 0.60f, 0.054f, 0.20f, textures.wood, 0.54f, 0.38f, 0.26f, 0.06f, -22f, -8f, 13f)
                plank(0f, 0.16f, 0.01f, lw * 0.48f, 0.050f, 0.16f, textures.wood, 0.42f, 0.29f, 0.19f, 0.05f, 41f, 14f, 9f)
                plank(lw * 0.05f, 0.075f, ld * 0.24f, lw * 0.42f, 0.042f, 0.12f, textures.wood, 0.56f, 0.40f, 0.28f, 0.05f, -38f, 5f, -6f)
                // Bent wrought-iron strap hinges & gleaming brass door pulls
                plank(-lw * 0.12f, 0.13f, ld * 0.06f, lw * 0.44f, 0.026f, 0.048f, textures.iron, 0.40f, 0.38f, 0.36f, 0.48f, 22f, 10f, -14f)
                plank(lw * 0.16f, 0.145f, -ld * 0.02f, lw * 0.38f, 0.026f, 0.046f, textures.iron, 0.44f, 0.42f, 0.40f, 0.50f, -28f, -10f, 12f)
                plank(-0.08f, 0.09f, ld * 0.20f, 0.055f, 0.036f, 0.11f, heroTextures.plateSteel, 0.84f, 0.66f, 0.28f, 0.72f, 48f, 0f, 0f)
                plank(0.20f, 0.085f, ld * 0.16f, 0.055f, 0.036f, 0.11f, heroTextures.plateSteel, 0.82f, 0.64f, 0.26f, 0.70f, -18f, 6f, 0f)
            }
            ObstacleKind.WEAPON_RACK -> {
                // Cracked oak frame beams
                plank(-lw * 0.18f, 0.085f, 0f, lw * 0.68f, 0.062f, 0.11f, textures.wood, 0.54f, 0.38f, 0.25f, 0.05f, 20f, 7f, -10f)
                plank(lw * 0.16f, 0.105f, ld * 0.05f, lw * 0.62f, 0.056f, 0.10f, textures.wood, 0.48f, 0.34f, 0.22f, 0.05f, -26f, -8f, 12f)
                plank(0f, 0.145f, -0.02f, lw * 0.48f, 0.052f, 0.09f, textures.wood, 0.60f, 0.43f, 0.28f, 0.05f, 38f, 11f, 7f)
                // Snapped wooden spear shafts & chipped steel blade fragments
                plank(-0.14f, 0.125f, -0.06f, 0.56f, 0.036f, 0.036f, textures.wood, 0.50f, 0.36f, 0.24f, 0.05f, -44f, 12f, 8f)
                plank(0.18f, 0.13f, 0.08f, 0.48f, 0.036f, 0.036f, textures.wood, 0.46f, 0.32f, 0.20f, 0.05f, 52f, -10f, -6f)
                plank(0.06f, 0.165f, 0.04f, 0.34f, 0.022f, 0.068f, heroTextures.bladeSteel, 0.78f, 0.80f, 0.84f, 0.74f, 29f, 14f, -12f)
                plank(-0.22f, 0.095f, ld * 0.16f, 0.26f, 0.022f, 0.060f, heroTextures.bladeSteel, 0.72f, 0.74f, 0.78f, 0.70f, -35f, 4f, 6f)
                plank(lw * 0.22f, 0.085f, -ld * 0.14f, 0.18f, 0.032f, 0.044f, textures.iron, 0.54f, 0.50f, 0.44f, 0.56f, 15f, 0f, 10f)
            }
            ObstacleKind.TABLE -> {
                // Split tabletop oak planks & snapped trestle legs
                plank(-lw * 0.16f, 0.09f, -ld * 0.04f, lw * 0.62f, 0.054f, 0.20f, textures.wood, 0.64f, 0.46f, 0.30f, 0.07f, 14f, 8f, -10f)
                plank(lw * 0.16f, 0.105f, ld * 0.06f, lw * 0.58f, 0.052f, 0.18f, textures.wood, 0.58f, 0.41f, 0.27f, 0.07f, -21f, -6f, 12f)
                plank(-0.20f, 0.08f, ld * 0.22f, 0.36f, 0.072f, 0.072f, textures.wood, 0.48f, 0.34f, 0.22f, 0.04f, 46f, 0f, 6f)
                plank(0.22f, 0.085f, -ld * 0.18f, 0.34f, 0.072f, 0.072f, textures.wood, 0.48f, 0.34f, 0.22f, 0.04f, -38f, 4f, -5f)
                plank(0f, 0.15f, 0f, lw * 0.42f, 0.045f, 0.14f, textures.wood, 0.68f, 0.49f, 0.32f, 0.06f, 32f, 12f, 8f)
                // Tipped iron tankard & crumpled parchment
                plank(lw * 0.24f, 0.075f, ld * 0.18f, 0.10f, 0.095f, 0.13f, textures.iron, 0.62f, 0.58f, 0.52f, 0.52f, 24f, 78f, 0f)
                plank(-lw * 0.08f, 0.12f, ld * 0.12f, 0.24f, 0.02f, 0.18f, heroTextures.linen, 0.78f, 0.70f, 0.54f, 0.02f, -15f, 8f, -6f)
            }
            ObstacleKind.DOOR_STOREHOUSE -> {
                // Shattered wooden door planks, broken timber crossbars, and twisted strap hinge pieces
                plank(-lw * 0.18f, 0.075f, -ld * 0.04f, lw * 0.60f, 0.042f, 0.16f, textures.wood, 0.50f, 0.35f, 0.22f, 0.05f, 18f, 5f, -8f)
                plank(lw * 0.16f, 0.090f, ld * 0.05f, lw * 0.54f, 0.040f, 0.15f, textures.wood, 0.46f, 0.32f, 0.20f, 0.05f, -25f, -6f, 10f)
                plank(0f, 0.115f, 0f, lw * 0.44f, 0.038f, 0.12f, textures.wood, 0.54f, 0.38f, 0.24f, 0.05f, 36f, 10f, 6f)
                plank(-lw * 0.12f, 0.110f, ld * 0.08f, lw * 0.40f, 0.024f, 0.042f, textures.iron, 0.38f, 0.36f, 0.34f, 0.45f, 20f, 8f, -12f)
                plank(lw * 0.14f, 0.120f, -ld * 0.06f, lw * 0.36f, 0.024f, 0.040f, textures.iron, 0.38f, 0.36f, 0.34f, 0.45f, -30f, -8f, 10f)
            }
            ObstacleKind.GATE_STAIRS -> {
                // Heavy splintered double gate timbers and forged iron banding fragments
                plank(-lw * 0.20f, 0.085f, -ld * 0.05f, lw * 0.65f, 0.046f, 0.18f, textures.wood, 0.46f, 0.32f, 0.20f, 0.05f, 16f, 6f, -10f)
                plank(lw * 0.18f, 0.095f, ld * 0.06f, lw * 0.60f, 0.044f, 0.16f, textures.wood, 0.42f, 0.29f, 0.18f, 0.05f, -22f, -7f, 12f)
                plank(0f, 0.125f, 0f, lw * 0.48f, 0.042f, 0.14f, textures.wood, 0.50f, 0.35f, 0.22f, 0.05f, 40f, 12f, 8f)
                plank(0f, 0.135f, ld * 0.04f, lw * 0.52f, 0.026f, 0.045f, textures.iron, 0.40f, 0.38f, 0.36f, 0.50f, 12f, 6f, -8f)
                plank(-lw * 0.15f, 0.120f, -ld * 0.08f, lw * 0.38f, 0.024f, 0.042f, textures.iron, 0.42f, 0.40f, 0.38f, 0.52f, -34f, -10f, 14f)
            }
            ObstacleKind.CHEST -> {
                // Smashed chest lid, split planks, and popped iron corner hasps
                plank(-lw * 0.14f, 0.075f, -ld * 0.06f, lw * 0.58f, 0.040f, 0.16f, textures.wood, 0.56f, 0.38f, 0.24f, 0.06f, 20f, 6f, -8f)
                plank(lw * 0.15f, 0.085f, ld * 0.04f, lw * 0.52f, 0.038f, 0.15f, textures.wood, 0.52f, 0.36f, 0.22f, 0.06f, -26f, -7f, 11f)
                plank(0f, 0.105f, 0f, lw * 0.40f, 0.034f, 0.12f, textures.wood, 0.60f, 0.42f, 0.26f, 0.06f, 38f, 10f, 7f)
                plank(0.04f, 0.115f, ld * 0.12f, 0.14f, 0.022f, 0.055f, textures.iron, 0.78f, 0.64f, 0.28f, 0.65f, 15f, 0f, 0f)
            }
            else -> Unit
        }
    }

    /** Flat low pile of broken wood staves/slats and rusted iron bands left by smashed crates/barrels. */
    fun drawBrokenPropDebris(lit: LitProgram, vpMatrix: FloatArray, p: PropSim) {
        val yawDeg = p.rotY
        fun piece(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, tex: Int, r: Float, g: Float, b: Float, spec: Float, yD: Float, pD: Float = 0f, rD: Float = 0f) {
            drawLitBoxLocal(lit, vpMatrix, p.x, 0f, p.z, yawDeg, lx, ly, lz, sx, sy, sz, tex, r, g, b, spec, yD, pD, rD)
        }
        if (p.kind == PropKind.BARREL) {
            piece(-0.08f, 0.03f, 0.02f, 0.42f, 0.032f, 0.10f, textures.wood, 0.80f, 0.66f, 0.50f, 0.06f, 18f, 4f, -6f)
            piece(0.09f, 0.035f, -0.04f, 0.38f, 0.030f, 0.095f, textures.wood, 0.74f, 0.60f, 0.46f, 0.06f, -32f, -3f, 7f)
            piece(0.01f, 0.048f, 0.08f, 0.34f, 0.028f, 0.09f, textures.wood, 0.68f, 0.55f, 0.42f, 0.05f, 54f, 6f, 4f)
            piece(-0.02f, 0.040f, -0.02f, 0.44f, 0.022f, 0.042f, textures.iron, 0.46f, 0.44f, 0.42f, 0.42f, -14f, 0f, 5f)
            piece(0.06f, 0.032f, 0.06f, 0.36f, 0.020f, 0.038f, textures.iron, 0.44f, 0.42f, 0.40f, 0.40f, 68f, 3f, 0f)
        } else {
            piece(-0.07f, 0.032f, -0.03f, 0.46f, 0.032f, 0.12f, textures.wood, 0.76f, 0.62f, 0.46f, 0.05f, 22f, 4f, -5f)
            piece(0.08f, 0.038f, 0.05f, 0.42f, 0.030f, 0.11f, textures.wood, 0.70f, 0.56f, 0.42f, 0.05f, -28f, -4f, 6f)
            piece(0.0f, 0.052f, -0.01f, 0.36f, 0.026f, 0.10f, textures.wood, 0.64f, 0.52f, 0.38f, 0.04f, 62f, 7f, 3f)
            piece(-0.10f, 0.036f, 0.09f, 0.24f, 0.022f, 0.045f, textures.iron, 0.48f, 0.46f, 0.44f, 0.38f, -48f, 0f, 0f)
        }
    }
}

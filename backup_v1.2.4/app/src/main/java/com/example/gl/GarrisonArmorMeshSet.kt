package com.example.gl

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dedicated procedural 3D meshes for the starting medium armor set ([ArmorSetId.GARRISON_MAIL]):
 * worn dark-medieval riveted brigandine over quilted gambeson and rusted chainmail skirt/sleeves,
 * gothic visored sallet with flared tail, multi-lame rusted steel pauldrons, winged couters,
 * hourglass-cuff articulated gauntlets, and full plate leg harness (cuisses, poleyns, greaves,
 * laminated sabatons) with leather waist belt and twin dangling front straps.
 *
 * Left/right asymmetrical shells are authored explicitly with outward-pointing normals so
 * [HeroRenderer] never needs negative-scale mirroring (which would invert [LitProgram] normals).
 */
class GarrisonArmorMeshSet(
    val helmSallet: GlMesh,
    val neckCollar: GlMesh,
    val brigandineTorso: GlMesh,
    val brigandineFauld: GlMesh,
    val gambesonHipTab: GlMesh,
    val waistBelt: GlMesh,
    val beltStraps: GlMesh,
    val chainmailSkirt: GlMesh,
    val pauldronLeft: GlMesh,
    val pauldronRight: GlMesh,
    val gambesonSleeveCap: GlMesh,
    val couterLeft: GlMesh,
    val couterRight: GlMesh,
    val gauntlet: GlMesh,
    val cuisse: GlMesh,
    val poleynLeft: GlMesh,
    val poleynRight: GlMesh,
    val greave: GlMesh,
    val sabaton: GlMesh
) {
    fun dispose() {
        helmSallet.dispose()
        neckCollar.dispose()
        brigandineTorso.dispose()
        brigandineFauld.dispose()
        gambesonHipTab.dispose()
        waistBelt.dispose()
        beltStraps.dispose()
        chainmailSkirt.dispose()
        pauldronLeft.dispose()
        pauldronRight.dispose()
        gambesonSleeveCap.dispose()
        couterLeft.dispose()
        couterRight.dispose()
        gauntlet.dispose()
        cuisse.dispose()
        poleynLeft.dispose()
        poleynRight.dispose()
        greave.dispose()
        sabaton.dispose()
    }

    companion object {
        private const val TWO_PI = (PI * 2.0).toFloat()

        /** Exact UV V-band of the recessed sallet ocular groove (shared with GarrisonArmorTextures). */
        const val SALLET_SLIT_V_TOP = 0.562f
        const val SALLET_SLIT_V_BOT = 0.652f

        /** Grounded sole plane in ankle-local coordinates (pelvis 0.94 - thigh 0.44 - calf 0.425 - 0.075 = 0.000). */
        const val SABATON_SOLE_Y = -0.075f

        fun build(): GarrisonArmorMeshSet {
            val raw = buildRawMeshData()
            return GarrisonArmorMeshSet(
                helmSallet = GlMesh(raw.getValue("helmSallet")),
                neckCollar = GlMesh(raw.getValue("neckCollar")),
                brigandineTorso = GlMesh(raw.getValue("brigandineTorso")),
                brigandineFauld = GlMesh(raw.getValue("brigandineFauld")),
                gambesonHipTab = GlMesh(raw.getValue("gambesonHipTab")),
                waistBelt = GlMesh(raw.getValue("waistBelt")),
                beltStraps = GlMesh(raw.getValue("beltStraps")),
                chainmailSkirt = GlMesh(raw.getValue("chainmailSkirt")),
                pauldronLeft = GlMesh(raw.getValue("pauldronLeft")),
                pauldronRight = GlMesh(raw.getValue("pauldronRight")),
                gambesonSleeveCap = GlMesh(raw.getValue("gambesonSleeveCap")),
                couterLeft = GlMesh(raw.getValue("couterLeft")),
                couterRight = GlMesh(raw.getValue("couterRight")),
                gauntlet = GlMesh(raw.getValue("gauntlet")),
                cuisse = GlMesh(raw.getValue("cuisse")),
                poleynLeft = GlMesh(raw.getValue("poleynLeft")),
                poleynRight = GlMesh(raw.getValue("poleynRight")),
                greave = GlMesh(raw.getValue("greave")),
                sabaton = GlMesh(raw.getValue("sabaton"))
            )
        }

        /** Pure-Kotlin interleaved vertex arrays for all meshes (also used by JVM geometry tests). */
        internal fun buildRawMeshData(): Map<String, FloatArray> = mapOf(
            "helmSallet" to buildHelmSallet(),
            "neckCollar" to buildNeckCollar(),
            "brigandineTorso" to buildBrigandineTorso(),
            "brigandineFauld" to buildBrigandineFauld(),
            "gambesonHipTab" to buildGambesonHipTab(),
            "waistBelt" to buildWaistBelt(),
            "beltStraps" to buildBeltStraps(),
            "chainmailSkirt" to buildChainmailSkirt(),
            "pauldronLeft" to buildPauldron(sideSign = -1f),
            "pauldronRight" to buildPauldron(sideSign = 1f),
            "gambesonSleeveCap" to buildGambesonSleeveCap(),
            "couterLeft" to buildCouter(sideSign = -1f),
            "couterRight" to buildCouter(sideSign = 1f),
            "gauntlet" to buildGauntlet(),
            "cuisse" to buildCuisse(),
            "poleynLeft" to buildPoleyn(sideSign = -1f),
            "poleynRight" to buildPoleyn(sideSign = 1f),
            "greave" to buildGreave(),
            "sabaton" to buildSabaton()
        )

        // =====================================================================
        // Shared Surface Builder (smooth normals, optional real plate thickness)
        // =====================================================================

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun shapePow(v: Float, p: Float): Float =
            if (v >= 0f) v.pow(p) else -((-v).pow(p))

        private fun emitSurface(
            acc: VertexAcc,
            px: Array<FloatArray>,
            py: Array<FloatArray>,
            pz: Array<FloatArray>,
            wrapU: Boolean,
            uScale: Float = 1f,
            vScale: Float = 1f,
            flipNormals: Boolean = false,
            capBottom: FloatArray? = null,
            capTop: FloatArray? = null,
            shellThickness: Float = 0f,
            innerUVOffset: Float = 0f,
            vFlip: Boolean = true
        ) {
            val rows = px.size
            val cols = px[0].size
            val nx = Array(rows) { FloatArray(cols) }
            val ny = Array(rows) { FloatArray(cols) }
            val nz = Array(rows) { FloatArray(cols) }
            val nSign = if (flipNormals) -1f else 1f

            for (r in 0 until rows) {
                val rPrev = (r - 1).coerceAtLeast(0)
                val rNext = (r + 1).coerceAtMost(rows - 1)
                for (c in 0 until cols) {
                    val cPrev = if (wrapU) (c - 1 + cols) % cols else (c - 1).coerceAtLeast(0)
                    val cNext = if (wrapU) (c + 1) % cols else (c + 1).coerceAtMost(cols - 1)

                    val tyx = px[rNext][c] - px[rPrev][c]
                    val tyy = py[rNext][c] - py[rPrev][c]
                    val tyz = pz[rNext][c] - pz[rPrev][c]

                    val tax = px[r][cNext] - px[r][cPrev]
                    val tay = py[r][cNext] - py[r][cPrev]
                    val taz = pz[r][cNext] - pz[r][cPrev]

                    var cx = (tyy * taz - tyz * tay) * nSign
                    var cy = (tyz * tax - tyx * taz) * nSign
                    var cz = (tyx * tay - tyy * tax) * nSign
                    val len = sqrt(cx * cx + cy * cy + cz * cz)
                    if (len > 1e-6f) {
                        cx /= len; cy /= len; cz /= len
                    } else {
                        cx = 0f; cy = 1f; cz = 0f
                    }
                    nx[r][c] = cx; ny[r][c] = cy; nz[r][c] = cz
                }
            }

            val colSteps = if (wrapU) cols else cols - 1
            val colDenom = if (wrapU) cols.toFloat() else (cols - 1).coerceAtLeast(1).toFloat()
            val rowDenom = (rows - 1).coerceAtLeast(1).toFloat()

            fun tri(
                x0: Float, y0: Float, z0: Float, n0x: Float, n0y: Float, n0z: Float, u0: Float, v0: Float,
                x1: Float, y1: Float, z1: Float, n1x: Float, n1y: Float, n1z: Float, u1: Float, v1: Float,
                x2: Float, y2: Float, z2: Float, n2x: Float, n2y: Float, n2z: Float, u2: Float, v2: Float,
                reverse: Boolean
            ) {
                if (!reverse) {
                    acc.vert(x0, y0, z0, n0x, n0y, n0z, u0, v0)
                    acc.vert(x1, y1, z1, n1x, n1y, n1z, u1, v1)
                    acc.vert(x2, y2, z2, n2x, n2y, n2z, u2, v2)
                } else {
                    acc.vert(x0, y0, z0, n0x, n0y, n0z, u0, v0)
                    acc.vert(x2, y2, z2, n2x, n2y, n2z, u2, v2)
                    acc.vert(x1, y1, z1, n1x, n1y, n1z, u1, v1)
                }
            }

            // Outer surface
            for (r in 0 until rows - 1) {
                val rf0 = r / rowDenom
                val rf1 = (r + 1) / rowDenom
                val v0 = (if (vFlip) 1f - rf0 else rf0) * vScale
                val v1 = (if (vFlip) 1f - rf1 else rf1) * vScale
                for (c in 0 until colSteps) {
                    val cn = if (wrapU) (c + 1) % cols else c + 1
                    val u0 = (c / colDenom) * uScale
                    val u1 = ((c + 1) / colDenom) * uScale
                    tri(
                        px[r][c], py[r][c], pz[r][c], nx[r][c], ny[r][c], nz[r][c], u0, v0,
                        px[r][cn], py[r][cn], pz[r][cn], nx[r][cn], ny[r][cn], nz[r][cn], u1, v0,
                        px[r + 1][cn], py[r + 1][cn], pz[r + 1][cn], nx[r + 1][cn], ny[r + 1][cn], nz[r + 1][cn], u1, v1,
                        flipNormals
                    )
                    tri(
                        px[r][c], py[r][c], pz[r][c], nx[r][c], ny[r][c], nz[r][c], u0, v0,
                        px[r + 1][cn], py[r + 1][cn], pz[r + 1][cn], nx[r + 1][cn], ny[r + 1][cn], nz[r + 1][cn], u1, v1,
                        px[r + 1][c], py[r + 1][c], pz[r + 1][c], nx[r + 1][c], ny[r + 1][c], nz[r + 1][c], u0, v1,
                        flipNormals
                    )
                }
            }

            // Optional solid plate inner wall & stitched rim edges
            if (shellThickness > 1e-5f) {
                val ix = Array(rows) { r -> FloatArray(cols) { c -> px[r][c] - nx[r][c] * shellThickness } }
                val iy = Array(rows) { r -> FloatArray(cols) { c -> py[r][c] - ny[r][c] * shellThickness } }
                val iz = Array(rows) { r -> FloatArray(cols) { c -> pz[r][c] - nz[r][c] * shellThickness } }

                for (r in 0 until rows - 1) {
                    val rf0 = r / rowDenom
                    val rf1 = (r + 1) / rowDenom
                    val v0 = (if (vFlip) 1f - rf0 else rf0) * vScale
                    val v1 = (if (vFlip) 1f - rf1 else rf1) * vScale
                    for (c in 0 until colSteps) {
                        val cn = if (wrapU) (c + 1) % cols else c + 1
                        val u0 = (c / colDenom) * uScale + innerUVOffset
                        val u1 = ((c + 1) / colDenom) * uScale + innerUVOffset
                        tri(
                            ix[r][c], iy[r][c], iz[r][c], -nx[r][c], -ny[r][c], -nz[r][c], u0, v0,
                            ix[r][cn], iy[r][cn], iz[r][cn], -nx[r][cn], -ny[r][cn], -nz[r][cn], u1, v0,
                            ix[r + 1][cn], iy[r + 1][cn], iz[r + 1][cn], -nx[r + 1][cn], -ny[r + 1][cn], -nz[r + 1][cn], u1, v1,
                            !flipNormals
                        )
                        tri(
                            ix[r][c], iy[r][c], iz[r][c], -nx[r][c], -ny[r][c], -nz[r][c], u0, v0,
                            ix[r + 1][cn], iy[r + 1][cn], iz[r + 1][cn], -nx[r + 1][cn], -ny[r + 1][cn], -nz[r + 1][cn], u1, v1,
                            ix[r + 1][c], iy[r + 1][c], iz[r + 1][c], -nx[r + 1][c], -ny[r + 1][c], -nz[r + 1][c], u0, v1,
                            !flipNormals
                        )
                    }
                }
                // Bottom & top rolled rim lips (skip if capped)
                fun emitEdgeStrip(
                    rA: Int, cA0: Int, cA1: Int,
                    enx: Float, eny: Float, enz: Float,
                    rev: Boolean
                ) {
                    val u0 = (cA0 / colDenom) * uScale
                    val u1 = (cA1 / colDenom) * uScale
                    val cn = if (wrapU) cA1 % cols else cA1
                    tri(
                        px[rA][cA0], py[rA][cA0], pz[rA][cA0], enx, eny, enz, u0, 0f,
                        ix[rA][cA0], iy[rA][cA0], iz[rA][cA0], enx, eny, enz, u0, 0.04f,
                        ix[rA][cn], iy[rA][cn], iz[rA][cn], enx, eny, enz, u1, 0.04f,
                        rev
                    )
                    tri(
                        px[rA][cA0], py[rA][cA0], pz[rA][cA0], enx, eny, enz, u0, 0f,
                        ix[rA][cn], iy[rA][cn], iz[rA][cn], enx, eny, enz, u1, 0.04f,
                        px[rA][cn], py[rA][cn], pz[rA][cn], enx, eny, enz, u1, 0f,
                        rev
                    )
                }
                if (capBottom == null) {
                    for (c in 0 until colSteps) emitEdgeStrip(0, c, c + 1, 0f, -1f, 0f, flipNormals)
                }
                if (capTop == null) {
                    for (c in 0 until colSteps) emitEdgeStrip(rows - 1, c, c + 1, 0f, 1f, 0f, !flipNormals)
                }
                if (!wrapU) {
                    val lastC = cols - 1
                    for (r in 0 until rows - 1) {
                        val v0 = (r / rowDenom) * vScale
                        val v1 = ((r + 1) / rowDenom) * vScale
                        // c = 0 edge
                        tri(
                            px[r][0], py[r][0], pz[r][0], nx[r][0], ny[r][0], nz[r][0], 0f, v0,
                            px[r + 1][0], py[r + 1][0], pz[r + 1][0], nx[r + 1][0], ny[r + 1][0], nz[r + 1][0], 0f, v1,
                            ix[r + 1][0], iy[r + 1][0], iz[r + 1][0], nx[r + 1][0], ny[r + 1][0], nz[r + 1][0], 0.04f, v1,
                            flipNormals
                        )
                        tri(
                            px[r][0], py[r][0], pz[r][0], nx[r][0], ny[r][0], nz[r][0], 0f, v0,
                            ix[r + 1][0], iy[r + 1][0], iz[r + 1][0], nx[r + 1][0], ny[r + 1][0], nz[r + 1][0], 0.04f, v1,
                            ix[r][0], iy[r][0], iz[r][0], nx[r][0], ny[r][0], nz[r][0], 0.04f, v0,
                            flipNormals
                        )
                        // c = lastC edge
                        tri(
                            px[r][lastC], py[r][lastC], pz[r][lastC], nx[r][lastC], ny[r][lastC], nz[r][lastC], 1f, v0,
                            ix[r + 1][lastC], iy[r + 1][lastC], iz[r + 1][lastC], nx[r + 1][lastC], ny[r + 1][lastC], nz[r + 1][lastC], 0.96f, v1,
                            px[r + 1][lastC], py[r + 1][lastC], pz[r + 1][lastC], nx[r + 1][lastC], ny[r + 1][lastC], nz[r + 1][lastC], 1f, v1,
                            flipNormals
                        )
                        tri(
                            px[r][lastC], py[r][lastC], pz[r][lastC], nx[r][lastC], ny[r][lastC], nz[r][lastC], 1f, v0,
                            ix[r][lastC], iy[r][lastC], iz[r][lastC], nx[r][lastC], ny[r][lastC], nz[r][lastC], 0.96f, v0,
                            ix[r + 1][lastC], iy[r + 1][lastC], iz[r + 1][lastC], nx[r + 1][lastC], ny[r + 1][lastC], nz[r + 1][lastC], 0.96f, v1,
                            flipNormals
                        )
                    }
                }
            }

            if (capBottom != null && wrapU) {
                val cnx = capBottom[3]; val cny = capBottom[4]; val cnz = capBottom[5]
                val cv = if (vFlip) vScale else 0f
                for (c in 0 until cols) {
                    val cn = (c + 1) % cols
                    tri(
                        capBottom[0], capBottom[1], capBottom[2], cnx, cny, cnz, 0.5f, cv,
                        px[0][c], py[0][c], pz[0][c], cnx, cny, cnz, 0.5f, cv,
                        px[0][cn], py[0][cn], pz[0][cn], cnx, cny, cnz, 0.5f, cv,
                        flipNormals
                    )
                }
            }
            if (capTop != null && wrapU) {
                val last = rows - 1
                val cnx = capTop[3]; val cny = capTop[4]; val cnz = capTop[5]
                val cv = if (vFlip) 0f else vScale
                for (c in 0 until cols) {
                    val cn = (c + 1) % cols
                    tri(
                        capTop[0], capTop[1], capTop[2], cnx, cny, cnz, 0.5f, cv,
                        px[last][cn], py[last][cn], pz[last][cn], cnx, cny, cnz, 0.5f, cv,
                        px[last][c], py[last][c], pz[last][c], cnx, cny, cnz, 0.5f, cv,
                        flipNormals
                    )
                }
            }
        }

        private class LoftRow(
            val y: Float,
            val rx: Float,
            val rzFront: Float,
            val rzBack: Float = rzFront,
            val offsetZ: Float = 0f,
            val squareness: Float = 0f,
            val yFrontDelta: Float = 0f,
            val yBackDelta: Float = 0f,
            val keelFront: Float = 0f,
            val keelBack: Float = 0f,
            val pecBulge: Float = 0f
        )

        private fun buildSimpleLoft(
            raw: List<LoftRow>,
            cols: Int,
            uScale: Float = 1f,
            vScale: Float = 1f,
            capBottom: Boolean = true,
            capTop: Boolean = true,
            shellThickness: Float = 0f,
            innerUVOffset: Float = 0f,
            bottomNotch: ((angle: Float) -> Float)? = null
        ): FloatArray {
            val rows = raw.size
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }
            for (r in 0 until rows) {
                val row = raw[r]
                val bottomWeight = if (r == 0) 1f else if (r == 1) 0.35f else 0f
                for (c in 0 until cols) {
                    val a = (c.toFloat() / cols) * TWO_PI
                    val ca = cos(a)
                    val sa = sin(a)
                    val sq = row.squareness
                    val sx = if (sq > 0f) shapePow(ca, 1f - sq * 0.45f) else ca
                    val sz = if (sq > 0f) shapePow(sa, 1f - sq * 0.45f) else sa
                    val rz = if (sa >= 0f) row.rzFront else row.rzBack
                    val x = sx * row.rx
                    var z = row.offsetZ + sz * rz
                    var y = row.y
                    if (sa > 0f && row.yFrontDelta != 0f) y += row.yFrontDelta * sa.pow(1.45f)
                    if (sa < 0f && row.yBackDelta != 0f) y += row.yBackDelta * (-sa).pow(1.35f)
                    if (row.keelFront > 0f && sa > 0.12f) {
                        val ridge = (1f - (abs(ca) / 0.40f)).coerceIn(0f, 1f)
                        z += row.keelFront * sa * ridge * ridge
                    }
                    if (row.keelBack > 0f && sa < -0.12f) {
                        val ridge = (1f - (abs(ca) / 0.32f)).coerceIn(0f, 1f)
                        z -= row.keelBack * (-sa) * ridge * ridge
                    }
                    if (row.pecBulge > 0f && sa > 0.18f) {
                        val lobe = sin((abs(ca) * 0.90f).coerceIn(0f, 1f) * PI.toFloat())
                        val center = abs(ca).coerceIn(0f, 0.28f) / 0.28f
                        z += row.pecBulge * sa * (0.35f + 0.65f * lobe) * (0.78f + 0.22f * center)
                    }
                    if (bottomNotch != null && bottomWeight > 0f) {
                        y += bottomNotch(a) * bottomWeight
                    }
                    px[r][c] = x
                    py[r][c] = y
                    pz[r][c] = z
                }
            }
            val acc = VertexAcc(rows * cols * 12 * 8)
            val botCap = if (capBottom) floatArrayOf(0f, raw.first().y, raw.first().offsetZ, 0f, -1f, 0f) else null
            val topCap = if (capTop) floatArrayOf(0f, raw.last().y + 0.002f, raw.last().offsetZ, 0f, 1f, 0f) else null
            emitSurface(
                acc, px, py, pz, wrapU = true,
                uScale = uScale, vScale = vScale,
                capBottom = botCap, capTop = topCap,
                shellThickness = shellThickness,
                innerUVOffset = innerUVOffset
            )
            return acc.toArray()
        }

        // =====================================================================
        // 1. Gothic Visored Sallet (15 explicit rings aligned to salletSteel UV)
        // =====================================================================

        private fun buildHelmSallet(): FloatArray {
            // Head local space: chin y = 0.00, eyes y = 0.144, crown y = 0.245, +Z front, -Z back.
            // 15 rows -> v(r) = 1 - r / 14; rows 5..6 sit at v = 0.643..0.571 (recessed eye-slit).
            val specs = arrayOf(
                // ySide, rx,   rzF,   rzB,   yFront,  yBack,   combH, keelF,  visorInset
                floatArrayOf(0.056f, 0.152f, 0.168f, 0.232f, 0.050f, 0.006f, 0.002f, 0.014f, 0.000f), // r0: flared rim & tail
                floatArrayOf(0.078f, 0.136f, 0.158f, 0.194f, 0.074f, 0.032f, 0.002f, 0.016f, 0.000f), // r1: lower brim bevel
                floatArrayOf(0.104f, 0.124f, 0.150f, 0.162f, 0.102f, 0.066f, 0.003f, 0.017f, 0.000f), // r2: visor lower cheek
                floatArrayOf(0.124f, 0.120f, 0.146f, 0.146f, 0.124f, 0.102f, 0.004f, 0.016f, 0.000f), // r3: visor upper cheek
                floatArrayOf(0.136f, 0.119f, 0.144f, 0.139f, 0.135f, 0.126f, 0.005f, 0.015f, 0.000f), // r4: ocular lower lip
                floatArrayOf(0.144f, 0.118f, 0.141f, 0.136f, 0.142f, 0.140f, 0.005f, 0.010f, 0.018f), // r5: ocular groove bot
                floatArrayOf(0.152f, 0.118f, 0.141f, 0.135f, 0.150f, 0.152f, 0.006f, 0.010f, 0.018f), // r6: ocular groove top
                floatArrayOf(0.160f, 0.120f, 0.148f, 0.134f, 0.160f, 0.164f, 0.008f, 0.015f, -0.004f),// r7: overhanging brow
                floatArrayOf(0.178f, 0.117f, 0.134f, 0.133f, 0.178f, 0.184f, 0.011f, 0.012f, 0.000f), // r8: brow bevel
                floatArrayOf(0.202f, 0.112f, 0.126f, 0.129f, 0.202f, 0.208f, 0.014f, 0.010f, 0.000f), // r9: lower skull
                floatArrayOf(0.228f, 0.104f, 0.116f, 0.121f, 0.228f, 0.232f, 0.016f, 0.009f, 0.000f), // r10: mid skull
                floatArrayOf(0.254f, 0.090f, 0.101f, 0.106f, 0.254f, 0.256f, 0.017f, 0.007f, 0.000f), // r11: upper skull
                floatArrayOf(0.276f, 0.070f, 0.080f, 0.084f, 0.276f, 0.277f, 0.015f, 0.005f, 0.000f), // r12: crown curve
                floatArrayOf(0.294f, 0.044f, 0.052f, 0.055f, 0.294f, 0.294f, 0.010f, 0.003f, 0.000f), // r13: near apex
                floatArrayOf(0.305f, 0.016f, 0.020f, 0.022f, 0.305f, 0.305f, 0.004f, 0.001f, 0.000f)  // r14: apex ring
            )
            val rows = specs.size
            val cols = 42
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }

            for (r in 0 until rows) {
                val s = specs[r]
                val ySide = s[0]; val rx = s[1]; val rzF = s[2]; val rzB = s[3]
                val yFront = s[4]; val yBack = s[5]; val combH = s[6]; val keelF = s[7]; val inset = s[8]
                for (c in 0 until cols) {
                    val a = (c.toFloat() / cols) * TWO_PI
                    val ca = cos(a)
                    val sa = sin(a)
                    val frontW = if (sa > 0f) sa.pow(1.45f) else 0f
                    val backW = if (sa < 0f) (-sa).pow(1.30f) else 0f

                    val sq = if (r <= 7) 0.24f else 0.12f
                    val sx = shapePow(ca, 1f - sq * 0.40f)
                    val sz = shapePow(sa, 1f - sq * 0.40f)
                    var rz = if (sa >= 0f) rzF else rzB
                    val x = sx * rx
                    var z = sz * rz - 0.005f
                    var y = lerp(ySide, yFront, frontW)
                    y = lerp(y, yBack, backW)

                    // Pointed front visor prow
                    if (sa > 0.10f) {
                        val prow = (1f - abs(ca) / 0.48f).coerceIn(0f, 1f)
                        z += keelF * sa * prow * prow
                    }
                    // Slight gothic medial crest/comb running front-to-back over crown & down rear tail
                    val crestMask = (1f - abs(ca) / 0.22f).coerceIn(0f, 1f)
                    val crest = crestMask * crestMask
                    y += combH * crest * smoothstep(7f, 12f, r.toFloat())
                    if (sa < -0.15f) {
                        z -= combH * 0.65f * crest * (-sa) * (1f - smoothstep(11f, 14f, r.toFloat()))
                    }

                    // Recessed ocular eye-slit across front face (leaving tiny central steel bridge intact)
                    if (inset != 0f && sa > 0.25f) {
                        val slitSpan = smoothstep(0.26f, 0.46f, sa)
                        val bridge = 1f - smoothstep(0.02f, 0.08f, abs(ca))
                        val slitMask = slitSpan * (1f - bridge * 0.72f)
                        z -= inset * slitMask
                    }
                    px[r][c] = x
                    py[r][c] = y
                    pz[r][c] = z
                }
            }
            val acc = VertexAcc(rows * cols * 14 * 8)
            emitSurface(
                acc, px, py, pz, wrapU = true,
                capBottom = null,
                capTop = floatArrayOf(0f, 0.312f, -0.005f, 0f, 1f, 0f),
                shellThickness = 0.0055f,
                innerUVOffset = 0.5f // map inside faces to the dark back of the sallet texture (not the eye-slit)
            )
            return acc.toArray()
        }

        // =====================================================================
        // 2. High Padded Quilted Gambeson Neck Collar
        // =====================================================================

        private fun buildNeckCollar(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.032f, rx = 0.114f, rzFront = 0.106f, rzBack = 0.108f),
                LoftRow(-0.006f, rx = 0.110f, rzFront = 0.104f, rzBack = 0.105f),
                LoftRow(0.014f, rx = 0.098f, rzFront = 0.093f, rzBack = 0.095f), // lower quilted fold groove
                LoftRow(0.036f, rx = 0.107f, rzFront = 0.102f, rzBack = 0.103f), // mid puffy roll
                LoftRow(0.058f, rx = 0.095f, rzFront = 0.091f, rzBack = 0.093f), // upper fold groove
                LoftRow(0.078f, rx = 0.104f, rzFront = 0.099f, rzBack = 0.100f), // top rolled edge
                LoftRow(0.098f, rx = 0.090f, rzFront = 0.088f, rzBack = 0.090f),
                LoftRow(0.106f, rx = 0.074f, rzFront = 0.074f, rzBack = 0.076f)
            ),
            cols = 28,
            uScale = 1.4f,
            vScale = 0.55f,
            capBottom = false,
            capTop = true
        )

        // =====================================================================
        // 3. Fitted Riveted Dark Leather Brigandine Cuirass
        // =====================================================================

        private fun buildBrigandineTorso(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.018f, rx = 0.194f, rzFront = 0.150f, rzBack = 0.140f, squareness = 0.34f),
                LoftRow(0.040f, rx = 0.191f, rzFront = 0.150f, rzBack = 0.139f, offsetZ = 0.002f, squareness = 0.35f), // cinched waist
                LoftRow(0.110f, rx = 0.200f, rzFront = 0.158f, rzBack = 0.145f, offsetZ = 0.006f, squareness = 0.36f, keelFront = 0.008f),
                LoftRow(0.180f, rx = 0.214f, rzFront = 0.168f, rzBack = 0.152f, offsetZ = 0.009f, squareness = 0.38f, keelFront = 0.012f),
                LoftRow(0.255f, rx = 0.228f, rzFront = 0.176f, rzBack = 0.160f, offsetZ = 0.012f, squareness = 0.40f, keelFront = 0.014f, pecBulge = 0.014f),
                LoftRow(0.330f, rx = 0.242f, rzFront = 0.182f, rzBack = 0.166f, offsetZ = 0.015f, squareness = 0.42f, keelFront = 0.013f, pecBulge = 0.022f),
                LoftRow(0.405f, rx = 0.246f, rzFront = 0.182f, rzBack = 0.166f, offsetZ = 0.016f, squareness = 0.42f, keelFront = 0.009f, pecBulge = 0.024f),
                LoftRow(0.468f, rx = 0.228f, rzFront = 0.160f, rzBack = 0.156f, offsetZ = 0.010f, squareness = 0.34f, yFrontDelta = -0.020f),
                LoftRow(0.512f, rx = 0.166f, rzFront = 0.128f, rzBack = 0.132f, offsetZ = 0.005f, squareness = 0.24f, yFrontDelta = -0.022f),
                LoftRow(0.530f, rx = 0.118f, rzFront = 0.104f, rzBack = 0.108f, offsetZ = 0.004f, squareness = 0.16f, yFrontDelta = -0.014f)
            ),
            cols = 40,
            uScale = 1.0f,
            vScale = 1.0f,
            capBottom = true,
            capTop = true
        )

        // =====================================================================
        // 4. Short Jagged Tattered Brigandine Fauld / Tasset Skirt
        // =====================================================================

        private fun buildBrigandineFauld(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.088f, rx = 0.244f, rzFront = 0.186f, rzBack = 0.194f, squareness = 0.34f, yFrontDelta = -0.014f),
                LoftRow(-0.032f, rx = 0.228f, rzFront = 0.174f, rzBack = 0.180f, squareness = 0.35f, yFrontDelta = -0.006f),
                LoftRow(0.032f, rx = 0.212f, rzFront = 0.162f, rzBack = 0.164f, squareness = 0.35f),
                LoftRow(0.098f, rx = 0.200f, rzFront = 0.154f, rzBack = 0.150f, squareness = 0.34f)
            ),
            cols = 48,
            uScale = 1.0f,
            vScale = 0.36f,
            capBottom = false,
            capTop = false,
            shellThickness = 0.006f,
            bottomNotch = { a ->
                // Center-front V-split where dangling leather belt straps fall, plus uneven tattered leather notches
                val frontDist = abs(angleDelta(a, (PI * 0.5).toFloat()))
                val centerSplit = (1f - smoothstep(0.04f, 0.28f, frontDist)) * 0.038f
                val tatter = (sin(a * 9f + 0.4f) * 0.014f + sin(a * 15f - 1.1f) * 0.009f + cos(a * 5f + 0.9f) * 0.007f)
                centerSplit + tatter
            }
        )

        private fun angleDelta(a: Float, b: Float): Float {
            var d = (a - b) % TWO_PI
            if (d > PI) d -= TWO_PI
            if (d < -PI) d += TWO_PI
            return d
        }

        // =====================================================================
        // 5. Asymmetric Peeking Quilted Gambeson Hem Tab (Wearer's Left / +X)
        // =====================================================================

        private fun buildGambesonHipTab(): FloatArray {
            val rows = 6
            val cols = 16
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }
            val aStart = 0.08f
            val aEnd = 1.38f // viewer's right front hip (+X, +Z), matching reference photo
            for (r in 0 until rows) {
                val rf = r / (rows - 1f)
                val y = lerp(-0.152f, -0.022f, rf)
                val rx = lerp(0.244f, 0.224f, rf)
                val rz = lerp(0.186f, 0.170f, rf)
                val pExp = 1f - 0.35f * 0.45f
                for (c in 0 until cols) {
                    val cf = c / (cols - 1f)
                    val a = lerp(aStart, aEnd, cf)
                    val droop = (1f - rf) * (sin(cf * PI.toFloat()) * -0.010f)
                    px[r][c] = shapePow(cos(a), pExp) * rx
                    py[r][c] = y + droop
                    pz[r][c] = shapePow(sin(a), pExp) * rz
                }
            }
            val acc = VertexAcc(rows * cols * 12 * 8)
            emitSurface(acc, px, py, pz, wrapU = false, uScale = 0.7f, vScale = 0.45f, shellThickness = 0.005f)
            return acc.toArray()
        }

        // =====================================================================
        // 6. Worn Leather Waist Belt & Twin Dangling Asymmetric Strap Tails
        // =====================================================================

        private fun buildWaistBelt(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(0.068f, rx = 0.203f, rzFront = 0.158f, rzBack = 0.154f, squareness = 0.35f, yFrontDelta = -0.014f),
                LoftRow(0.078f, rx = 0.210f, rzFront = 0.166f, rzBack = 0.160f, squareness = 0.35f, yFrontDelta = -0.014f),
                LoftRow(0.118f, rx = 0.210f, rzFront = 0.166f, rzBack = 0.159f, squareness = 0.35f, yFrontDelta = -0.012f),
                LoftRow(0.128f, rx = 0.202f, rzFront = 0.158f, rzBack = 0.153f, squareness = 0.35f, yFrontDelta = -0.012f)
            ),
            cols = 36,
            uScale = 2.0f,
            vScale = 0.28f,
            capBottom = false,
            capTop = false
        )

        private fun buildBeltStraps(): FloatArray {
            val acc = VertexAcc(64 * 8 * 4)
            // Primary dangling leather strap tongue falling slightly right-of-center (x ≈ -0.016)
            addCurvedStrap(
                acc,
                cxTop = -0.012f, cyTop = 0.088f, czTop = 0.172f,
                cxBot = -0.022f, cyBot = -0.118f, czBot = 0.194f,
                halfWTop = 0.018f, halfWBot = 0.015f,
                thickness = 0.008f, bowZ = 0.010f
            )
            // Secondary knotted/swept strap tongue angling toward wearer's left (+X)
            addCurvedStrap(
                acc,
                cxTop = 0.048f, cyTop = 0.084f, czTop = 0.170f,
                cxBot = 0.116f, cyBot = -0.088f, czBot = 0.174f,
                halfWTop = 0.016f, halfWBot = 0.012f,
                thickness = 0.007f, bowZ = 0.012f
            )
            return acc.toArray()
        }

        private fun addCurvedStrap(
            acc: VertexAcc,
            cxTop: Float, cyTop: Float, czTop: Float,
            cxBot: Float, cyBot: Float, czBot: Float,
            halfWTop: Float, halfWBot: Float,
            thickness: Float,
            bowZ: Float
        ) {
            val segs = 6
            val rows = segs + 1
            val cols = 2
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }
            for (r in 0 until rows) {
                val t = r / segs.toFloat() // 0 = bottom, 1 = top
                val cx = lerp(cxBot, cxTop, t)
                val cy = lerp(cyBot, cyTop, t)
                val cz = lerp(czBot, czTop, t) + sin(t * PI.toFloat()) * bowZ
                val hw = lerp(halfWBot, halfWTop, t)
                // Taper bottom tip slightly like a cut leather strap end
                val tipMul = if (r == 0) 0.55f else 1f
                // c = 0 at +X, c = 1 at -X so cross(ty=+Y, ta=-X) = +Z outward
                px[r][0] = cx + hw * tipMul
                px[r][1] = cx - hw * tipMul
                py[r][0] = cy; py[r][1] = cy
                pz[r][0] = cz; pz[r][1] = cz
            }
            emitSurface(acc, px, py, pz, wrapU = false, uScale = 0.25f, vScale = 0.9f, shellThickness = thickness)
        }

        // =====================================================================
        // 7. Long Rusted Chainmail Haubergeon Skirt (mid-thigh, wavy hem)
        // =====================================================================

        private fun buildChainmailSkirt(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.352f, rx = 0.262f, rzFront = 0.200f, rzBack = 0.214f, squareness = 0.32f),
                LoftRow(-0.245f, rx = 0.248f, rzFront = 0.190f, rzBack = 0.204f, squareness = 0.34f),
                LoftRow(-0.130f, rx = 0.232f, rzFront = 0.176f, rzBack = 0.190f, squareness = 0.35f),
                LoftRow(-0.025f, rx = 0.214f, rzFront = 0.162f, rzBack = 0.172f, squareness = 0.35f),
                LoftRow(0.055f, rx = 0.198f, rzFront = 0.148f, rzBack = 0.148f, squareness = 0.34f)
            ),
            cols = 44,
            uScale = 2.0f,
            vScale = 0.88f,
            capBottom = false,
            capTop = false,
            shellThickness = 0.005f,
            bottomNotch = { a ->
                // Subtle ragged scalloped mail hem
                sin(a * 14f + 0.3f) * 0.010f + cos(a * 7f - 0.8f) * 0.007f
            }
        )

        // =====================================================================
        // 8. Multi-Lame Rounded Steel Pauldron (true mirrored pair)
        // =====================================================================

        private fun buildPauldron(sideSign: Float): FloatArray {
            // Shoulder-local space: origin at shoulder joint, outer direction is sideSign * X.
            // 3 distinct overlapping curved steel lames built into the vertical profile.
            // Columns span from rear-inner (-1.45 rad) through outer (0) to front-inner (+1.45 rad).
            val cols = 28
            // Each lame row: (yOuter, rOut, rZ, inwardOffsetX, spanAngle, lameDropInner)
            val profile = arrayOf(
                // Lower lame (3rd plate)
                floatArrayOf(-0.142f, 0.118f, 0.106f, 0.010f, 1.08f, 0.028f),
                floatArrayOf(-0.096f, 0.122f, 0.110f, 0.008f, 1.18f, 0.018f),
                floatArrayOf(-0.088f, 0.114f, 0.104f, 0.006f, 1.20f, 0.014f), // tucked under mid lame
                // Mid lame (2nd plate)
                floatArrayOf(-0.092f, 0.128f, 0.118f, 0.004f, 1.32f, 0.022f),
                floatArrayOf(-0.038f, 0.132f, 0.124f, 0.000f, 1.44f, 0.014f),
                floatArrayOf(-0.028f, 0.124f, 0.118f, -0.004f, 1.48f, 0.010f), // tucked under main cop
                // Top domed main shoulder cop (1st plate)
                floatArrayOf(-0.032f, 0.138f, 0.134f, -0.008f, 1.62f, 0.016f),
                floatArrayOf(0.018f, 0.132f, 0.134f, -0.020f, 1.72f, 0.008f),
                floatArrayOf(0.062f, 0.108f, 0.116f, -0.038f, 1.78f, 0.002f),
                floatArrayOf(0.092f, 0.070f, 0.082f, -0.060f, 1.78f, -0.004f),
                floatArrayOf(0.108f, 0.026f, 0.036f, -0.082f, 1.70f, -0.008f)
            )
            val rows = profile.size
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }

            for (r in 0 until rows) {
                val p = profile[r]
                val yBase = p[0]; val rOut = p[1]; val rZ = p[2]
                val inOff = p[3]; val span = p[4]; val dropIn = p[5]
                for (c in 0 until cols) {
                    val cf = c / (cols - 1f)
                    val a = lerp(-span, span, cf) // 0 = pure outer side, ±span = front/rear edges
                    val ca = cos(a)
                    val sa = sin(a)
                    val edgeF = abs(a) / span
                    val x = sideSign * (inOff + ca * rOut)
                    val z = sa * rZ
                    // Gently arch the bottom rim slightly upward at front & rear for classic rounded silhouette
                    val y = yBase + dropIn * edgeF * edgeF
                    px[r][c] = x
                    py[r][c] = y
                    pz[r][c] = z
                }
            }
            val acc = VertexAcc(rows * cols * 14 * 8)
            emitSurface(
                acc, px, py, pz, wrapU = false,
                uScale = 0.85f, vScale = 0.72f,
                flipNormals = sideSign < 0f,
                shellThickness = 0.006f
            )
            return acc.toArray()
        }

        // =====================================================================
        // 9. Padded Gambeson Upper-Arm Sleeve Peek (under pauldron rim)
        // =====================================================================

        private fun buildGambesonSleeveCap(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.155f, rx = 0.092f, rzFront = 0.096f, rzBack = 0.094f),
                LoftRow(-0.115f, rx = 0.100f, rzFront = 0.104f, rzBack = 0.102f),
                LoftRow(-0.045f, rx = 0.100f, rzFront = 0.104f, rzBack = 0.102f),
                LoftRow(0.025f, rx = 0.094f, rzFront = 0.098f, rzBack = 0.096f)
            ),
            cols = 24,
            uScale = 1.0f,
            vScale = 0.45f,
            capBottom = false,
            capTop = false
        )

        // =====================================================================
        // 10. Winged Pointed Steel Elbow Couter (true mirrored pair)
        // =====================================================================

        private fun buildCouter(sideSign: Float): FloatArray {
            // Elbow-local space: origin at elbow joint.
            // Main cupped shell covers outer (+sideSign*X) & rear (-Z) elbow with a crisp pointed apex
            // and a fanned rounded wing sweeping slightly toward the front-outer side.
            val cols = 26
            val rows = 9
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }

            for (r in 0 until rows) {
                val rf = r / (rows - 1f) // 0 = bottom, 1 = top
                val yf = (rf - 0.5f) * 2f // -1..+1
                val bell = cos(yf * PI.toFloat() * 0.46f)
                val y = yf * 0.078f
                val rBase = 0.068f + 0.022f * bell
                for (c in 0 until cols) {
                    val cf = c / (cols - 1f)
                    // Sweep around rear (-Z) -> outer (sideSign*X) -> front-side (+Z)
                    val a = lerp(-1.85f, 1.35f, cf)
                    val ca = cos(a)
                    val sa = sin(a)
                    // Pointed outer-rear elbow cone at a ≈ -0.65 (outer + rear)
                    val apexDist = abs(a - (-0.65f))
                    val apex = (1f - (apexDist / 0.95f)).coerceIn(0f, 1f)
                    val pointBulge = apex * apex * (1f - abs(yf)).pow(1.4f) * 0.042f
                    // Distinctive diamond/fan side wing flaring outward at front-side (a ≈ +0.95)
                    val wingDist = abs(a - 0.95f)
                    val wing = (1f - (wingDist / 0.65f)).coerceIn(0f, 1f)
                    val wingFlare = wing * wing * bell * 0.028f
                    val rad = rBase + pointBulge + wingFlare
                    px[r][c] = sideSign * ca * rad
                    py[r][c] = y * (0.85f + 0.25f * wing)
                    pz[r][c] = sa * rad - 0.008f
                }
            }
            val acc = VertexAcc(rows * cols * 14 * 8)
            emitSurface(
                acc, px, py, pz, wrapU = false,
                uScale = 0.55f, vScale = 0.45f,
                flipNormals = sideSign < 0f,
                shellThickness = 0.0055f
            )
            return acc.toArray()
        }

        // =====================================================================
        // 11. Hourglass Flared-Cuff Articulated Steel Gauntlet
        // =====================================================================

        private fun buildGauntlet(): FloatArray = buildSimpleLoft(
            raw = listOf(
                // Articulated armored fingers & metacarpal lames (y = -0.104..0.00)
                LoftRow(-0.104f, rx = 0.040f, rzFront = 0.044f, rzBack = 0.042f, squareness = 0.46f),
                LoftRow(-0.088f, rx = 0.048f, rzFront = 0.056f, rzBack = 0.050f, squareness = 0.50f),
                LoftRow(-0.078f, rx = 0.045f, rzFront = 0.052f, rzBack = 0.048f, squareness = 0.48f), // finger lame step
                LoftRow(-0.068f, rx = 0.053f, rzFront = 0.061f, rzBack = 0.055f, squareness = 0.50f),
                LoftRow(-0.056f, rx = 0.049f, rzFront = 0.057f, rzBack = 0.052f, squareness = 0.48f), // knuckle step
                LoftRow(-0.044f, rx = 0.057f, rzFront = 0.066f, rzBack = 0.058f, squareness = 0.52f, keelFront = 0.006f), // knuckle ridge
                LoftRow(-0.018f, rx = 0.056f, rzFront = 0.064f, rzBack = 0.057f, squareness = 0.46f), // metacarpal plate
                // Pinched wrist waist (hourglass silhouette)
                LoftRow(0.016f, rx = 0.051f, rzFront = 0.054f, rzBack = 0.053f, squareness = 0.34f),
                // Flared bell steel cuff rising over lower chainmail forearm
                LoftRow(0.058f, rx = 0.057f, rzFront = 0.061f, rzBack = 0.059f, squareness = 0.30f),
                LoftRow(0.108f, rx = 0.064f, rzFront = 0.068f, rzBack = 0.066f, squareness = 0.28f),
                LoftRow(0.156f, rx = 0.068f, rzFront = 0.072f, rzBack = 0.070f, squareness = 0.26f, yFrontDelta = 0.012f),
                LoftRow(0.166f, rx = 0.071f, rzFront = 0.075f, rzBack = 0.073f, squareness = 0.26f, yFrontDelta = 0.012f) // rolled rim
            ),
            cols = 28,
            uScale = 0.72f,
            vScale = 0.68f,
            capBottom = true,
            capTop = false,
            shellThickness = 0.0045f
        )

        // =====================================================================
        // 12. Contoured Steel Cuisse (Thigh Plate with front medial keel)
        // =====================================================================

        private fun buildCuisse(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.420f, rx = 0.082f, rzFront = 0.090f, rzBack = 0.072f, squareness = 0.20f, keelFront = 0.012f),
                LoftRow(-0.345f, rx = 0.094f, rzFront = 0.104f, rzBack = 0.082f, offsetZ = 0.004f, squareness = 0.22f, keelFront = 0.014f),
                LoftRow(-0.255f, rx = 0.106f, rzFront = 0.116f, rzBack = 0.094f, offsetZ = 0.006f, squareness = 0.24f, keelFront = 0.014f),
                LoftRow(-0.160f, rx = 0.114f, rzFront = 0.124f, rzBack = 0.104f, offsetZ = 0.005f, squareness = 0.24f, keelFront = 0.011f),
                LoftRow(-0.085f, rx = 0.114f, rzFront = 0.122f, rzBack = 0.106f, offsetZ = 0.003f, squareness = 0.22f, keelFront = 0.008f)
            ),
            cols = 28,
            uScale = 0.85f,
            vScale = 0.78f,
            capBottom = false,
            capTop = false
        )

        // =====================================================================
        // 13. Domed Steel Poleyn (Knee Cop with outer fan wing & lames)
        // =====================================================================

        private fun buildPoleyn(sideSign: Float): FloatArray {
            // Knee-local space: origin at knee joint, +Z front, sideSign * X outer knee.
            val cols = 28
            val rows = 11
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }
            // Vertical profile: lower lame -> recessed seam -> central domed cop -> recessed seam -> upper lame
            val yVals = floatArrayOf(-0.100f, -0.074f, -0.064f, -0.048f, -0.022f, 0.000f, 0.022f, 0.048f, 0.064f, 0.074f, 0.100f)
            val rVals = floatArrayOf(0.082f, 0.088f, 0.082f, 0.096f, 0.108f, 0.114f, 0.108f, 0.096f, 0.082f, 0.090f, 0.084f)
            val wingMul = floatArrayOf(0.0f, 0.15f, 0.35f, 0.78f, 1.00f, 1.00f, 1.00f, 0.78f, 0.35f, 0.15f, 0.0f)

            for (r in 0 until rows) {
                val y = yVals[r]
                val rBase = rVals[r]
                val wm = wingMul[r]
                val centerY = (1f - abs(y) / 0.105f).coerceIn(0f, 1f)
                for (c in 0 until cols) {
                    val cf = c / (cols - 1f)
                    // Sweep from outer-rear (-0.55) -> outer (0) -> front (+PI/2) -> inner (+2.65)
                    val a = lerp(-0.55f, 2.68f, cf)
                    val ca = cos(a)
                    val sa = sin(a)
                    // Prominent rounded front knee dome centered at a = PI/2 (+Z)
                    val frontDist = abs(a - (PI * 0.5).toFloat())
                    val dome = exp((-frontDist * frontDist * 1.9f).toDouble()).toFloat() * centerY.pow(1.2f)
                    // Slight vertical medial keel
                    val keel = (1f - (frontDist / 0.42f)).coerceIn(0f, 1f) * centerY * 0.010f
                    // Outer heart/fan-shaped protective wing at a ≈ -0.05 (sideSign * X)
                    val wingDist = abs(a + 0.05f)
                    val wing = (1f - (wingDist / 0.58f)).coerceIn(0f, 1f)
                    val wingFlare = wing * wing * wm * 0.032f
                    val rad = rBase + dome * 0.022f + keel + wingFlare
                    px[r][c] = sideSign * ca * rad
                    py[r][c] = y
                    pz[r][c] = sa * rad + 0.008f
                }
            }
            val acc = VertexAcc(rows * cols * 14 * 8)
            emitSurface(
                acc, px, py, pz, wrapU = false,
                uScale = 0.65f, vScale = 0.55f,
                flipNormals = sideSign < 0f,
                shellThickness = 0.0055f
            )
            return acc.toArray()
        }

        // =====================================================================
        // 14. Sculpted Tapered Steel Greave (Shin Plate with medial ridge)
        // =====================================================================

        private fun buildGreave(): FloatArray = buildSimpleLoft(
            raw = listOf(
                LoftRow(-0.415f, rx = 0.062f, rzFront = 0.068f, rzBack = 0.062f, squareness = 0.18f, keelFront = 0.010f), // ankle flare
                LoftRow(-0.370f, rx = 0.058f, rzFront = 0.064f, rzBack = 0.058f, squareness = 0.20f, keelFront = 0.012f),
                LoftRow(-0.275f, rx = 0.074f, rzFront = 0.078f, rzBack = 0.080f, offsetZ = -0.004f, squareness = 0.24f, keelFront = 0.016f),
                LoftRow(-0.155f, rx = 0.086f, rzFront = 0.088f, rzBack = 0.090f, offsetZ = -0.007f, squareness = 0.24f, keelFront = 0.018f),
                LoftRow(-0.065f, rx = 0.084f, rzFront = 0.089f, rzBack = 0.078f, offsetZ = -0.002f, squareness = 0.22f, keelFront = 0.014f, yFrontDelta = 0.014f)
            ),
            cols = 28,
            uScale = 0.80f,
            vScale = 0.86f,
            capBottom = false,
            capTop = false
        )

        // =====================================================================
        // 15. Articulated Laminated Steel Sabaton (5 overlapping transverse lames)
        // =====================================================================

        private fun buildSabaton(): FloatArray {
            // Ankle-local space: sole strictly at SABATON_SOLE_Y (-0.075f), toe along +Z (~+0.224f).
            // Lofted from heel (-Z) to toe (+Z) with stepped overlapping top lames.
            // Each slice: (z, halfWidthX, topY)
            val slices = arrayOf(
                floatArrayOf(-0.058f, 0.022f, -0.028f), // heel back
                floatArrayOf(-0.044f, 0.052f, 0.026f),  // heel cup
                floatArrayOf(-0.010f, 0.060f, 0.056f),  // ankle collar base
                floatArrayOf(0.026f, 0.062f, 0.036f),   // instep start
                // Lame 1
                floatArrayOf(0.052f, 0.064f, 0.018f),
                floatArrayOf(0.056f, 0.060f, 0.008f),   // step
                // Lame 2
                floatArrayOf(0.086f, 0.065f, -0.002f),
                floatArrayOf(0.090f, 0.061f, -0.012f),  // step
                // Lame 3
                floatArrayOf(0.122f, 0.064f, -0.018f),
                floatArrayOf(0.126f, 0.060f, -0.026f),  // step
                // Lame 4
                floatArrayOf(0.158f, 0.060f, -0.030f),
                floatArrayOf(0.162f, 0.056f, -0.036f),  // step
                // Rounded armored toe cap (Lame 5)
                floatArrayOf(0.194f, 0.048f, -0.040f),
                floatArrayOf(0.214f, 0.034f, -0.050f),
                floatArrayOf(0.224f, 0.014f, -0.063f)
            )
            val rows = slices.size
            val cols = 24
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }

            for (r in 0 until rows) {
                val z = slices[r][0]
                val rx = slices[r][1]
                val topY = slices[r][2]
                val soleY = SABATON_SOLE_Y
                val midY = (soleY + topY) * 0.5f
                val ry = ((topY - soleY) * 0.5f).coerceAtLeast(0.005f)
                for (c in 0 until cols) {
                    val a = (c.toFloat() / cols) * TWO_PI
                    val ca = cos(a)
                    val sa = sin(a)
                    val x = shapePow(ca, 0.82f) * rx
                    // Flat grounded leather/steel sole on bottom half, arched steel plate on top half
                    val y = if (sa >= 0f) {
                        val arch = sa.pow(0.76f)
                        val keel = (1f - abs(ca) / 0.45f).coerceIn(0f, 1f) * sa * 0.005f
                        (soleY + ry * 0.45f) + (topY - (soleY + ry * 0.45f)) * arch + keel
                    } else {
                        lerp(soleY + ry * 0.45f, soleY, (-sa).pow(0.45f))
                    }
                    px[r][c] = x
                    py[r][c] = y.coerceAtLeast(soleY)
                    pz[r][c] = z
                }
            }
            val acc = VertexAcc((rows * cols * 8 + 20 * 6 * 8) * 8)
            // r advances along +Z, a sweeps +X -> +Y -> -X -> -Y, so cross(tFwd, ta) is inward; flipNormals = true fixes outward!
            emitSurface(
                acc, px, py, pz, wrapU = true,
                uScale = 0.65f, vScale = 0.80f,
                flipNormals = true,
                capBottom = floatArrayOf(0f, -0.052f, -0.062f, 0f, 0f, -1f),
                capTop = floatArrayOf(0f, -0.069f, 0.228f, 0f, 0f, 1f),
                vFlip = false
            )
            // Overlapping low ankle cuff linking sabaton smoothly into the greave bottom
            val cuff = buildSimpleLoft(
                raw = listOf(
                    LoftRow(-0.015f, rx = 0.061f, rzFront = 0.068f, rzBack = 0.064f),
                    LoftRow(0.035f, rx = 0.060f, rzFront = 0.066f, rzBack = 0.062f),
                    LoftRow(0.082f, rx = 0.065f, rzFront = 0.072f, rzBack = 0.068f)
                ),
                cols = 20,
                uScale = 0.5f,
                vScale = 0.3f,
                capBottom = false,
                capTop = false
            )
            val main = acc.toArray()
            return main + cuff
        }
    }
}

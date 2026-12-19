package com.example.gl

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Paired shield geometry: primary curved face/core (`body`) and flush integrated
 * metal rim, boss, reinforcement bands, and rear forearm grip straps (`trim`).
 */
class ShieldMesh(
    val body: GlMesh,
    val trim: GlMesh
) {
    fun dispose() {
        body.dispose()
        trim.dispose()
    }
}

/**
 * High-detail procedural smooth-shaded anatomical meshes for the hero warrior
 * (28–36 radial segments with Catmull-Rom vertical subdivision).
 *
 * Proportions match an athletic strongman build (~7.67 heads tall):
 * - Total unscaled height: 1.880 (head height 0.245, shoulder span ~0.67, pelvis span ~0.39).
 * - Scaled by 0.92 in HeroRenderer => ~1.73 world units tall, soles grounded at y = 0.000.
 *   (pelvis 0.94 - thigh 0.44 - calf 0.425 - footSole 0.075 = 0.000).
 */
class HeroMeshSet(
    val pelvis: GlMesh,
    val underwear: GlMesh,
    val underwearLeg: GlMesh,
    val torso: GlMesh,
    val cuirassPlate: GlMesh,
    val skirt: GlMesh,
    val belt: GlMesh,
    val neck: GlMesh,
    val head: GlMesh,
    val hairCap: GlMesh,
    val browRidge: GlMesh,
    val nose: GlMesh,
    val ear: GlMesh,
    val deltoidCap: GlMesh,
    val upperArm: GlMesh,
    val forearm: GlMesh,
    val hand: GlMesh,
    val gauntlet: GlMesh,
    val thigh: GlMesh,
    val calf: GlMesh,
    val bareFoot: GlMesh,
    val boot: GlMesh,
    val pauldron: GlMesh,
    val jointCap: GlMesh,
    val capeTop: GlMesh,
    val capeLower: GlMesh,
    val helmBarbute: GlMesh,
    val helmExecutioner: GlMesh,
    val helmKettle: GlMesh,
    val shieldBuckler: ShieldMesh,
    val shieldTarge: ShieldMesh,
    val shieldKite: ShieldMesh,
    val shieldRound: ShieldMesh,
    val shieldPavise: ShieldMesh,
    val shieldEcu: ShieldMesh,
    val flask: GlMesh,
    val swordBlade: GlMesh,
    val axeBlade: GlMesh,
    val maceHead: GlMesh,
    val saberBlade: GlMesh,
    val halberdHead: GlMesh,
    val cylinder: GlMesh,
    val cube: GlMesh,
    val garrison: GarrisonArmorMeshSet
) {
    fun dispose() {
        pelvis.dispose(); underwear.dispose(); underwearLeg.dispose()
        torso.dispose(); cuirassPlate.dispose(); skirt.dispose(); belt.dispose()
        neck.dispose(); head.dispose(); hairCap.dispose(); browRidge.dispose(); nose.dispose(); ear.dispose()
        deltoidCap.dispose(); upperArm.dispose(); forearm.dispose(); hand.dispose(); gauntlet.dispose()
        thigh.dispose(); calf.dispose(); bareFoot.dispose(); boot.dispose()
        pauldron.dispose(); jointCap.dispose(); capeTop.dispose(); capeLower.dispose()
        helmBarbute.dispose(); helmExecutioner.dispose(); helmKettle.dispose()
        shieldBuckler.dispose(); shieldTarge.dispose(); shieldKite.dispose()
        shieldRound.dispose(); shieldPavise.dispose(); shieldEcu.dispose()
        flask.dispose()
        swordBlade.dispose(); axeBlade.dispose(); maceHead.dispose()
        saberBlade.dispose(); halberdHead.dispose()
        cylinder.dispose(); cube.dispose()
        garrison.dispose()
    }

    private class Ring(
        val y: Float,
        val rx: Float,
        val rzFront: Float,
        val rzBack: Float = rzFront,
        val offsetZ: Float = 0f,
        val offsetX: Float = 0f,
        val squareness: Float = 0f,
        val pecBulge: Float = 0f,
        val abBulge: Float = 0f,
        val backSplit: Float = 0f,
        val keelBulge: Float = 0f,
        val flangeCount: Int = 0,
        val flangeDepth: Float = 0f
    )

    private class ShieldRow(
        val y: Float,
        val zMin: Float,
        val zMax: Float,
        val curveX: Float,
        val keelX: Float = 0f
    )

    companion object {
        fun build(): HeroMeshSet {
            return HeroMeshSet(
                pelvis = buildPelvis(),
                underwear = buildUnderwear(),
                underwearLeg = buildUnderwearLeg(),
                torso = buildTorso(),
                cuirassPlate = buildCuirassPlate(),
                skirt = buildSkirt(),
                belt = buildBelt(),
                neck = buildNeck(),
                head = buildHead(),
                hairCap = buildHairCap(),
                browRidge = buildBrowRidge(),
                nose = buildNose(),
                ear = buildEar(),
                deltoidCap = buildDeltoidCap(),
                upperArm = buildUpperArm(),
                forearm = buildForearm(),
                hand = buildHand(),
                gauntlet = buildGauntlet(),
                thigh = buildThigh(),
                calf = buildCalf(),
                bareFoot = buildBareFoot(),
                boot = buildBoot(),
                pauldron = buildPauldron(),
                jointCap = buildJointCap(),
                capeTop = buildCapeSegment(topW = 0.38f, botW = 0.49f, length = 0.43f, curveBack = 0.055f, pleatAmp = 0.015f),
                capeLower = buildCapeSegment(topW = 0.49f, botW = 0.62f, length = 0.45f, curveBack = 0.050f, pleatAmp = 0.020f),
                helmBarbute = buildHelmBarbute(),
                helmExecutioner = buildHelmExecutioner(),
                helmKettle = buildHelmKettle(),
                shieldBuckler = buildShieldBuckler(),
                shieldTarge = buildShieldTarge(),
                shieldKite = buildShieldKite(),
                shieldRound = buildShieldRound(),
                shieldPavise = buildShieldPavise(),
                shieldEcu = buildShieldEcu(),
                flask = buildFlask(),
                swordBlade = buildSwordBlade(),
                axeBlade = buildAxeBlade(),
                maceHead = buildMaceHead(),
                saberBlade = buildSaberBlade(),
                halberdHead = buildHalberdHead(),
                cylinder = MeshBuilder.buildCylinder(24),
                cube = MeshBuilder.buildUnitCube(),
                garrison = GarrisonArmorMeshSet.build()
            )
        }

        // =====================================================================
        // Catmull-Rom Loft Generator
        // =====================================================================

        private fun subdivideRings(input: List<Ring>, subdiv: Int): List<Ring> {
            if (subdiv <= 1 || input.size < 2) return input
            val out = ArrayList<Ring>((input.size - 1) * subdiv + 1)
            for (i in 0 until input.size - 1) {
                val p0 = input[(i - 1).coerceAtLeast(0)]
                val p1 = input[i]
                val p2 = input[i + 1]
                val p3 = input[(i + 2).coerceAtMost(input.size - 1)]
                for (s in 0 until subdiv) {
                    val t = s.toFloat() / subdiv
                    out.add(
                        Ring(
                            y = catmull(p0.y, p1.y, p2.y, p3.y, t),
                            rx = catmull(p0.rx, p1.rx, p2.rx, p3.rx, t).coerceAtLeast(0.003f),
                            rzFront = catmull(p0.rzFront, p1.rzFront, p2.rzFront, p3.rzFront, t).coerceAtLeast(0.003f),
                            rzBack = catmull(p0.rzBack, p1.rzBack, p2.rzBack, p3.rzBack, t).coerceAtLeast(0.003f),
                            offsetZ = catmull(p0.offsetZ, p1.offsetZ, p2.offsetZ, p3.offsetZ, t),
                            offsetX = catmull(p0.offsetX, p1.offsetX, p2.offsetX, p3.offsetX, t),
                            squareness = lerpF(p1.squareness, p2.squareness, t).coerceIn(0f, 0.9f),
                            pecBulge = lerpF(p1.pecBulge, p2.pecBulge, t).coerceAtLeast(0f),
                            abBulge = lerpF(p1.abBulge, p2.abBulge, t).coerceAtLeast(0f),
                            backSplit = lerpF(p1.backSplit, p2.backSplit, t).coerceAtLeast(0f),
                            keelBulge = lerpF(p1.keelBulge, p2.keelBulge, t).coerceAtLeast(0f),
                            flangeCount = if (t < 0.5f) p1.flangeCount else p2.flangeCount,
                            flangeDepth = lerpF(p1.flangeDepth, p2.flangeDepth, t).coerceAtLeast(0f)
                        )
                    )
                }
            }
            out.add(input.last())
            return out
        }

        private fun catmull(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
            val t2 = t * t
            val t3 = t2 * t
            return 0.5f * ((2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
        }

        private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun buildLoft(
            rawRings: List<Ring>,
            segments: Int = 30,
            smoothSubdiv: Int = 2,
            capBottom: Boolean = true,
            capTop: Boolean = true
        ): GlMesh {
            val rings = subdivideRings(rawRings, smoothSubdiv)
            val cols = segments
            val rows = rings.size
            val acc = VertexAcc((rows * cols * 6 + cols * 6) * 8)

            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }

            for (r in 0 until rows) {
                val ring = rings[r]
                for (c in 0 until cols) {
                    val a = (c.toFloat() / cols) * (2f * PI.toFloat())
                    val ca = cos(a)
                    val sa = sin(a)
                    val sq = ring.squareness
                    val sx = if (sq > 0f) shapePow(ca, 1f - sq * 0.45f) else ca
                    val sz = if (sq > 0f) shapePow(sa, 1f - sq * 0.45f) else sa
                    var rx = ring.rx
                    var rz = if (sa >= 0f) ring.rzFront else ring.rzBack

                    if (ring.flangeCount > 0 && ring.flangeDepth > 0f) {
                        val lobe = abs(cos(a * (ring.flangeCount * 0.5f))).pow(3.5f)
                        val mult = 1f + lobe * ring.flangeDepth
                        rx *= mult
                        rz *= mult
                    }

                    val x = ring.offsetX + sx * rx
                    var z = ring.offsetZ + sz * rz

                    if (ring.pecBulge > 0f && sa > 0.14f) {
                        val lobe = sin((abs(ca) * 0.90f).coerceIn(0f, 1f) * PI.toFloat())
                        val centerCrease = abs(ca).coerceIn(0f, 0.30f) / 0.30f
                        z += ring.pecBulge * sa * (0.32f + 0.68f * lobe) * (0.72f + 0.28f * centerCrease)
                    }
                    if (ring.abBulge > 0f && sa > 0.28f) {
                        val widthMask = (1f - (abs(ca) / 0.56f)).coerceIn(0f, 1f)
                        val lineaAlba = abs(ca).coerceIn(0f, 0.14f) / 0.14f
                        z += ring.abBulge * sa * widthMask * (0.76f + 0.24f * lineaAlba)
                    }
                    if (ring.keelBulge > 0f && sa > 0.28f) {
                        val ridge = (1f - (abs(ca) / 0.36f)).coerceIn(0f, 1f)
                        z += ring.keelBulge * sa * ridge * ridge
                    }
                    if (ring.backSplit > 0f && sa < -0.18f) {
                        val furrow = 1f - abs(ca).coerceIn(0f, 0.34f) / 0.34f
                        z += ring.backSplit * (-sa) * furrow * 0.65f
                    }
                    px[r][c] = x
                    py[r][c] = ring.y
                    pz[r][c] = z
                }
            }

            val nx = Array(rows) { FloatArray(cols) }
            val ny = Array(rows) { FloatArray(cols) }
            val nz = Array(rows) { FloatArray(cols) }
            for (r in 0 until rows) {
                val rPrev = (r - 1).coerceAtLeast(0)
                val rNext = (r + 1).coerceAtMost(rows - 1)
                for (c in 0 until cols) {
                    val cPrev = (c - 1 + cols) % cols
                    val cNext = (c + 1) % cols
                    val tyx = px[rNext][c] - px[rPrev][c]
                    val tyy = py[rNext][c] - py[rPrev][c]
                    val tyz = pz[rNext][c] - pz[rPrev][c]

                    val tax = px[r][cNext] - px[r][cPrev]
                    val tay = py[r][cNext] - py[r][cPrev]
                    val taz = pz[r][cNext] - pz[r][cPrev]

                    var cx = tyy * taz - tyz * tay
                    var cy = tyz * tax - tyx * taz
                    var cz = tyx * tay - tyy * tax
                    val len = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-5f)
                    cx /= len; cy /= len; cz /= len
                    nx[r][c] = cx; ny[r][c] = cy; nz[r][c] = cz
                }
            }

            for (r in 0 until rows - 1) {
                val v0 = 1f - r.toFloat() / (rows - 1)
                val v1 = 1f - (r + 1).toFloat() / (rows - 1)
                for (c in 0 until cols) {
                    val cn = (c + 1) % cols
                    val u0 = c.toFloat() / cols
                    val u1 = (c + 1).toFloat() / cols

                    acc.vert(px[r][c], py[r][c], pz[r][c], nx[r][c], ny[r][c], nz[r][c], u0, v0)
                    acc.vert(px[r][cn], py[r][cn], pz[r][cn], nx[r][cn], ny[r][cn], nz[r][cn], u1, v0)
                    acc.vert(px[r + 1][cn], py[r + 1][cn], pz[r + 1][cn], nx[r + 1][cn], ny[r + 1][cn], nz[r + 1][cn], u1, v1)

                    acc.vert(px[r][c], py[r][c], pz[r][c], nx[r][c], ny[r][c], nz[r][c], u0, v0)
                    acc.vert(px[r + 1][cn], py[r + 1][cn], pz[r + 1][cn], nx[r + 1][cn], ny[r + 1][cn], nz[r + 1][cn], u1, v1)
                    acc.vert(px[r + 1][c], py[r + 1][c], pz[r + 1][c], nx[r + 1][c], ny[r + 1][c], nz[r + 1][c], u0, v1)
                }
            }

            if (capBottom) {
                val r0 = rings.first()
                for (c in 0 until cols) {
                    val cn = (c + 1) % cols
                    acc.vert(r0.offsetX, r0.y, r0.offsetZ, 0f, -1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[0][c], py[0][c], pz[0][c], 0f, -1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[0][cn], py[0][cn], pz[0][cn], 0f, -1f, 0f, 0.5f, 0.5f)
                }
            }
            if (capTop) {
                val last = rows - 1
                val rt = rings[last]
                for (c in 0 until cols) {
                    val cn = (c + 1) % cols
                    acc.vert(rt.offsetX, rt.y, rt.offsetZ, 0f, 1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[last][cn], py[last][cn], pz[last][cn], 0f, 1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[last][c], py[last][c], pz[last][c], 0f, 1f, 0f, 0.5f, 0.5f)
                }
            }
            return GlMesh(acc.toArray())
        }

        private fun shapePow(v: Float, p: Float): Float =
            if (v >= 0f) v.pow(p) else -((-v).pow(p))

        // =====================================================================
        // Refined Athletic Strongman Anatomy (7.67 heads tall)
        // =====================================================================

        private fun buildPelvis(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.115f, rx = 0.132f, rzFront = 0.104f, rzBack = 0.140f, squareness = 0.24f, backSplit = 0.026f),
                Ring(-0.025f, rx = 0.194f, rzFront = 0.132f, rzBack = 0.168f, squareness = 0.28f, backSplit = 0.032f),
                Ring(0.065f, rx = 0.192f, rzFront = 0.138f, rzBack = 0.146f, squareness = 0.28f, backSplit = 0.018f),
                Ring(0.135f, rx = 0.184f, rzFront = 0.136f, rzBack = 0.134f, squareness = 0.32f)
            ),
            segments = 32
        )

        private fun buildUnderwear(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.105f, rx = 0.156f, rzFront = 0.118f, rzBack = 0.150f, squareness = 0.28f, backSplit = 0.014f),
                Ring(-0.020f, rx = 0.201f, rzFront = 0.140f, rzBack = 0.172f, squareness = 0.30f, backSplit = 0.012f),
                Ring(0.060f, rx = 0.198f, rzFront = 0.144f, rzBack = 0.150f, squareness = 0.30f),
                Ring(0.115f, rx = 0.190f, rzFront = 0.142f, rzBack = 0.138f, squareness = 0.32f)
            ),
            segments = 30
        )

        private fun buildUnderwearLeg(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.175f, rx = 0.108f, rzFront = 0.116f, rzBack = 0.114f, offsetZ = 0.004f),
                Ring(-0.100f, rx = 0.114f, rzFront = 0.122f, rzBack = 0.120f, offsetZ = 0.004f),
                Ring(-0.015f, rx = 0.115f, rzFront = 0.120f, rzBack = 0.124f),
                Ring(0.038f, rx = 0.110f, rzFront = 0.114f, rzBack = 0.118f)
            ),
            segments = 28,
            capBottom = true,
            capTop = true
        )

        private fun buildTorso(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.020f, rx = 0.182f, rzFront = 0.138f, rzBack = 0.130f, squareness = 0.32f),
                Ring(0.100f, rx = 0.184f, rzFront = 0.144f, rzBack = 0.132f, offsetZ = 0.006f, squareness = 0.34f, abBulge = 0.010f, backSplit = 0.018f),
                Ring(0.220f, rx = 0.208f, rzFront = 0.154f, rzBack = 0.142f, offsetZ = 0.010f, squareness = 0.36f, abBulge = 0.014f, backSplit = 0.026f),
                Ring(0.320f, rx = 0.236f, rzFront = 0.164f, rzBack = 0.154f, offsetZ = 0.014f, squareness = 0.38f, pecBulge = 0.026f, backSplit = 0.032f),
                Ring(0.415f, rx = 0.245f, rzFront = 0.168f, rzBack = 0.155f, offsetZ = 0.016f, squareness = 0.40f, pecBulge = 0.038f, backSplit = 0.030f),
                Ring(0.495f, rx = 0.226f, rzFront = 0.136f, rzBack = 0.142f, offsetZ = 0.006f, squareness = 0.30f),
                Ring(0.555f, rx = 0.108f, rzFront = 0.092f, rzBack = 0.098f, offsetZ = 0.002f)
            ),
            segments = 36
        )

        private fun buildCuirassPlate(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.115f, rx = 0.198f, rzFront = 0.162f, rzBack = 0.148f, offsetZ = 0.008f, squareness = 0.42f, keelBulge = 0.016f),
                Ring(0.265f, rx = 0.234f, rzFront = 0.180f, rzBack = 0.168f, offsetZ = 0.014f, squareness = 0.45f, pecBulge = 0.028f, keelBulge = 0.024f),
                Ring(0.410f, rx = 0.258f, rzFront = 0.184f, rzBack = 0.172f, offsetZ = 0.018f, squareness = 0.46f, pecBulge = 0.034f, keelBulge = 0.020f),
                Ring(0.498f, rx = 0.228f, rzFront = 0.148f, rzBack = 0.152f, offsetZ = 0.008f, squareness = 0.34f)
            ),
            segments = 34
        )

        private fun buildSkirt(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.240f, rx = 0.238f, rzFront = 0.174f, rzBack = 0.194f, squareness = 0.36f),
                Ring(-0.080f, rx = 0.214f, rzFront = 0.158f, rzBack = 0.176f, squareness = 0.36f),
                Ring(0.060f, rx = 0.198f, rzFront = 0.146f, rzBack = 0.146f, squareness = 0.34f)
            ),
            segments = 32,
            capBottom = false
        )

        private fun buildBelt(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.042f, rx = 0.200f, rzFront = 0.154f, rzBack = 0.152f, squareness = 0.36f),
                Ring(0.042f, rx = 0.200f, rzFront = 0.155f, rzBack = 0.148f, squareness = 0.36f)
            ),
            segments = 30
        )

        private fun buildNeck(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.020f, rx = 0.082f, rzFront = 0.078f, rzBack = 0.084f),
                Ring(0.045f, rx = 0.070f, rzFront = 0.070f, rzBack = 0.074f),
                Ring(0.105f, rx = 0.068f, rzFront = 0.070f, rzBack = 0.072f)
            ),
            segments = 24
        )

        private fun buildHead(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.000f, rx = 0.056f, rzFront = 0.090f, rzBack = 0.048f, offsetZ = 0.020f, squareness = 0.56f),
                Ring(0.048f, rx = 0.080f, rzFront = 0.098f, rzBack = 0.074f, offsetZ = 0.010f, squareness = 0.48f),
                Ring(0.106f, rx = 0.086f, rzFront = 0.102f, rzBack = 0.094f, offsetZ = 0.003f, squareness = 0.32f),
                Ring(0.164f, rx = 0.088f, rzFront = 0.104f, rzBack = 0.104f, squareness = 0.26f),
                Ring(0.214f, rx = 0.078f, rzFront = 0.090f, rzBack = 0.096f, offsetZ = -0.004f, squareness = 0.16f),
                Ring(0.245f, rx = 0.042f, rzFront = 0.048f, rzBack = 0.052f, offsetZ = -0.005f)
            ),
            segments = 32
        )

        private fun buildHairCap(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.072f, rx = 0.088f, rzFront = 0.012f, rzBack = 0.102f, offsetZ = -0.016f),
                Ring(0.146f, rx = 0.093f, rzFront = 0.062f, rzBack = 0.110f, offsetZ = -0.012f, squareness = 0.22f),
                Ring(0.204f, rx = 0.091f, rzFront = 0.102f, rzBack = 0.108f, offsetZ = -0.004f, squareness = 0.24f),
                Ring(0.244f, rx = 0.068f, rzFront = 0.078f, rzBack = 0.082f, offsetZ = -0.004f, squareness = 0.18f),
                Ring(0.258f, rx = 0.026f, rzFront = 0.030f, rzBack = 0.032f, offsetZ = -0.004f)
            ),
            segments = 28
        )

        private fun buildBrowRidge(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.012f, rx = 0.066f, rzFront = 0.022f, rzBack = 0.010f, squareness = 0.48f),
                Ring(0.012f, rx = 0.070f, rzFront = 0.025f, rzBack = 0.012f, squareness = 0.48f)
            ),
            segments = 18
        )

        private fun buildNose(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.026f, rx = 0.018f, rzFront = 0.028f, rzBack = 0.009f, offsetZ = 0.006f),
                Ring(0.000f, rx = 0.015f, rzFront = 0.022f, rzBack = 0.009f, offsetZ = 0.004f),
                Ring(0.028f, rx = 0.010f, rzFront = 0.014f, rzBack = 0.007f)
            ),
            segments = 16
        )

        private fun buildEar(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.026f, rx = 0.010f, rzFront = 0.014f, rzBack = 0.014f),
                Ring(0.000f, rx = 0.014f, rzFront = 0.018f, rzBack = 0.022f, offsetZ = -0.004f),
                Ring(0.026f, rx = 0.011f, rzFront = 0.015f, rzBack = 0.018f, offsetZ = -0.003f)
            ),
            segments = 14,
            smoothSubdiv = 1
        )

        /** Smooth anatomical deltoid cap bridging torso & upper arm to eliminate armpit gaps. */
        private fun buildDeltoidCap(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.078f, rx = 0.088f, rzFront = 0.092f, rzBack = 0.092f),
                Ring(-0.015f, rx = 0.094f, rzFront = 0.098f, rzBack = 0.096f),
                Ring(0.048f, rx = 0.082f, rzFront = 0.084f, rzBack = 0.082f),
                Ring(0.082f, rx = 0.044f, rzFront = 0.046f, rzBack = 0.046f)
            ),
            segments = 24,
            smoothSubdiv = 1
        )

        private fun buildUpperArm(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.325f, rx = 0.058f, rzFront = 0.062f, rzBack = 0.060f),
                Ring(-0.215f, rx = 0.078f, rzFront = 0.088f, rzBack = 0.084f, offsetZ = 0.004f),
                Ring(-0.105f, rx = 0.090f, rzFront = 0.095f, rzBack = 0.092f),
                Ring(0.020f, rx = 0.086f, rzFront = 0.090f, rzBack = 0.088f)
            ),
            segments = 28
        )

        private fun buildForearm(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.295f, rx = 0.044f, rzFront = 0.048f, rzBack = 0.048f),
                Ring(-0.185f, rx = 0.060f, rzFront = 0.064f, rzBack = 0.062f),
                Ring(-0.075f, rx = 0.072f, rzFront = 0.076f, rzBack = 0.072f),
                Ring(0.010f, rx = 0.058f, rzFront = 0.062f, rzBack = 0.060f)
            ),
            segments = 28
        )

        private fun buildHand(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.095f, rx = 0.038f, rzFront = 0.044f, rzBack = 0.040f, squareness = 0.42f),
                Ring(-0.042f, rx = 0.046f, rzFront = 0.052f, rzBack = 0.046f, squareness = 0.40f),
                Ring(0.010f, rx = 0.043f, rzFront = 0.046f, rzBack = 0.045f, squareness = 0.30f)
            ),
            segments = 22
        )

        private fun buildGauntlet(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.100f, rx = 0.046f, rzFront = 0.054f, rzBack = 0.050f, squareness = 0.46f),
                Ring(-0.042f, rx = 0.056f, rzFront = 0.064f, rzBack = 0.056f, squareness = 0.46f),
                Ring(0.020f, rx = 0.054f, rzFront = 0.056f, rzBack = 0.056f, squareness = 0.36f)
            ),
            segments = 24
        )

        private fun buildThigh(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.450f, rx = 0.074f, rzFront = 0.080f, rzBack = 0.076f),
                Ring(-0.305f, rx = 0.094f, rzFront = 0.106f, rzBack = 0.098f, offsetZ = 0.006f),
                Ring(-0.145f, rx = 0.110f, rzFront = 0.118f, rzBack = 0.114f, offsetZ = 0.005f),
                Ring(0.030f, rx = 0.106f, rzFront = 0.112f, rzBack = 0.116f)
            ),
            segments = 30
        )

        private fun buildCalf(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.415f, rx = 0.052f, rzFront = 0.056f, rzBack = 0.060f),
                Ring(-0.270f, rx = 0.070f, rzFront = 0.068f, rzBack = 0.090f, offsetZ = -0.008f),
                Ring(-0.135f, rx = 0.082f, rzFront = 0.078f, rzBack = 0.102f, offsetZ = -0.012f),
                Ring(0.010f, rx = 0.074f, rzFront = 0.080f, rzBack = 0.076f)
            ),
            segments = 30
        )

        private fun buildBareFoot(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.075f, rx = 0.058f, rzFront = 0.168f, rzBack = 0.080f, offsetZ = 0.042f, squareness = 0.42f),
                Ring(-0.042f, rx = 0.055f, rzFront = 0.148f, rzBack = 0.076f, offsetZ = 0.034f, squareness = 0.36f),
                Ring(-0.004f, rx = 0.052f, rzFront = 0.082f, rzBack = 0.068f, offsetZ = 0.008f, squareness = 0.24f),
                Ring(0.040f, rx = 0.052f, rzFront = 0.056f, rzBack = 0.058f)
            ),
            segments = 24
        )

        private fun buildBoot(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.075f, rx = 0.066f, rzFront = 0.180f, rzBack = 0.088f, offsetZ = 0.046f, squareness = 0.48f),
                Ring(-0.028f, rx = 0.063f, rzFront = 0.158f, rzBack = 0.084f, offsetZ = 0.038f, squareness = 0.42f),
                Ring(0.025f, rx = 0.058f, rzFront = 0.080f, rzBack = 0.074f, offsetZ = 0.006f, squareness = 0.26f),
                Ring(0.105f, rx = 0.066f, rzFront = 0.070f, rzBack = 0.074f)
            ),
            segments = 28
        )

        private fun buildPauldron(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.105f, rx = 0.122f, rzFront = 0.132f, rzBack = 0.132f, squareness = 0.24f),
                Ring(-0.015f, rx = 0.134f, rzFront = 0.140f, rzBack = 0.140f, squareness = 0.22f),
                Ring(0.068f, rx = 0.106f, rzFront = 0.110f, rzBack = 0.110f),
                Ring(0.120f, rx = 0.046f, rzFront = 0.050f, rzBack = 0.050f)
            ),
            segments = 28
        )

        private fun buildJointCap(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.5f, rx = 0.18f, rzFront = 0.18f),
                Ring(-0.26f, rx = 0.44f, rzFront = 0.44f),
                Ring(0.0f, rx = 0.50f, rzFront = 0.50f),
                Ring(0.26f, rx = 0.44f, rzFront = 0.44f),
                Ring(0.5f, rx = 0.18f, rzFront = 0.18f)
            ),
            segments = 18,
            smoothSubdiv = 1
        )

        private fun buildFlask(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.075f, rx = 0.040f, rzFront = 0.026f, rzBack = 0.026f),
                Ring(-0.040f, rx = 0.058f, rzFront = 0.036f, rzBack = 0.036f),
                Ring(0.008f, rx = 0.060f, rzFront = 0.038f, rzBack = 0.038f),
                Ring(0.046f, rx = 0.042f, rzFront = 0.028f, rzBack = 0.028f),
                Ring(0.060f, rx = 0.019f, rzFront = 0.019f, rzBack = 0.019f),
                Ring(0.076f, rx = 0.022f, rzFront = 0.022f, rzBack = 0.022f),
                Ring(0.092f, rx = 0.016f, rzFront = 0.016f, rzBack = 0.016f)
            ),
            segments = 20,
            smoothSubdiv = 1
        )

        private fun buildCapeSegment(
            topW: Float,
            botW: Float,
            length: Float,
            curveBack: Float,
            pleatAmp: Float
        ): GlMesh {
            val cols = 14
            val rows = 5
            val t = 0.028f
            val acc = VertexAcc((cols * rows * 12 + rows * 12) * 8)

            fun capeZ(f: Float, rv: Float): Float {
                val arch = -sin(f * PI.toFloat()) * 0.040f
                val pleat = sin(f * PI.toFloat() * 6f) * pleatAmp * (0.2f + 0.8f * rv)
                return arch + pleat - curveBack * rv * rv
            }

            for (r in 0 until rows) {
                val rv0 = r.toFloat() / rows
                val rv1 = (r + 1).toFloat() / rows
                val y0 = -rv0 * length
                val y1 = -rv1 * length
                val w0 = lerpF(topW, botW, rv0)
                val w1 = lerpF(topW, botW, rv1)
                for (c in 0 until cols) {
                    val f0 = c.toFloat() / cols
                    val f1 = (c + 1).toFloat() / cols
                    val x0t = (f0 - 0.5f) * w0; val x1t = (f1 - 0.5f) * w0
                    val x0b = (f0 - 0.5f) * w1; val x1b = (f1 - 0.5f) * w1
                    val z0t = capeZ(f0, rv0); val z1t = capeZ(f1, rv0)
                    val z0b = capeZ(f0, rv1); val z1b = capeZ(f1, rv1)
                    val nBias = -cos(((f0 + f1) * 0.5f) * PI.toFloat() * 6f) * 0.25f

                    acc.quad(
                        x1t, y0, z1t - t * 0.5f, f1, rv0,
                        x0t, y0, z0t - t * 0.5f, f0, rv0,
                        x0b, y1, z0b - t * 0.5f, f0, rv1,
                        x1b, y1, z1b - t * 0.5f, f1, rv1,
                        nBias, 0.12f, -1f
                    )
                    acc.quad(
                        x0t, y0, z0t + t * 0.5f, f0, rv0,
                        x1t, y0, z1t + t * 0.5f, f1, rv0,
                        x1b, y1, z1b + t * 0.5f, f1, rv1,
                        x0b, y1, z0b + t * 0.5f, f0, rv1,
                        -nBias, -0.10f, 1f
                    )
                }
                val xl0 = -w0 * 0.5f; val xl1 = -w1 * 0.5f
                val xr0 = w0 * 0.5f; val xr1 = w1 * 0.5f
                val zl0 = capeZ(0f, rv0); val zl1 = capeZ(0f, rv1)
                val zr0 = capeZ(1f, rv0); val zr1 = capeZ(1f, rv1)
                acc.quad(xl0, y0, zl0 + t * 0.5f, 0f, rv0, xl0, y0, zl0 - t * 0.5f, 1f, rv0, xl1, y1, zl1 - t * 0.5f, 1f, rv1, xl1, y1, zl1 + t * 0.5f, 0f, rv1, -1f, 0f, 0f)
                acc.quad(xr0, y0, zr0 - t * 0.5f, 0f, rv0, xr0, y0, zr0 + t * 0.5f, 1f, rv0, xr1, y1, zr1 + t * 0.5f, 1f, rv1, xr1, y1, zr1 - t * 0.5f, 0f, rv1, 1f, 0f, 0f)
            }
            return GlMesh(acc.toArray())
        }

        private fun buildHelmBarbute(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.015f, rx = 0.104f, rzFront = 0.122f, rzBack = 0.118f, squareness = 0.42f),
                Ring(0.068f, rx = 0.110f, rzFront = 0.128f, rzBack = 0.124f, squareness = 0.44f),
                Ring(0.148f, rx = 0.114f, rzFront = 0.132f, rzBack = 0.128f, squareness = 0.34f, keelBulge = 0.010f),
                Ring(0.222f, rx = 0.102f, rzFront = 0.116f, rzBack = 0.120f, squareness = 0.22f),
                Ring(0.276f, rx = 0.052f, rzFront = 0.060f, rzBack = 0.068f)
            ),
            segments = 28
        )

        private fun buildHelmExecutioner(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.024f, rx = 0.118f, rzFront = 0.132f, rzBack = 0.132f, squareness = 0.48f),
                Ring(0.098f, rx = 0.114f, rzFront = 0.128f, rzBack = 0.128f, squareness = 0.50f, keelBulge = 0.008f),
                Ring(0.228f, rx = 0.108f, rzFront = 0.120f, rzBack = 0.120f, squareness = 0.46f),
                Ring(0.276f, rx = 0.092f, rzFront = 0.102f, rzBack = 0.102f, squareness = 0.42f)
            ),
            segments = 28
        )

        private fun buildHelmKettle(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.115f, rx = 0.184f, rzFront = 0.198f, rzBack = 0.198f),
                Ring(0.140f, rx = 0.168f, rzFront = 0.182f, rzBack = 0.182f),
                Ring(0.166f, rx = 0.114f, rzFront = 0.126f, rzBack = 0.126f),
                Ring(0.230f, rx = 0.098f, rzFront = 0.108f, rzBack = 0.108f),
                Ring(0.276f, rx = 0.044f, rzFront = 0.048f, rzBack = 0.048f)
            ),
            segments = 32
        )

        // =====================================================================
        // 6 Distinct Thin Curved Medieval Shields
        // Local coordinates: +Y top, -Y bottom/tip, -X outer face, +X inner face,
        // +Z front edge, -Z rear edge. Thin profile: th = 0.011..0.014.
        // =====================================================================

        private fun addBox(
            acc: VertexAcc,
            cx: Float, cy: Float, cz: Float,
            hx: Float, hy: Float, hz: Float
        ) {
            val x0 = cx - hx; val x1 = cx + hx
            val y0 = cy - hy; val y1 = cy + hy
            val z0 = cz - hz; val z1 = cz + hz
            acc.quad(x0, y0, z1, 0f, 1f, x1, y0, z1, 1f, 1f, x1, y1, z1, 1f, 0f, x0, y1, z1, 0f, 0f, 0f, 0f, 1f)
            acc.quad(x1, y0, z0, 0f, 1f, x0, y0, z0, 1f, 1f, x0, y1, z0, 1f, 0f, x1, y1, z0, 0f, 0f, 0f, 0f, -1f)
            acc.quad(x1, y0, z1, 0f, 1f, x1, y0, z0, 1f, 1f, x1, y1, z0, 1f, 0f, x1, y1, z1, 0f, 0f, 1f, 0f, 0f)
            acc.quad(x0, y0, z0, 0f, 1f, x0, y0, z1, 1f, 1f, x0, y1, z1, 1f, 0f, x0, y1, z0, 0f, 0f, -1f, 0f, 0f)
            acc.quad(x0, y1, z0, 0f, 0f, x0, y1, z1, 0f, 1f, x1, y1, z1, 1f, 1f, x1, y1, z0, 1f, 0f, 0f, 1f, 0f)
            acc.quad(x0, y0, z1, 0f, 0f, x0, y0, z0, 0f, 1f, x1, y0, z0, 1f, 1f, x1, y0, z1, 1f, 0f, 0f, -1f, 0f)
        }

        /** Domed circular umbo boss centered at (cx, cy, cz) projecting outward along -X. */
        private fun addShieldBoss(
            acc: VertexAcc,
            cx: Float, cy: Float, cz: Float,
            radius: Float,
            depth: Float,
            spiked: Boolean = false,
            segs: Int = 20
        ) {
            val rings = 5
            for (r in 0 until rings) {
                val t0 = r.toFloat() / rings
                val t1 = (r + 1).toFloat() / rings
                val rad0 = radius * (1f - t0)
                val rad1 = radius * (1f - t1)
                val d0 = if (spiked && t0 > 0.6f) depth * (0.72f + (t0 - 0.6f) * 1.45f) else depth * sin(t0 * PI.toFloat() * 0.5f)
                val d1 = if (spiked && t1 > 0.6f) depth * (0.72f + (t1 - 0.6f) * 1.45f) else depth * sin(t1 * PI.toFloat() * 0.5f)
                val x0 = cx - d0; val x1 = cx - d1
                for (i in 0 until segs) {
                    val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                    val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                    val ca0 = cos(a0); val sa0 = sin(a0)
                    val ca1 = cos(a1); val sa1 = sin(a1)
                    val nx = -0.82f
                    val ny = (sa0 + sa1) * 0.28f
                    val nz = (ca0 + ca1) * 0.28f
                    acc.quad(
                        x0, cy + sa0 * rad0, cz + ca0 * rad0, t0, i.toFloat() / segs,
                        x1, cy + sa0 * rad1, cz + ca0 * rad1, t1, i.toFloat() / segs,
                        x1, cy + sa1 * rad1, cz + ca1 * rad1, t1, (i + 1).toFloat() / segs,
                        x0, cy + sa1 * rad0, cz + ca1 * rad0, t0, (i + 1).toFloat() / segs,
                        nx, ny, nz
                    )
                }
            }
        }

        private fun addRearStraps(trim: VertexAcc, innerX: Float, ySpan: Float) {
            // Twin horizontal leather/iron forearm straps on +X inner face
            addBox(trim, innerX + 0.012f, ySpan * 0.34f, 0f, 0.008f, 0.016f, 0.068f)
            addBox(trim, innerX + 0.012f, -ySpan * 0.30f, 0f, 0.008f, 0.016f, 0.058f)
        }

        private fun addCurvedRimStrip(
            trim: VertexAcc,
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            inY: Float, inZ: Float,
            th: Float,
            rimW: Float
        ) {
            val outX = th + 0.0028f
            val ix0 = x0; val ix1 = x1
            // Outer -X rim lip
            trim.quad(
                ix1 - outX, y1, z1, 0f, 1f,
                ix0 - outX, y0, z0, 0f, 0f,
                ix0 - outX, y0 + inY * rimW, z0 + inZ * rimW, 1f, 0f,
                ix1 - outX, y1 + inY * rimW, z1 + inZ * rimW, 1f, 1f,
                -1f, 0f, 0f
            )
            // Outer edge wrap
            trim.quad(
                ix0 + outX, y0, z0, 0f, 0f,
                ix0 - outX, y0, z0, 1f, 0f,
                ix1 - outX, y1, z1, 1f, 1f,
                ix1 + outX, y1, z1, 0f, 1f,
                0f, -inY, -inZ
            )
        }

        private fun buildCurvedShield(
            rows: List<ShieldRow>,
            th: Float,
            horizBow: Float,
            rimW: Float,
            topDip: Float = 0f,
            cols: Int = 10,
            addCrossRibs: Boolean = false,
            crossYFrac: Float = 0.28f,
            addCenterKeelRib: Boolean = false,
            addChevronRib: Boolean = false,
            addDiagStrap: Boolean = false,
            bossY: Float? = null,
            bossRadius: Float = 0.048f,
            bossDepth: Float = 0.032f
        ): ShieldMesh {
            val body = VertexAcc(rows.size * cols * 16 * 8)
            val trim = VertexAcc(rows.size * cols * 14 * 8)
            val nRows = rows.size

            fun evalPt(r: Int, u: Float): FloatArray {
                val row = rows[r]
                val z = lerpF(row.zMin, row.zMax, u)
                val f = (u - 0.5f) * 2f // -1..+1
                val arch = (1f - f * f) * horizBow
                val keel = (1f - abs(f)) * row.keelX
                val x = -row.curveX - arch - keel
                val topFactor = (1f - r.toFloat() / (nRows - 1)).coerceIn(0f, 1f)
                val y = row.y - topDip * (1f - f * f) * topFactor * topFactor
                return floatArrayOf(x, y, z)
            }

            val gx = Array(nRows) { FloatArray(cols + 1) }
            val gy = Array(nRows) { FloatArray(cols + 1) }
            val gz = Array(nRows) { FloatArray(cols + 1) }
            for (r in 0 until nRows) {
                for (c in 0..cols) {
                    val pt = evalPt(r, c.toFloat() / cols)
                    gx[r][c] = pt[0]; gy[r][c] = pt[1]; gz[r][c] = pt[2]
                }
            }

            for (r in 0 until nRows - 1) {
                val v0 = r.toFloat() / (nRows - 1)
                val v1 = (r + 1).toFloat() / (nRows - 1)
                for (c in 0 until cols) {
                    val u0 = c.toFloat() / cols
                    val u1 = (c + 1).toFloat() / cols
                    val fMid = ((u0 + u1) - 1f)
                    val nz = fMid * (horizBow * 4.5f).coerceIn(0.12f, 0.45f)
                    val nLen = sqrt(1f + nz * nz)
                    val onx = -1f / nLen; val onz = nz / nLen

                    // Outer face (-X)
                    body.quad(
                        gx[r][c + 1] - th, gy[r][c + 1], gz[r][c + 1], u1, v0,
                        gx[r][c] - th, gy[r][c], gz[r][c], u0, v0,
                        gx[r + 1][c] - th, gy[r + 1][c], gz[r + 1][c], u0, v1,
                        gx[r + 1][c + 1] - th, gy[r + 1][c + 1], gz[r + 1][c + 1], u1, v1,
                        onx, 0f, onz
                    )
                    // Inner face (+X)
                    body.quad(
                        gx[r][c] + th, gy[r][c], gz[r][c], u0, v0,
                        gx[r][c + 1] + th, gy[r][c + 1], gz[r][c + 1], u1, v0,
                        gx[r + 1][c + 1] + th, gy[r + 1][c + 1], gz[r + 1][c + 1], u1, v1,
                        gx[r + 1][c] + th, gy[r + 1][c], gz[r + 1][c], u0, v1,
                        -onx, 0f, -onz
                    )
                }
                // Left (-Z) and Right (+Z) edge walls + metal rim lips
                val l0x = gx[r][0]; val l0y = gy[r][0]; val l0z = gz[r][0]
                val l1x = gx[r + 1][0]; val l1y = gy[r + 1][0]; val l1z = gz[r + 1][0]
                val r0x = gx[r][cols]; val r0y = gy[r][cols]; val r0z = gz[r][cols]
                val r1x = gx[r + 1][cols]; val r1y = gy[r + 1][cols]; val r1z = gz[r + 1][cols]
                body.quad(l0x - th, l0y, l0z, 0f, v0, l0x + th, l0y, l0z, 1f, v0, l1x + th, l1y, l1z, 1f, v1, l1x - th, l1y, l1z, 0f, v1, 0f, 0f, -1f)
                body.quad(r0x + th, r0y, r0z, 0f, v0, r0x - th, r0y, r0z, 1f, v0, r1x - th, r1y, r1z, 1f, v1, r1x + th, r1y, r1z, 0f, v1, 0f, 0f, 1f)
                addCurvedRimStrip(trim, l0x, l0y, l0z, l1x, l1y, l1z, 0f, 1f, th, rimW)
                addCurvedRimStrip(trim, r1x, r1y, r1z, r0x, r0y, r0z, 0f, -1f, th, rimW)
            }
            // Top & bottom curved edge rims
            for (c in 0 until cols) {
                val u0 = c.toFloat() / cols; val u1 = (c + 1).toFloat() / cols
                body.quad(gx[0][c] + th, gy[0][c], gz[0][c], u0, 0f, gx[0][c] - th, gy[0][c], gz[0][c], u0, 1f, gx[0][c + 1] - th, gy[0][c + 1], gz[0][c + 1], u1, 1f, gx[0][c + 1] + th, gy[0][c + 1], gz[0][c + 1], u1, 0f, 0f, 1f, 0f)
                addCurvedRimStrip(trim, gx[0][c], gy[0][c], gz[0][c], gx[0][c + 1], gy[0][c + 1], gz[0][c + 1], -1f, 0f, th, rimW)
                val b = nRows - 1
                if (abs(gz[b][c + 1] - gz[b][c]) > 0.002f) {
                    body.quad(gx[b][c + 1] + th, gy[b][c + 1], gz[b][c + 1], u1, 0f, gx[b][c + 1] - th, gy[b][c + 1], gz[b][c + 1], u1, 1f, gx[b][c] - th, gy[b][c], gz[b][c], u0, 1f, gx[b][c] + th, gy[b][c], gz[b][c], u0, 0f, 0f, -1f, 0f)
                    addCurvedRimStrip(trim, gx[b][c + 1], gy[b][c + 1], gz[b][c + 1], gx[b][c], gy[b][c], gz[b][c], 1f, 0f, th, rimW)
                }
            }

            // Flush curved center vertical rib
            val ribOff = th + 0.0042f
            if (addCrossRibs || addCenterKeelRib) {
                val hw = if (addCenterKeelRib) 0.017f else 0.013f
                val midC = cols / 2
                for (r in 0 until nRows - 1) {
                    val x0 = gx[r][midC] - ribOff; val y0 = gy[r][midC]
                    val x1 = gx[r + 1][midC] - ribOff; val y1 = gy[r + 1][midC]
                    val z0 = gz[r][midC]; val z1 = gz[r + 1][midC]
                    val w0 = hw * (if (r == nRows - 2) 0.65f else 1f)
                    trim.quad(x0, y0, z0 + w0, 1f, 0f, x0, y0, z0 - w0, 0f, 0f, x1, y1, z1 - w0, 0f, 1f, x1, y1, z1 + w0, 1f, 1f, -1f, 0f, 0f)
                }
            }
            if (addCrossRibs) {
                val cr = ((nRows - 1) * crossYFrac).toInt().coerceIn(1, nRows - 2)
                val hh = 0.013f
                for (c in 0 until cols) {
                    trim.quad(
                        gx[cr][c + 1] - ribOff, gy[cr][c + 1] + hh, gz[cr][c + 1], 1f, 0f,
                        gx[cr][c] - ribOff, gy[cr][c] + hh, gz[cr][c], 0f, 0f,
                        gx[cr][c] - ribOff, gy[cr][c] - hh, gz[cr][c], 0f, 1f,
                        gx[cr][c + 1] - ribOff, gy[cr][c + 1] - hh, gz[cr][c + 1], 1f, 1f,
                        -1f, 0f, 0f
                    )
                }
            }
            if (addChevronRib) {
                val rTop = 1.coerceAtMost(nRows - 3)
                val rBot = (nRows / 2 + 1).coerceAtMost(nRows - 2)
                val midC = cols / 2
                val hh = 0.015f
                fun chevSeg(r0: Int, c0: Int, r1: Int, c1: Int) {
                    trim.quad(
                        gx[r0][c0] - ribOff, gy[r0][c0] + hh, gz[r0][c0], 0f, 0f,
                        gx[r0][c0] - ribOff, gy[r0][c0] - hh, gz[r0][c0], 0f, 1f,
                        gx[r1][c1] - ribOff, gy[r1][c1] - hh, gz[r1][c1], 1f, 1f,
                        gx[r1][c1] - ribOff, gy[r1][c1] + hh, gz[r1][c1], 1f, 0f,
                        -1f, 0f, 0f
                    )
                }
                chevSeg(rTop, 0, rBot, midC)
                chevSeg(rBot, midC, rTop, cols)
            }
            if (addDiagStrap) {
                val hh = 0.014f
                for (i in 0 until 4) {
                    val f0 = i / 4f; val f1 = (i + 1) / 4f
                    val r0 = ((nRows - 1) * lerpF(0.18f, 0.84f, f0)).toInt().coerceIn(0, nRows - 1)
                    val r1 = ((nRows - 1) * lerpF(0.18f, 0.84f, f1)).toInt().coerceIn(0, nRows - 1)
                    val c0 = (cols * lerpF(0.12f, 0.88f, f0)).toInt().coerceIn(0, cols)
                    val c1 = (cols * lerpF(0.12f, 0.88f, f1)).toInt().coerceIn(0, cols)
                    trim.quad(
                        gx[r0][c0] - ribOff, gy[r0][c0] + hh, gz[r0][c0], 0f, 0f,
                        gx[r0][c0] - ribOff, gy[r0][c0] - hh, gz[r0][c0], 0f, 1f,
                        gx[r1][c1] - ribOff, gy[r1][c1] - hh, gz[r1][c1], 1f, 1f,
                        gx[r1][c1] - ribOff, gy[r1][c1] + hh, gz[r1][c1], 1f, 0f,
                        -1f, 0f, 0f
                    )
                }
            }
            if (bossY != null) {
                // Interpolate center X at bossY
                var bx = -rows[0].curveX - horizBow - rows[0].keelX
                for (r in 0 until nRows - 1) {
                    if (bossY <= rows[r].y && bossY >= rows[r + 1].y) {
                        val t = ((rows[r].y - bossY) / (rows[r].y - rows[r + 1].y).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                        bx = lerpF(gx[r][cols / 2], gx[r + 1][cols / 2], t)
                        break
                    }
                }
                addShieldBoss(trim, bx - th - 0.002f, bossY, 0f, bossRadius, bossDepth)
            }
            val span = rows.first().y - rows.last().y
            addRearStraps(trim, gx[nRows / 2][cols / 2] + th, span)
            return ShieldMesh(GlMesh(body.toArray()), GlMesh(trim.toArray()))
        }

        private fun buildRoundDiscShield(
            radius: Float,
            th: Float,
            dishDepth: Float,
            rimW: Float,
            bossRadius: Float,
            bossDepth: Float,
            spikedBoss: Boolean,
            radialBands: Int,
            singleFistGrip: Boolean
        ): ShieldMesh {
            val segs = 32
            val rings = 5
            val body = VertexAcc(segs * rings * 14 * 8)
            val trim = VertexAcc(segs * 24 * 8)

            fun dishX(frac: Float): Float = -dishDepth * (1f - frac * frac)

            for (r in 0 until rings) {
                val f0 = r.toFloat() / rings
                val f1 = (r + 1).toFloat() / rings
                val rad0 = radius * f0; val rad1 = radius * f1
                val x0 = dishX(f0); val x1 = dishX(f1)
                for (i in 0 until segs) {
                    val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                    val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                    val c0 = cos(a0); val s0 = sin(a0)
                    val c1 = cos(a1); val s1 = sin(a1)
                    val u0 = 0.5f + c0 * f0 * 0.5f; val v0 = 0.5f - s0 * f0 * 0.5f
                    val u1 = 0.5f + c1 * f0 * 0.5f; val v1 = 0.5f - s1 * f0 * 0.5f
                    val u2 = 0.5f + c1 * f1 * 0.5f; val v2 = 0.5f - s1 * f1 * 0.5f
                    val u3 = 0.5f + c0 * f1 * 0.5f; val v3 = 0.5f - s0 * f1 * 0.5f
                    val slope = (f0 + f1) * dishDepth * 1.8f
                    // Outer -X
                    body.quad(
                        x0 - th, s0 * rad0, c0 * rad0, u0, v0,
                        x1 - th, s0 * rad1, c0 * rad1, u3, v3,
                        x1 - th, s1 * rad1, c1 * rad1, u2, v2,
                        x0 - th, s1 * rad0, c1 * rad0, u1, v1,
                        -1f, s0 * slope, c0 * slope
                    )
                    // Inner +X
                    body.quad(
                        x0 + th, s1 * rad0, c1 * rad0, u1, v1,
                        x1 + th, s1 * rad1, c1 * rad1, u2, v2,
                        x1 + th, s0 * rad1, c0 * rad1, u3, v3,
                        x0 + th, s0 * rad0, c0 * rad0, u0, v0,
                        1f, -s0 * slope, -c0 * slope
                    )
                }
            }
            // Rolled outer steel rim
            val rimOut = th + 0.0032f
            val rIn = radius - rimW
            val xEdge = dishX(1f); val xIn = dishX(rIn / radius)
            for (i in 0 until segs) {
                val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                val t0 = i.toFloat() / segs; val t1 = (i + 1).toFloat() / segs
                // Outer edge cylinder wall
                trim.quad(
                    xEdge + rimOut, s0 * radius, c0 * radius, t0, 0f,
                    xEdge - rimOut, s0 * radius, c0 * radius, t0, 1f,
                    xEdge - rimOut, s1 * radius, c1 * radius, t1, 1f,
                    xEdge + rimOut, s1 * radius, c1 * radius, t1, 0f,
                    0f, (s0 + s1) * 0.5f, (c0 + c1) * 0.5f
                )
                // Front rolled rim face
                trim.quad(
                    xIn - rimOut, s0 * rIn, c0 * rIn, t0, 0f,
                    xEdge - rimOut, s0 * radius, c0 * radius, t0, 1f,
                    xEdge - rimOut, s1 * radius, c1 * radius, t1, 1f,
                    xIn - rimOut, s1 * rIn, c1 * rIn, t1, 0f,
                    -1f, 0f, 0f
                )
            }
            // Radial reinforcement straps
            if (radialBands > 0) {
                val hw = 0.012f
                val off = th + 0.0042f
                for (b in 0 until radialBands) {
                    val ang = (b.toFloat() / radialBands) * 2f * PI.toFloat() + PI.toFloat() * 0.25f
                    val ca = cos(ang); val sa = sin(ang)
                    val py = -ca * hw; val pz = sa * hw
                    for (r in 0 until 4) {
                        val f0 = lerpF(0.20f, 0.94f, r / 4f)
                        val f1 = lerpF(0.20f, 0.94f, (r + 1) / 4f)
                        val r0 = radius * f0; val r1 = radius * f1
                        val x0 = dishX(f0) - off; val x1 = dishX(f1) - off
                        trim.quad(
                            x0, sa * r0 - py, ca * r0 - pz, 0f, f0,
                            x1, sa * r1 - py, ca * r1 - pz, 0f, f1,
                            x1, sa * r1 + py, ca * r1 + pz, 1f, f1,
                            x0, sa * r0 + py, ca * r0 + pz, 1f, f0,
                            -1f, 0f, 0f
                        )
                    }
                }
            }
            addShieldBoss(trim, dishX(0f) - th - 0.002f, 0f, 0f, bossRadius, bossDepth, spiked = spikedBoss)
            if (singleFistGrip) {
                addBox(trim, dishX(0f) + th + 0.022f, 0f, 0f, 0.009f, 0.012f, 0.088f)
            } else {
                addRearStraps(trim, dishX(0.35f) + th, radius * 1.4f)
            }
            return ShieldMesh(GlMesh(body.toArray()), GlMesh(trim.toArray()))
        }

        /** 1. SCOUT_LEATHER — compact dished fist buckler. */
        private fun buildShieldBuckler(): ShieldMesh = buildRoundDiscShield(
            radius = 0.195f, th = 0.011f, dishDepth = 0.026f, rimW = 0.018f,
            bossRadius = 0.062f, bossDepth = 0.044f, spikedBoss = false,
            radialBands = 0, singleFistGrip = true
        )

        /** 2. REAVER_GAMBESON — compact curved targe with upper-front bouche lance notch. */
        private fun buildShieldTarge(): ShieldMesh = buildCurvedShield(
            rows = listOf(
                ShieldRow(0.245f, -0.175f, 0.115f, 0.004f),
                ShieldRow(0.185f, -0.188f, 0.095f, 0.014f), // bouche cutout on +Z front edge
                ShieldRow(0.115f, -0.192f, 0.165f, 0.022f),
                ShieldRow(0.010f, -0.190f, 0.188f, 0.026f),
                ShieldRow(-0.115f, -0.170f, 0.172f, 0.022f),
                ShieldRow(-0.220f, -0.120f, 0.120f, 0.010f),
                ShieldRow(-0.265f, -0.055f, 0.055f, 0.000f)
            ),
            th = 0.011f, horizBow = 0.046f, rimW = 0.017f,
            addDiagStrap = true, bossY = 0.01f, bossRadius = 0.042f, bossDepth = 0.026f
        )

        /** 3. GARRISON_MAIL — tall Norman teardrop kite shield. */
        private fun buildShieldKite(): ShieldMesh = buildCurvedShield(
            rows = listOf(
                ShieldRow(0.340f, -0.065f, 0.065f, 0.000f),
                ShieldRow(0.300f, -0.155f, 0.155f, 0.012f),
                ShieldRow(0.220f, -0.212f, 0.212f, 0.022f),
                ShieldRow(0.100f, -0.210f, 0.210f, 0.028f),
                ShieldRow(-0.050f, -0.172f, 0.172f, 0.024f),
                ShieldRow(-0.210f, -0.108f, 0.108f, 0.014f),
                ShieldRow(-0.340f, -0.044f, 0.044f, 0.006f),
                ShieldRow(-0.405f, -0.010f, 0.010f, 0.000f)
            ),
            th = 0.012f, horizBow = 0.058f, rimW = 0.018f,
            addCrossRibs = true, crossYFrac = 0.30f, bossY = 0.16f, bossRadius = 0.048f, bossDepth = 0.030f
        )

        /** 4. MERCENARY_SCALE — broad round rotella with 4 radial bands & spiked boss. */
        private fun buildShieldRound(): ShieldMesh = buildRoundDiscShield(
            radius = 0.275f, th = 0.012f, dishDepth = 0.038f, rimW = 0.022f,
            bossRadius = 0.064f, bossDepth = 0.046f, spikedBoss = true,
            radialBands = 4, singleFistGrip = false
        )

        /** 5. IRON_VOW_PLATE — tall gothic pavise / tower shield with central keel flute. */
        private fun buildShieldPavise(): ShieldMesh = buildCurvedShield(
            rows = listOf(
                ShieldRow(0.385f, -0.205f, 0.205f, 0.000f, keelX = 0.018f),
                ShieldRow(0.300f, -0.232f, 0.232f, 0.012f, keelX = 0.034f),
                ShieldRow(0.140f, -0.236f, 0.236f, 0.018f, keelX = 0.038f),
                ShieldRow(-0.040f, -0.226f, 0.226f, 0.018f, keelX = 0.038f),
                ShieldRow(-0.220f, -0.208f, 0.208f, 0.014f, keelX = 0.032f),
                ShieldRow(-0.370f, -0.186f, 0.186f, 0.006f, keelX = 0.022f),
                ShieldRow(-0.440f, -0.142f, 0.142f, 0.000f, keelX = 0.012f)
            ),
            th = 0.014f, horizBow = 0.068f, rimW = 0.024f,
            addCrossRibs = true, crossYFrac = 0.36f, addCenterKeelRib = true,
            bossY = 0.07f, bossRadius = 0.052f, bossDepth = 0.034f
        )

        /** 6. EXECUTIONER_PLATE — sharp-pointed gothic ecu/heater with concave top & chevron. */
        private fun buildShieldEcu(): ShieldMesh = buildCurvedShield(
            rows = listOf(
                ShieldRow(0.295f, -0.240f, 0.240f, 0.004f, keelX = 0.014f),
                ShieldRow(0.175f, -0.236f, 0.236f, 0.016f, keelX = 0.024f),
                ShieldRow(0.035f, -0.214f, 0.214f, 0.022f, keelX = 0.028f),
                ShieldRow(-0.115f, -0.168f, 0.168f, 0.018f, keelX = 0.024f),
                ShieldRow(-0.260f, -0.096f, 0.096f, 0.010f, keelX = 0.014f),
                ShieldRow(-0.390f, -0.008f, 0.008f, 0.000f, keelX = 0.004f)
            ),
            th = 0.013f, horizBow = 0.062f, rimW = 0.022f, topDip = 0.044f,
            addCenterKeelRib = true, addChevronRib = true
        )

        // =====================================================================
        // Weapon Heads & Blades
        // =====================================================================

        private fun buildSwordBlade(): GlMesh {
            // Hexagonal-diamond blade with ricasso flare, crisp bevels, and tapered armor-piercing tip
            val segs = 10
            val acc = VertexAcc((segs * 24 + 12) * 8)
            val zEnd = 0.78f
            val zTip = 1.04f
            for (i in 0 until segs) {
                val t0 = i.toFloat() / segs; val t1 = (i + 1).toFloat() / segs
                val z0 = t0 * zEnd; val z1 = t1 * zEnd
                val ric0 = if (t0 < 0.14f) 1.12f - (t0 / 0.14f) * 0.12f else 1.0f
                val ric1 = if (t1 < 0.14f) 1.12f - (t1 / 0.14f) * 0.12f else 1.0f
                val hw0 = lerpF(0.056f, 0.032f, t0) * ric0; val hw1 = lerpF(0.056f, 0.032f, t1) * ric1
                val ht0 = lerpF(0.020f, 0.011f, t0); val ht1 = lerpF(0.020f, 0.011f, t1)
                fun qf(x0a: Float, y0a: Float, x0b: Float, y0b: Float, x1a: Float, y1a: Float, x1b: Float, y1b: Float, nx: Float, ny: Float, u0: Float, u1: Float) {
                    acc.vert(x0a, y0a, z0, nx, ny, 0.04f, u0, t0)
                    acc.vert(x0b, y0b, z0, nx, ny, 0.04f, u1, t0)
                    acc.vert(x1b, y1b, z1, nx, ny, 0.04f, u1, t1)
                    acc.vert(x0a, y0a, z0, nx, ny, 0.04f, u0, t0)
                    acc.vert(x1b, y1b, z1, nx, ny, 0.04f, u1, t1)
                    acc.vert(x1a, y1a, z1, nx, ny, 0.04f, u0, t1)
                }
                qf(0f, ht0, hw0, 0f, 0f, ht1, hw1, 0f, 0.50f, 0.86f, 0.5f, 1.0f)
                qf(hw0, 0f, 0f, -ht0, hw1, 0f, 0f, -ht1, 0.50f, -0.86f, 1.0f, 0.5f)
                qf(0f, -ht0, -hw0, 0f, 0f, -ht1, -hw1, 0f, -0.50f, -0.86f, 0.5f, 0.0f)
                qf(-hw0, 0f, 0f, ht0, -hw1, 0f, 0f, ht1, -0.50f, 0.86f, 0.0f, 0.5f)
            }
            val hw = 0.032f; val ht = 0.011f
            fun tri(ax: Float, ay: Float, bx: Float, by: Float, nx: Float, ny: Float) {
                acc.vert(ax, ay, zEnd, nx, ny, 0.52f, 0.5f, 0.78f)
                acc.vert(bx, by, zEnd, nx, ny, 0.52f, 1f, 0.78f)
                acc.vert(0f, 0f, zTip, nx, ny, 0.52f, 0.5f, 1f)
            }
            tri(0f, ht, hw, 0f, 0.45f, 0.72f)
            tri(hw, 0f, 0f, -ht, 0.45f, -0.72f)
            tri(0f, -ht, -hw, 0f, -0.45f, -0.72f)
            tri(-hw, 0f, 0f, ht, -0.45f, 0.72f)
            return GlMesh(acc.toArray())
        }

        private fun buildAxeBlade(): GlMesh {
            // Swept bearded medieval battle axe blade (+X cutting edge) + flat rear hammer poll (-X)
            val cols = 14
            val acc = VertexAcc((cols * 18 + 30) * 8)
            for (i in 0 until cols) {
                val t0 = i.toFloat() / cols; val t1 = (i + 1).toFloat() / cols
                val z0 = -0.18f + t0 * 0.50f; val z1 = -0.18f + t1 * 0.50f
                // Asymmetric beard sweep drooping lower toward the haft
                val beard0 = (1f - t0) * (1f - t0) * -0.075f
                val beard1 = (1f - t1) * (1f - t1) * -0.075f
                val reach0 = 0.25f + sin(t0 * PI.toFloat()) * 0.24f
                val reach1 = 0.25f + sin(t1 * PI.toFloat()) * 0.24f
                val spineThick = 0.044f; val edgeThick = 0.006f
                acc.quad(0.02f, spineThick, z0, 0.5f, t0, reach0, edgeThick, z0 + beard0, 1f, t0, reach1, edgeThick, z1 + beard1, 1f, t1, 0.02f, spineThick, z1, 0.5f, t1, 0f, 1f, 0f)
                acc.quad(reach0, -edgeThick, z0 + beard0, 1f, t0, 0.02f, -spineThick, z0, 0.5f, t0, 0.02f, -spineThick, z1, 0.5f, t1, reach1, -edgeThick, z1 + beard1, 1f, t1, 0f, -1f, 0f)
                acc.quad(reach0, edgeThick, z0 + beard0, 0.9f, t0, reach0, -edgeThick, z0 + beard0, 1f, t0, reach1, -edgeThick, z1 + beard1, 1f, t1, reach1, edgeThick, z1 + beard1, 0.9f, t1, 1f, 0f, 0f)
            }
            // Rear forged hammer poll
            acc.quad(-0.02f, 0.036f, -0.055f, 0.3f, 0f, -0.135f, 0.030f, -0.048f, 0.1f, 0f, -0.135f, 0.030f, 0.052f, 0.1f, 1f, -0.02f, 0.036f, 0.058f, 0.3f, 1f, 0f, 1f, 0f)
            acc.quad(-0.135f, -0.030f, -0.048f, 0.1f, 0f, -0.02f, -0.036f, -0.055f, 0.3f, 0f, -0.02f, -0.036f, 0.058f, 0.3f, 1f, -0.135f, -0.030f, 0.052f, 0.1f, 1f, 0f, -1f, 0f)
            acc.quad(-0.135f, 0.030f, -0.048f, 0f, 0f, -0.135f, -0.030f, -0.048f, 0.2f, 0f, -0.135f, -0.030f, 0.052f, 0.2f, 1f, -0.135f, 0.030f, 0.052f, 0f, 1f, -1f, 0f, 0f)
            return GlMesh(acc.toArray())
        }

        private fun buildMaceHead(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.17f, rx = 0.054f, rzFront = 0.054f),
                Ring(-0.10f, rx = 0.118f, rzFront = 0.118f, flangeCount = 7, flangeDepth = 0.48f),
                Ring(0.01f, rx = 0.136f, rzFront = 0.136f, flangeCount = 7, flangeDepth = 0.56f),
                Ring(0.11f, rx = 0.104f, rzFront = 0.104f, flangeCount = 7, flangeDepth = 0.42f),
                Ring(0.18f, rx = 0.048f, rzFront = 0.048f),
                Ring(0.32f, rx = 0.012f, rzFront = 0.012f) // top armor-piercing finial spike
            ),
            segments = 42
        )

        private fun buildSaberBlade(): GlMesh {
            // Sweeping curved cavalry saber with false-edge yelman tip
            val segs = 16
            val len = 0.94f
            val acc = VertexAcc(segs * 18 * 8)
            for (i in 0 until segs) {
                val t0 = i.toFloat() / segs; val t1 = (i + 1).toFloat() / segs
                val z0 = t0 * len; val z1 = t1 * len
                val c0 = t0 * t0 * 0.155f; val c1 = t1 * t1 * 0.155f
                val w0 = 0.042f + sin(t0 * PI.toFloat() * 0.88f) * 0.032f
                val w1 = (0.042f + sin(t1 * PI.toFloat() * 0.88f) * 0.032f) * (if (i == segs - 1) 0.12f else 1f)
                val sp = lerpF(0.020f, 0.008f, t0)
                acc.quad(c0, sp, z0, 0.45f, t0, c0 + w0, 0.004f, z0, 1f, t0, c1 + w1, 0.004f, z1, 1f, t1, c1, sp, z1, 0.45f, t1, 0f, 1f, 0f)
                acc.quad(c0 + w0, -0.004f, z0, 1f, t0, c0, -sp, z0, 0.45f, t0, c1, -sp, z1, 0.45f, t1, c1 + w1, -0.004f, z1, 1f, t1, 0f, -1f, 0f)
                acc.quad(c0, -sp, z0, 0.30f, t0, c0, sp, z0, 0.65f, t0, c1, sp, z1, 0.65f, t1, c1, -sp, z1, 0.30f, t1, -1f, 0f, 0f)
            }
            return GlMesh(acc.toArray())
        }

        private fun buildHalberdHead(): GlMesh {
            // Crescent axe blade (+X), long diamond thrusting spike (+Z), and hooked armor-piercing fluke (-X)
            val cols = 10
            val acc = VertexAcc((cols * 18 + 30) * 8)
            fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, nx: Float, ny: Float, nz: Float) {
                acc.vert(ax, ay, az, nx, ny, nz, 0.4f, 0f)
                acc.vert(bx, by, bz, nx, ny, nz, 0.9f, 0f)
                acc.vert(cx, cy, cz, nx, ny, nz, 0.5f, 1f)
            }
            tri(0f, 0.026f, 0f, 0.058f, 0f, 0f, 0f, 0f, 0.66f, 0.5f, 0.8f, 0.35f)
            tri(0.058f, 0f, 0f, 0f, -0.026f, 0f, 0f, 0f, 0.66f, 0.5f, -0.8f, 0.35f)
            tri(0f, -0.026f, 0f, -0.058f, 0f, 0f, 0f, 0f, 0.66f, -0.5f, -0.8f, 0.35f)
            tri(-0.058f, 0f, 0f, 0f, 0.026f, 0f, 0f, 0f, 0.66f, -0.5f, 0.8f, 0.35f)
            for (i in 0 until cols) {
                val t0 = i.toFloat() / cols; val t1 = (i + 1).toFloat() / cols
                val z0 = -0.24f + t0 * 0.42f; val z1 = -0.24f + t1 * 0.42f
                val r0 = 0.28f + sin(t0 * PI.toFloat()) * 0.16f
                val r1 = 0.28f + sin(t1 * PI.toFloat()) * 0.16f
                acc.quad(0.02f, 0.030f, z0, 0.48f, t0, r0, 0.006f, z0, 1f, t0, r1, 0.006f, z1, 1f, t1, 0.02f, 0.030f, z1, 0.48f, t1, 0f, 1f, 0f)
                acc.quad(r0, -0.006f, z0, 1f, t0, 0.02f, -0.030f, z0, 0.48f, t0, 0.02f, -0.030f, z1, 0.48f, t1, r1, -0.006f, z1, 1f, t1, 0f, -1f, 0f)
                acc.quad(r0, 0.006f, z0, 0.9f, t0, r0, -0.006f, z0, 1f, t0, r1, -0.006f, z1, 1f, t1, r1, 0.006f, z1, 0.9f, t1, 1f, 0f, 0f)
            }
            // Hooked rear fluke curving downward slightly
            tri(-0.02f, 0.024f, -0.09f, -0.02f, 0.024f, 0.09f, -0.34f, 0f, -0.06f, -0.38f, 0.92f, 0f)
            tri(-0.02f, -0.024f, 0.09f, -0.02f, -0.024f, -0.09f, -0.34f, 0f, -0.06f, -0.38f, -0.92f, 0f)
            return GlMesh(acc.toArray())
        }
    }
}

package com.example.gl

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-detail procedural smooth-shaded anatomical meshes for the hero warrior
 * (~2.8x-3.1x denser than the original low-poly build, ~6,800 triangles total).
 * Proportions match a tall, heavy, broad-shouldered strongman build
 * (~1.74 world units tall, grounded with boot soles at y = 0).
 */
class HeroMeshSet(
    val pelvis: GlMesh,
    val torso: GlMesh,
    val cuirassPlate: GlMesh,
    val skirt: GlMesh,
    val belt: GlMesh,
    val neck: GlMesh,
    val head: GlMesh,
    val hairCap: GlMesh,
    val browRidge: GlMesh,
    val nose: GlMesh,
    val upperArm: GlMesh,
    val forearm: GlMesh,
    val gauntlet: GlMesh,
    val thigh: GlMesh,
    val calf: GlMesh,
    val boot: GlMesh,
    val pauldron: GlMesh,
    val jointCap: GlMesh,
    val capeTop: GlMesh,
    val capeLower: GlMesh,
    val helmBarbute: GlMesh,
    val helmExecutioner: GlMesh,
    val helmKettle: GlMesh,
    val shieldHeater: GlMesh,
    val shieldBuckler: GlMesh,
    val swordBlade: GlMesh,
    val axeBlade: GlMesh,
    val maceHead: GlMesh,
    val saberBlade: GlMesh,
    val halberdHead: GlMesh,
    val cylinder: GlMesh,
    val cube: GlMesh
) {
    fun dispose() {
        pelvis.dispose(); torso.dispose(); cuirassPlate.dispose(); skirt.dispose(); belt.dispose()
        neck.dispose(); head.dispose(); hairCap.dispose(); browRidge.dispose(); nose.dispose()
        upperArm.dispose(); forearm.dispose(); gauntlet.dispose()
        thigh.dispose(); calf.dispose(); boot.dispose()
        pauldron.dispose(); jointCap.dispose(); capeTop.dispose(); capeLower.dispose()
        helmBarbute.dispose(); helmExecutioner.dispose(); helmKettle.dispose()
        shieldHeater.dispose(); shieldBuckler.dispose()
        swordBlade.dispose(); axeBlade.dispose(); maceHead.dispose()
        saberBlade.dispose(); halberdHead.dispose()
        cylinder.dispose(); cube.dispose()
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
        val backSplit: Float = 0f,
        val keelBulge: Float = 0f,
        val flangeCount: Int = 0,
        val flangeDepth: Float = 0f
    )

    companion object {
        fun build(): HeroMeshSet {
            return HeroMeshSet(
                pelvis = buildPelvis(),
                torso = buildTorso(),
                cuirassPlate = buildCuirassPlate(),
                skirt = buildSkirt(),
                belt = buildBelt(),
                neck = buildNeck(),
                head = buildHead(),
                hairCap = buildHairCap(),
                browRidge = buildBrowRidge(),
                nose = buildNose(),
                upperArm = buildUpperArm(),
                forearm = buildForearm(),
                gauntlet = buildGauntlet(),
                thigh = buildThigh(),
                calf = buildCalf(),
                boot = buildBoot(),
                pauldron = buildPauldron(),
                jointCap = buildJointCap(),
                capeTop = buildCapeSegment(topW = 0.44f, botW = 0.56f, length = 0.44f, curveBack = 0.06f, pleatAmp = 0.016f),
                capeLower = buildCapeSegment(topW = 0.56f, botW = 0.70f, length = 0.46f, curveBack = 0.055f, pleatAmp = 0.022f),
                helmBarbute = buildHelmBarbute(),
                helmExecutioner = buildHelmExecutioner(),
                helmKettle = buildHelmKettle(),
                shieldHeater = buildShieldHeater(),
                shieldBuckler = buildShieldBuckler(),
                swordBlade = buildSwordBlade(),
                axeBlade = buildAxeBlade(),
                maceHead = buildMaceHead(),
                saberBlade = buildSaberBlade(),
                halberdHead = buildHalberdHead(),
                cylinder = MeshBuilder.buildCylinder(20),
                cube = MeshBuilder.buildUnitCube()
            )
        }

        /** Catmull-Rom interpolation across rings for silky organic silhouettes. */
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
                            rx = catmull(p0.rx, p1.rx, p2.rx, p3.rx, t).coerceAtLeast(0.004f),
                            rzFront = catmull(p0.rzFront, p1.rzFront, p2.rzFront, p3.rzFront, t).coerceAtLeast(0.004f),
                            rzBack = catmull(p0.rzBack, p1.rzBack, p2.rzBack, p3.rzBack, t).coerceAtLeast(0.004f),
                            offsetZ = catmull(p0.offsetZ, p1.offsetZ, p2.offsetZ, p3.offsetZ, t),
                            offsetX = catmull(p0.offsetX, p1.offsetX, p2.offsetX, p3.offsetX, t),
                            squareness = lerpF(p1.squareness, p2.squareness, t).coerceIn(0f, 0.9f),
                            pecBulge = lerpF(p1.pecBulge, p2.pecBulge, t).coerceAtLeast(0f),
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

        /**
         * Generic smooth-shaded loft generator along Y with Catmull-Rom profile smoothing.
         * Local coordinates: +Z forward, +Y up, +X weapon side, -X shield side.
         */
        private fun buildLoft(
            rawRings: List<Ring>,
            segments: Int = 24,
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

                    var x = ring.offsetX + sx * rx
                    var z = ring.offsetZ + sz * rz

                    // Sculpted pectoral separation & rounded chest mass
                    if (ring.pecBulge > 0f && sa > 0.12f) {
                        val lobe = sin((abs(ca) * 0.85f).coerceIn(0f, 1f) * PI.toFloat())
                        val centerCrease = abs(ca).coerceIn(0f, 0.34f) / 0.34f
                        z += ring.pecBulge * sa * (0.35f + 0.65f * lobe) * (0.72f + 0.28f * centerCrease)
                    }
                    // Subtle gothic central breastplate keel ridge
                    if (ring.keelBulge > 0f && sa > 0.30f) {
                        val ridge = (1f - (abs(ca) / 0.34f)).coerceIn(0f, 1f)
                        z += ring.keelBulge * sa * ridge * ridge
                    }
                    // Spine / gluteal furrow on back
                    if (ring.backSplit > 0f && sa < -0.18f) {
                        val furrow = 1f - abs(ca).coerceIn(0f, 0.36f) / 0.36f
                        z += ring.backSplit * (-sa) * furrow * 0.68f
                    }
                    px[r][c] = x
                    py[r][c] = ring.y
                    pz[r][c] = z
                }
            }

            // Smooth outward normals via central differences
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

        private fun buildPelvis(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.12f, rx = 0.165f, rzFront = 0.122f, rzBack = 0.168f, squareness = 0.25f, backSplit = 0.032f),
                Ring(-0.02f, rx = 0.228f, rzFront = 0.158f, rzBack = 0.212f, squareness = 0.30f, backSplit = 0.038f),
                Ring(0.08f, rx = 0.222f, rzFront = 0.168f, rzBack = 0.174f, squareness = 0.30f, backSplit = 0.022f),
                Ring(0.15f, rx = 0.212f, rzFront = 0.166f, rzBack = 0.158f, squareness = 0.35f)
            ),
            segments = 24
        )

        private fun buildTorso(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.02f, rx = 0.216f, rzFront = 0.166f, rzBack = 0.156f, squareness = 0.35f),
                Ring(0.12f, rx = 0.230f, rzFront = 0.184f, rzBack = 0.166f, offsetZ = 0.010f, squareness = 0.36f, backSplit = 0.022f),
                Ring(0.27f, rx = 0.272f, rzFront = 0.198f, rzBack = 0.192f, offsetZ = 0.016f, squareness = 0.38f, pecBulge = 0.022f, backSplit = 0.034f),
                Ring(0.41f, rx = 0.308f, rzFront = 0.214f, rzBack = 0.204f, offsetZ = 0.022f, squareness = 0.42f, pecBulge = 0.048f, backSplit = 0.038f),
                Ring(0.50f, rx = 0.278f, rzFront = 0.172f, rzBack = 0.180f, offsetZ = 0.008f, squareness = 0.32f),
                Ring(0.56f, rx = 0.146f, rzFront = 0.124f, rzBack = 0.130f)
            ),
            segments = 28
        )

        private fun buildCuirassPlate(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.13f, rx = 0.244f, rzFront = 0.200f, rzBack = 0.182f, offsetZ = 0.012f, squareness = 0.42f, keelBulge = 0.018f),
                Ring(0.29f, rx = 0.288f, rzFront = 0.224f, rzBack = 0.208f, offsetZ = 0.018f, squareness = 0.46f, pecBulge = 0.038f, keelBulge = 0.028f),
                Ring(0.42f, rx = 0.320f, rzFront = 0.230f, rzBack = 0.216f, offsetZ = 0.024f, squareness = 0.48f, pecBulge = 0.048f, keelBulge = 0.022f),
                Ring(0.505f, rx = 0.282f, rzFront = 0.184f, rzBack = 0.190f, offsetZ = 0.010f, squareness = 0.36f)
            ),
            segments = 28
        )

        private fun buildSkirt(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.245f, rx = 0.280f, rzFront = 0.210f, rzBack = 0.234f, squareness = 0.38f),
                Ring(-0.08f, rx = 0.248f, rzFront = 0.188f, rzBack = 0.214f, squareness = 0.38f),
                Ring(0.065f, rx = 0.230f, rzFront = 0.176f, rzBack = 0.176f, squareness = 0.35f)
            ),
            segments = 26,
            capBottom = false
        )

        private fun buildBelt(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.048f, rx = 0.234f, rzFront = 0.184f, rzBack = 0.184f, squareness = 0.38f),
                Ring(0.048f, rx = 0.234f, rzFront = 0.186f, rzBack = 0.178f, squareness = 0.38f)
            ),
            segments = 24
        )

        private fun buildNeck(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.02f, rx = 0.106f, rzFront = 0.098f, rzBack = 0.106f),
                Ring(0.06f, rx = 0.090f, rzFront = 0.088f, rzBack = 0.092f),
                Ring(0.135f, rx = 0.085f, rzFront = 0.086f, rzBack = 0.088f)
            ),
            segments = 20
        )

        private fun buildHead(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.00f, rx = 0.072f, rzFront = 0.110f, rzBack = 0.062f, offsetZ = 0.024f, squareness = 0.56f),
                Ring(0.06f, rx = 0.104f, rzFront = 0.120f, rzBack = 0.090f, offsetZ = 0.012f, squareness = 0.50f),
                Ring(0.13f, rx = 0.110f, rzFront = 0.122f, rzBack = 0.114f, offsetZ = 0.004f, squareness = 0.34f),
                Ring(0.20f, rx = 0.114f, rzFront = 0.124f, rzBack = 0.124f, squareness = 0.28f),
                Ring(0.26f, rx = 0.102f, rzFront = 0.110f, rzBack = 0.116f, offsetZ = -0.004f, squareness = 0.18f),
                Ring(0.298f, rx = 0.058f, rzFront = 0.062f, rzBack = 0.068f, offsetZ = -0.006f)
            ),
            segments = 26
        )

        private fun buildHairCap(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.085f, rx = 0.114f, rzFront = 0.018f, rzBack = 0.124f, offsetZ = -0.020f),
                Ring(0.175f, rx = 0.120f, rzFront = 0.080f, rzBack = 0.132f, offsetZ = -0.014f, squareness = 0.24f),
                Ring(0.245f, rx = 0.117f, rzFront = 0.122f, rzBack = 0.128f, offsetZ = -0.004f, squareness = 0.26f),
                Ring(0.300f, rx = 0.090f, rzFront = 0.096f, rzBack = 0.100f, offsetZ = -0.004f, squareness = 0.20f),
                Ring(0.314f, rx = 0.036f, rzFront = 0.040f, rzBack = 0.042f, offsetZ = -0.004f)
            ),
            segments = 24
        )

        private fun buildBrowRidge(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.016f, rx = 0.088f, rzFront = 0.028f, rzBack = 0.014f, squareness = 0.5f),
                Ring(0.016f, rx = 0.092f, rzFront = 0.032f, rzBack = 0.016f, squareness = 0.5f)
            ),
            segments = 16
        )

        private fun buildNose(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.032f, rx = 0.024f, rzFront = 0.036f, rzBack = 0.012f, offsetZ = 0.008f),
                Ring(0.000f, rx = 0.021f, rzFront = 0.029f, rzBack = 0.012f, offsetZ = 0.006f),
                Ring(0.036f, rx = 0.014f, rzFront = 0.018f, rzBack = 0.010f)
            ),
            segments = 14
        )

        private fun buildUpperArm(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.34f, rx = 0.072f, rzFront = 0.078f, rzBack = 0.076f),
                Ring(-0.22f, rx = 0.096f, rzFront = 0.110f, rzBack = 0.104f, offsetZ = 0.005f), // bicep/tricep
                Ring(-0.10f, rx = 0.116f, rzFront = 0.120f, rzBack = 0.118f), // deltoid
                Ring(0.02f, rx = 0.102f, rzFront = 0.106f, rzBack = 0.106f)
            ),
            segments = 22
        )

        private fun buildForearm(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.32f, rx = 0.056f, rzFront = 0.060f, rzBack = 0.060f),
                Ring(-0.20f, rx = 0.076f, rzFront = 0.080f, rzBack = 0.078f),
                Ring(-0.08f, rx = 0.092f, rzFront = 0.096f, rzBack = 0.092f),
                Ring(0.01f, rx = 0.074f, rzFront = 0.078f, rzBack = 0.078f)
            ),
            segments = 20
        )

        private fun buildGauntlet(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.10f, rx = 0.055f, rzFront = 0.064f, rzBack = 0.060f, squareness = 0.45f),
                Ring(-0.04f, rx = 0.070f, rzFront = 0.080f, rzBack = 0.070f, squareness = 0.45f),
                Ring(0.02f, rx = 0.065f, rzFront = 0.068f, rzBack = 0.068f, squareness = 0.35f)
            ),
            segments = 20
        )

        private fun buildThigh(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.44f, rx = 0.094f, rzFront = 0.100f, rzBack = 0.096f),
                Ring(-0.30f, rx = 0.120f, rzFront = 0.136f, rzBack = 0.124f, offsetZ = 0.008f),
                Ring(-0.14f, rx = 0.144f, rzFront = 0.156f, rzBack = 0.150f, offsetZ = 0.006f),
                Ring(0.03f, rx = 0.138f, rzFront = 0.146f, rzBack = 0.152f)
            ),
            segments = 24
        )

        private fun buildCalf(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.42f, rx = 0.068f, rzFront = 0.074f, rzBack = 0.078f),
                Ring(-0.27f, rx = 0.090f, rzFront = 0.088f, rzBack = 0.114f, offsetZ = -0.010f),
                Ring(-0.14f, rx = 0.108f, rzFront = 0.100f, rzBack = 0.130f, offsetZ = -0.016f),
                Ring(0.01f, rx = 0.094f, rzFront = 0.100f, rzBack = 0.096f)
            ),
            segments = 24
        )

        private fun buildBoot(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.085f, rx = 0.090f, rzFront = 0.218f, rzBack = 0.096f, offsetZ = 0.068f, squareness = 0.52f),
                Ring(-0.025f, rx = 0.085f, rzFront = 0.192f, rzBack = 0.094f, offsetZ = 0.056f, squareness = 0.46f),
                Ring(0.035f, rx = 0.079f, rzFront = 0.100f, rzBack = 0.094f, offsetZ = 0.008f, squareness = 0.28f),
                Ring(0.112f, rx = 0.084f, rzFront = 0.090f, rzBack = 0.092f)
            ),
            segments = 24
        )

        private fun buildPauldron(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.12f, rx = 0.152f, rzFront = 0.164f, rzBack = 0.164f, squareness = 0.24f),
                Ring(-0.02f, rx = 0.166f, rzFront = 0.172f, rzBack = 0.172f, squareness = 0.22f),
                Ring(0.08f, rx = 0.130f, rzFront = 0.134f, rzBack = 0.134f),
                Ring(0.145f, rx = 0.056f, rzFront = 0.060f, rzBack = 0.060f)
            ),
            segments = 24
        )

        /** Smooth domed steel cap for knee poleyns, elbow couters, and decorative medallions. */
        private fun buildJointCap(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.5f, rx = 0.18f, rzFront = 0.18f),
                Ring(-0.26f, rx = 0.44f, rzFront = 0.44f),
                Ring(0.0f, rx = 0.50f, rzFront = 0.50f),
                Ring(0.26f, rx = 0.44f, rzFront = 0.44f),
                Ring(0.5f, rx = 0.18f, rzFront = 0.18f)
            ),
            segments = 16,
            smoothSubdiv = 1
        )

        /**
         * Curved draped cloak segment with subtle vertical cloth pleats & smooth normals.
         */
        private fun buildCapeSegment(
            topW: Float,
            botW: Float,
            length: Float,
            curveBack: Float,
            pleatAmp: Float
        ): GlMesh {
            val cols = 12
            val rows = 4
            val t = 0.036f
            val acc = VertexAcc((cols * rows * 12 + rows * 12) * 8)

            fun capeZ(f: Float, rv: Float): Float {
                val arch = -sin(f * PI.toFloat()) * 0.045f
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
                    val x0t = (f0 - 0.5f) * w0
                    val x1t = (f1 - 0.5f) * w0
                    val x0b = (f0 - 0.5f) * w1
                    val x1b = (f1 - 0.5f) * w1
                    val z0t = capeZ(f0, rv0)
                    val z1t = capeZ(f1, rv0)
                    val z0b = capeZ(f0, rv1)
                    val z1b = capeZ(f1, rv1)

                    // Approximate smooth wave normal across pleat
                    val nBias = -cos(((f0 + f1) * 0.5f) * PI.toFloat() * 6f) * 0.25f

                    // Outer back face (-Z)
                    acc.quad(
                        x1t, y0, z1t - t * 0.5f, f1, rv0,
                        x0t, y0, z0t - t * 0.5f, f0, rv0,
                        x0b, y1, z0b - t * 0.5f, f0, rv1,
                        x1b, y1, z1b - t * 0.5f, f1, rv1,
                        nBias, 0.12f, -1f
                    )
                    // Inner front face (+Z)
                    acc.quad(
                        x0t, y0, z0t + t * 0.5f, f0, rv0,
                        x1t, y0, z1t + t * 0.5f, f1, rv0,
                        x1b, y1, z1b + t * 0.5f, f1, rv1,
                        x0b, y1, z0b + t * 0.5f, f0, rv1,
                        -nBias, -0.10f, 1f
                    )
                }
                // Left/right hem edges
                val xl0 = -w0 * 0.5f; val xl1 = -w1 * 0.5f
                val xr0 = w0 * 0.5f; val xr1 = w1 * 0.5f
                val zl0 = capeZ(0f, rv0); val zl1 = capeZ(0f, rv1)
                val zr0 = capeZ(1f, rv0); val zr1 = capeZ(1f, rv1)
                acc.quad(
                    xl0, y0, zl0 + t * 0.5f, 0f, rv0,
                    xl0, y0, zl0 - t * 0.5f, 1f, rv0,
                    xl1, y1, zl1 - t * 0.5f, 1f, rv1,
                    xl1, y1, zl1 + t * 0.5f, 0f, rv1,
                    -1f, 0f, 0f
                )
                acc.quad(
                    xr0, y0, zr0 - t * 0.5f, 0f, rv0,
                    xr0, y0, zr0 + t * 0.5f, 1f, rv0,
                    xr1, y1, zr1 + t * 0.5f, 1f, rv1,
                    xr1, y1, zr1 - t * 0.5f, 0f, rv1,
                    1f, 0f, 0f
                )
            }
            return GlMesh(acc.toArray())
        }

        private fun buildHelmBarbute(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.02f, rx = 0.134f, rzFront = 0.150f, rzBack = 0.146f, squareness = 0.42f),
                Ring(0.08f, rx = 0.140f, rzFront = 0.158f, rzBack = 0.152f, squareness = 0.45f),
                Ring(0.18f, rx = 0.144f, rzFront = 0.162f, rzBack = 0.158f, squareness = 0.35f, keelBulge = 0.012f),
                Ring(0.27f, rx = 0.130f, rzFront = 0.142f, rzBack = 0.148f, squareness = 0.24f),
                Ring(0.335f, rx = 0.068f, rzFront = 0.075f, rzBack = 0.084f)
            ),
            segments = 24
        )

        private fun buildHelmExecutioner(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.03f, rx = 0.152f, rzFront = 0.164f, rzBack = 0.164f, squareness = 0.48f),
                Ring(0.12f, rx = 0.146f, rzFront = 0.158f, rzBack = 0.158f, squareness = 0.50f, keelBulge = 0.010f),
                Ring(0.28f, rx = 0.140f, rzFront = 0.150f, rzBack = 0.150f, squareness = 0.48f),
                Ring(0.335f, rx = 0.120f, rzFront = 0.128f, rzBack = 0.128f, squareness = 0.45f)
            ),
            segments = 24
        )

        private fun buildHelmKettle(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(0.14f, rx = 0.232f, rzFront = 0.246f, rzBack = 0.246f),
                Ring(0.17f, rx = 0.214f, rzFront = 0.228f, rzBack = 0.228f),
                Ring(0.20f, rx = 0.144f, rzFront = 0.154f, rzBack = 0.154f),
                Ring(0.28f, rx = 0.124f, rzFront = 0.134f, rzBack = 0.134f),
                Ring(0.335f, rx = 0.056f, rzFront = 0.060f, rzBack = 0.060f)
            ),
            segments = 28
        )

        /** Curved subdivided oak heater shield facing -X (normal along -X). */
        private fun buildShieldHeater(): GlMesh {
            val cols = 6
            val yRows = listOf(
                Triple(0.30f, 0.230f, 0.000f),
                Triple(0.18f, 0.236f, 0.018f),
                Triple(0.06f, 0.228f, 0.028f),
                Triple(-0.08f, 0.198f, 0.028f),
                Triple(-0.22f, 0.132f, 0.018f),
                Triple(-0.34f, 0.024f, 0.000f)
            )
            val th = 0.044f
            val acc = VertexAcc(yRows.size * cols * 16 * 8)
            for (r in 0 until yRows.size - 1) {
                val (y0, w0, curve0) = yRows[r]
                val (y1, w1, curve1) = yRows[r + 1]
                val v0 = r.toFloat() / (yRows.size - 1)
                val v1 = (r + 1).toFloat() / (yRows.size - 1)
                for (c in 0 until cols) {
                    val u0 = c.toFloat() / cols
                    val u1 = (c + 1).toFloat() / cols
                    val f0 = (u0 - 0.5f) * 2f
                    val f1 = (u1 - 0.5f) * 2f
                    val z0t = f0 * w0; val z1t = f1 * w0
                    val z0b = f0 * w1; val z1b = f1 * w1
                    val x0t = -curve0 - (1f - f0 * f0) * 0.036f
                    val x1t = -curve0 - (1f - f1 * f1) * 0.036f
                    val x0b = -curve1 - (1f - f0 * f0) * 0.036f
                    val x1b = -curve1 - (1f - f1 * f1) * 0.036f
                    val nz = (f0 + f1) * 0.18f

                    // Outer face (-X)
                    acc.quad(
                        x1t - th, y0, z1t, u1, v0,
                        x0t - th, y0, z0t, u0, v0,
                        x0b - th, y1, z0b, u0, v1,
                        x1b - th, y1, z1b, u1, v1,
                        -1f, 0f, nz
                    )
                    // Inner face (+X)
                    acc.quad(
                        x0t + th, y0, z0t, u0, v0,
                        x1t + th, y0, z1t, u1, v0,
                        x1b + th, y1, z1b, u1, v1,
                        x0b + th, y1, z0b, u0, v1,
                        1f, 0f, -nz
                    )
                }
                // Side edges
                acc.quad(-curve0 + th, y0, w0, 0f, v0, -curve0 - th, y0, w0, 1f, v0, -curve1 - th, y1, w1, 1f, v1, -curve1 + th, y1, w1, 0f, v1, 0f, 0f, 1f)
                acc.quad(-curve0 - th, y0, -w0, 0f, v0, -curve0 + th, y0, -w0, 1f, v0, -curve1 + th, y1, -w1, 1f, v1, -curve1 - th, y1, -w1, 0f, v1, 0f, 0f, -1f)
            }
            val (yt, wt, ct) = yRows.first()
            acc.quad(-ct + th, yt, -wt, 0f, 0f, -ct - th, yt, -wt, 1f, 0f, -ct - th, yt, wt, 1f, 1f, -ct + th, yt, wt, 0f, 1f, 0f, 1f, 0f)
            return GlMesh(acc.toArray())
        }

        private fun buildShieldBuckler(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.025f, rx = 0.21f, rzFront = 0.21f),
                Ring(0.015f, rx = 0.215f, rzFront = 0.215f),
                Ring(0.058f, rx = 0.085f, rzFront = 0.085f)
            ),
            segments = 24
        )

        /** Multi-segment beveled fuller sword blade along +Z (0..0.98). */
        private fun buildSwordBlade(): GlMesh {
            val segs = 6
            val acc = VertexAcc((segs * 24 + 12) * 8)
            val zEnd = 0.74f
            val zTip = 0.99f
            for (i in 0 until segs) {
                val t0 = i.toFloat() / segs
                val t1 = (i + 1).toFloat() / segs
                val z0 = t0 * zEnd; val z1 = t1 * zEnd
                val hw0 = lerpF(0.054f, 0.036f, t0); val hw1 = lerpF(0.054f, 0.036f, t1)
                val ht0 = lerpF(0.022f, 0.016f, t0); val ht1 = lerpF(0.022f, 0.016f, t1)
                fun qf(x0a: Float, y0a: Float, x0b: Float, y0b: Float, x1a: Float, y1a: Float, x1b: Float, y1b: Float, nx: Float, ny: Float, u0: Float, u1: Float) {
                    acc.vert(x0a, y0a, z0, nx, ny, 0.05f, u0, t0)
                    acc.vert(x0b, y0b, z0, nx, ny, 0.05f, u1, t0)
                    acc.vert(x1b, y1b, z1, nx, ny, 0.05f, u1, t1)
                    acc.vert(x0a, y0a, z0, nx, ny, 0.05f, u0, t0)
                    acc.vert(x1b, y1b, z1, nx, ny, 0.05f, u1, t1)
                    acc.vert(x1a, y1a, z1, nx, ny, 0.05f, u0, t1)
                }
                qf(0f, ht0, hw0, 0f, 0f, ht1, hw1, 0f, 0.55f, 0.83f, 0.5f, 1.0f)
                qf(hw0, 0f, 0f, -ht0, hw1, 0f, 0f, -ht1, 0.55f, -0.83f, 1.0f, 0.5f)
                qf(0f, -ht0, -hw0, 0f, 0f, -ht1, -hw1, 0f, -0.55f, -0.83f, 0.5f, 0.0f)
                qf(-hw0, 0f, 0f, ht0, -hw1, 0f, 0f, ht1, -0.55f, 0.83f, 0.0f, 0.5f)
            }
            val hw = 0.036f; val ht = 0.016f
            fun tri(ax: Float, ay: Float, bx: Float, by: Float, nx: Float, ny: Float) {
                acc.vert(ax, ay, zEnd, nx, ny, 0.52f, 0.5f, 0.75f)
                acc.vert(bx, by, zEnd, nx, ny, 0.52f, 1f, 0.75f)
                acc.vert(0f, 0f, zTip, nx, ny, 0.52f, 0.5f, 1f)
            }
            tri(0f, ht, hw, 0f, 0.45f, 0.72f)
            tri(hw, 0f, 0f, -ht, 0.45f, -0.72f)
            tri(0f, -ht, -hw, 0f, -0.45f, -0.72f)
            tri(-hw, 0f, 0f, ht, -0.45f, 0.72f)
            return GlMesh(acc.toArray())
        }

        private fun buildAxeBlade(): GlMesh {
            val cols = 10
            val acc = VertexAcc(cols * 18 * 8)
            for (i in 0 until cols) {
                val t0 = i.toFloat() / cols; val t1 = (i + 1).toFloat() / cols
                val z0 = -0.15f + t0 * 0.46f; val z1 = -0.15f + t1 * 0.46f
                val reach0 = 0.24f + sin(t0 * PI.toFloat()) * 0.21f
                val reach1 = 0.24f + sin(t1 * PI.toFloat()) * 0.21f
                val spineThick = 0.046f; val edgeThick = 0.008f
                acc.quad(0.02f, spineThick, z0, 0.5f, t0, reach0, edgeThick, z0 - 0.04f, 1f, t0, reach1, edgeThick, z1 - 0.04f, 1f, t1, 0.02f, spineThick, z1, 0.5f, t1, 0f, 1f, 0f)
                acc.quad(reach0, -edgeThick, z0 - 0.04f, 1f, t0, 0.02f, -spineThick, z0, 0.5f, t0, 0.02f, -spineThick, z1, 0.5f, t1, reach1, -edgeThick, z1 - 0.04f, 1f, t1, 0f, -1f, 0f)
                acc.quad(reach0, edgeThick, z0 - 0.04f, 0.9f, t0, reach0, -edgeThick, z0 - 0.04f, 1f, t0, reach1, -edgeThick, z1 - 0.04f, 1f, t1, reach1, edgeThick, z1 - 0.04f, 0.9f, t1, 1f, 0f, 0f)
            }
            return GlMesh(acc.toArray())
        }

        /** True 6-flanged fluted gothic mace head oriented along Y (rotated to Z in renderer). */
        private fun buildMaceHead(): GlMesh = buildLoft(
            rawRings = listOf(
                Ring(-0.15f, rx = 0.068f, rzFront = 0.068f),
                Ring(-0.08f, rx = 0.118f, rzFront = 0.118f, flangeCount = 6, flangeDepth = 0.42f),
                Ring(0.02f, rx = 0.132f, rzFront = 0.132f, flangeCount = 6, flangeDepth = 0.48f),
                Ring(0.11f, rx = 0.106f, rzFront = 0.106f, flangeCount = 6, flangeDepth = 0.36f),
                Ring(0.18f, rx = 0.048f, rzFront = 0.048f)
            ),
            segments = 30
        )

        private fun buildSaberBlade(): GlMesh {
            val segs = 12
            val len = 0.89f
            val acc = VertexAcc(segs * 18 * 8)
            for (i in 0 until segs) {
                val t0 = i.toFloat() / segs; val t1 = (i + 1).toFloat() / segs
                val z0 = t0 * len; val z1 = t1 * len
                val c0 = t0 * t0 * 0.135f; val c1 = t1 * t1 * 0.135f
                val w0 = 0.044f + sin(t0 * PI.toFloat() * 0.85f) * 0.032f
                val w1 = (0.044f + sin(t1 * PI.toFloat() * 0.85f) * 0.032f) * (if (i == segs - 1) 0.14f else 1f)
                val sp = 0.022f
                acc.quad(c0, sp, z0, 0.5f, t0, c0 + w0, 0.005f, z0, 1f, t0, c1 + w1, 0.005f, z1, 1f, t1, c1, sp, z1, 0.5f, t1, 0f, 1f, 0f)
                acc.quad(c0 + w0, -0.005f, z0, 1f, t0, c0, -sp, z0, 0.5f, t0, c1, -sp, z1, 0.5f, t1, c1 + w1, -0.005f, z1, 1f, t1, 0f, -1f, 0f)
                acc.quad(c0, -sp, z0, 0.3f, t0, c0, sp, z0, 0.7f, t0, c1, sp, z1, 0.7f, t1, c1, -sp, z1, 0.3f, t1, -1f, 0f, 0f)
            }
            return GlMesh(acc.toArray())
        }

        private fun buildHalberdHead(): GlMesh {
            val cols = 6
            val acc = VertexAcc((cols * 18 + 24) * 8)
            // Spear spike along +Z (0..0.58)
            fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, nx: Float, ny: Float, nz: Float) {
                acc.vert(ax, ay, az, nx, ny, nz, 0.4f, 0f)
                acc.vert(bx, by, bz, nx, ny, nz, 0.9f, 0f)
                acc.vert(cx, cy, cz, nx, ny, nz, 0.5f, 1f)
            }
            tri(0f, 0.026f, 0f, 0.056f, 0f, 0f, 0f, 0f, 0.58f, 0.5f, 0.8f, 0.4f)
            tri(0.056f, 0f, 0f, 0f, -0.026f, 0f, 0f, 0f, 0.58f, 0.5f, -0.8f, 0.4f)
            tri(0f, -0.026f, 0f, -0.056f, 0f, 0f, 0f, 0f, 0.58f, -0.5f, -0.8f, 0.4f)
            tri(-0.056f, 0f, 0f, 0f, 0.026f, 0f, 0f, 0f, 0.58f, -0.5f, 0.8f, 0.4f)
            // Curved crescent axe wing (+X)
            for (i in 0 until cols) {
                val t0 = i.toFloat() / cols; val t1 = (i + 1).toFloat() / cols
                val z0 = -0.22f + t0 * 0.38f; val z1 = -0.22f + t1 * 0.38f
                val r0 = 0.28f + sin(t0 * PI.toFloat()) * 0.14f
                val r1 = 0.28f + sin(t1 * PI.toFloat()) * 0.14f
                acc.quad(0.02f, 0.032f, z0, 0.5f, t0, r0, 0.008f, z0, 1f, t0, r1, 0.008f, z1, 1f, t1, 0.02f, 0.032f, z1, 0.5f, t1, 0f, 1f, 0f)
                acc.quad(r0, -0.008f, z0, 1f, t0, 0.02f, -0.032f, z0, 0.5f, t0, 0.02f, -0.032f, z1, 0.5f, t1, r1, -0.008f, z1, 1f, t1, 0f, -1f, 0f)
                acc.quad(r0, 0.008f, z0, 0.9f, t0, r0, -0.008f, z0, 1f, t0, r1, -0.008f, z1, 1f, t1, r1, 0.008f, z1, 0.9f, t1, 1f, 0f, 0f)
            }
            // Rear armor-piercing fluke (-X)
            tri(-0.02f, 0.025f, -0.08f, -0.02f, 0.025f, 0.08f, -0.30f, 0f, -0.02f, -0.4f, 0.9f, 0f)
            tri(-0.02f, -0.025f, 0.08f, -0.02f, -0.025f, -0.08f, -0.30f, 0f, -0.02f, -0.4f, -0.9f, 0f)
            return GlMesh(acc.toArray())
        }
    }
}

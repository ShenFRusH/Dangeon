package com.example.gl

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural smooth-shaded anatomical low-poly meshes for the hero warrior.
 * Proportions follow a tall, heavy, broad-shouldered strongman build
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
        pauldron.dispose(); capeTop.dispose(); capeLower.dispose()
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
        val backSplit: Float = 0f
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
                capeTop = buildCapeSegment(topW = 0.44f, botW = 0.56f, length = 0.44f, curveBack = 0.06f),
                capeLower = buildCapeSegment(topW = 0.56f, botW = 0.68f, length = 0.46f, curveBack = 0.05f),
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
                cylinder = MeshBuilder.buildCylinder(10),
                cube = MeshBuilder.buildUnitCube()
            )
        }

        /**
         * Generic smooth-shaded loft generator along Y.
         * Local coordinates: +Z forward, +Y up, +X weapon side, -X shield side.
         */
        private fun buildLoft(
            rings: List<Ring>,
            segments: Int = 12,
            capBottom: Boolean = true,
            capTop: Boolean = true
        ): GlMesh {
            val acc = VertexAcc(rings.size * segments * 6 * 8)
            val cols = segments
            val rows = rings.size

            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }

            for (r in 0 until rows) {
                val ring = rings[r]
                for (c in 0 until cols) {
                    val a = (c.toFloat() / cols) * (2f * PI.toFloat())
                    val ca = cos(a)
                    val sa = sin(a)
                    // Optional rounded-box squaring for chest/jaw/boots
                    val sq = ring.squareness
                    val sx = if (sq > 0f) shapePow(ca, 1f - sq * 0.45f) else ca
                    val sz = if (sq > 0f) shapePow(sa, 1f - sq * 0.45f) else sa
                    val rz = if (sa >= 0f) ring.rzFront else ring.rzBack

                    var x = ring.offsetX + sx * ring.rx
                    var z = ring.offsetZ + sz * rz

                    // Sculpted pectoral separation & rounded chest mass
                    if (ring.pecBulge > 0f && sa > 0.15f) {
                        val lobe = sin((abs(ca) * 0.85f).coerceIn(0f, 1f) * PI.toFloat())
                        val centerCrease = abs(ca).coerceIn(0f, 0.35f) / 0.35f
                        z += ring.pecBulge * sa * (0.35f + 0.65f * lobe) * (0.72f + 0.28f * centerCrease)
                    }
                    // Subtle spine / glute furrow on back
                    if (ring.backSplit > 0f && sa < -0.2f) {
                        val furrow = 1f - abs(ca).coerceIn(0f, 0.38f) / 0.38f
                        z += ring.backSplit * (-sa) * furrow * 0.65f
                    }
                    px[r][c] = x
                    py[r][c] = ring.y
                    pz[r][c] = z
                }
            }

            // Compute smooth outward normals via central differences on (row, col)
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

                    // Outward normal = T_y x T_a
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

        /**
         * Solid athletic hips / pelvis (matching reference rear/side glute fullness).
         * Local y = 0 at hip joint center.
         */
        private fun buildPelvis(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.11f, rx = 0.16f, rzFront = 0.12f, rzBack = 0.16f, squareness = 0.25f, backSplit = 0.03f),
                Ring(-0.02f, rx = 0.225f, rzFront = 0.155f, rzBack = 0.205f, squareness = 0.30f, backSplit = 0.035f),
                Ring(0.08f, rx = 0.22f, rzFront = 0.165f, rzBack = 0.17f, squareness = 0.30f, backSplit = 0.02f),
                Ring(0.15f, rx = 0.21f, rzFront = 0.165f, rzBack = 0.155f, squareness = 0.35f)
            ),
            segments = 14
        )

        /**
         * Thick, barrel-chested strongman torso: wide waist -> broad lats -> deep pectorals -> trapezius.
         * Local y = 0 at waist hinge.
         */
        private fun buildTorso(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.02f, rx = 0.215f, rzFront = 0.165f, rzBack = 0.155f, squareness = 0.35f),
                Ring(0.12f, rx = 0.228f, rzFront = 0.180f, rzBack = 0.165f, offsetZ = 0.01f, squareness = 0.35f, backSplit = 0.02f),
                Ring(0.27f, rx = 0.268f, rzFront = 0.195f, rzBack = 0.188f, offsetZ = 0.015f, squareness = 0.38f, pecBulge = 0.02f, backSplit = 0.03f),
                Ring(0.41f, rx = 0.305f, rzFront = 0.210f, rzBack = 0.202f, offsetZ = 0.022f, squareness = 0.42f, pecBulge = 0.045f, backSplit = 0.035f),
                Ring(0.50f, rx = 0.275f, rzFront = 0.170f, rzBack = 0.178f, offsetZ = 0.008f, squareness = 0.32f),
                Ring(0.56f, rx = 0.145f, rzFront = 0.122f, rzBack = 0.128f, offsetZ = 0.0f)
            ),
            segments = 16
        )

        /**
         * Fitted steel breastplate shell over the upper torso when armor is equipped.
         */
        private fun buildCuirassPlate(): GlMesh = buildLoft(
            rings = listOf(
                Ring(0.14f, rx = 0.242f, rzFront = 0.198f, rzBack = 0.180f, offsetZ = 0.012f, squareness = 0.40f),
                Ring(0.29f, rx = 0.285f, rzFront = 0.222f, rzBack = 0.206f, offsetZ = 0.018f, squareness = 0.46f, pecBulge = 0.040f),
                Ring(0.42f, rx = 0.318f, rzFront = 0.228f, rzBack = 0.214f, offsetZ = 0.024f, squareness = 0.48f, pecBulge = 0.048f),
                Ring(0.50f, rx = 0.280f, rzFront = 0.182f, rzBack = 0.188f, offsetZ = 0.010f, squareness = 0.35f)
            ),
            segments = 14
        )

        /**
         * Armored medieval fauld / gambeson skirt covering the waist & upper thighs cleanly.
         */
        private fun buildSkirt(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.24f, rx = 0.275f, rzFront = 0.205f, rzBack = 0.230f, squareness = 0.38f),
                Ring(-0.08f, rx = 0.245f, rzFront = 0.185f, rzBack = 0.212f, squareness = 0.38f),
                Ring(0.06f, rx = 0.228f, rzFront = 0.175f, rzBack = 0.175f, squareness = 0.35f)
            ),
            segments = 14,
            capBottom = false
        )

        private fun buildBelt(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.045f, rx = 0.232f, rzFront = 0.182f, rzBack = 0.182f, squareness = 0.38f),
                Ring(0.045f, rx = 0.232f, rzFront = 0.184f, rzBack = 0.176f, squareness = 0.38f)
            ),
            segments = 14
        )

        private fun buildNeck(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.02f, rx = 0.102f, rzFront = 0.095f, rzBack = 0.102f),
                Ring(0.06f, rx = 0.088f, rzFront = 0.086f, rzBack = 0.090f),
                Ring(0.13f, rx = 0.084f, rzFront = 0.084f, rzBack = 0.086f)
            ),
            segments = 10
        )

        /**
         * Strong square-jawed adult male head matching the reference lineup.
         * Local y = 0 at neck/skull base, crown at y ≈ 0.28.
         */
        private fun buildHead(): GlMesh = buildLoft(
            rings = listOf(
                Ring(0.00f, rx = 0.072f, rzFront = 0.108f, rzBack = 0.060f, offsetZ = 0.024f, squareness = 0.55f), // chin
                Ring(0.06f, rx = 0.102f, rzFront = 0.118f, rzBack = 0.088f, offsetZ = 0.012f, squareness = 0.52f), // jaw
                Ring(0.13f, rx = 0.108f, rzFront = 0.120f, rzBack = 0.112f, offsetZ = 0.004f, squareness = 0.35f), // cheeks
                Ring(0.20f, rx = 0.112f, rzFront = 0.122f, rzBack = 0.122f, offsetZ = 0.000f, squareness = 0.30f), // brow
                Ring(0.26f, rx = 0.100f, rzFront = 0.108f, rzBack = 0.114f, offsetZ = -0.004f, squareness = 0.20f),
                Ring(0.295f, rx = 0.056f, rzFront = 0.060f, rzBack = 0.066f, offsetZ = -0.006f)
            ),
            segments = 14
        )

        /**
         * Short close-cropped dark brown hair matching the reference photo.
         */
        private fun buildHairCap(): GlMesh = buildLoft(
            rings = listOf(
                Ring(0.085f, rx = 0.112f, rzFront = 0.018f, rzBack = 0.122f, offsetZ = -0.020f),
                Ring(0.175f, rx = 0.118f, rzFront = 0.078f, rzBack = 0.130f, offsetZ = -0.014f, squareness = 0.25f),
                Ring(0.245f, rx = 0.115f, rzFront = 0.120f, rzBack = 0.126f, offsetZ = -0.004f, squareness = 0.28f),
                Ring(0.298f, rx = 0.088f, rzFront = 0.095f, rzBack = 0.098f, offsetZ = -0.004f, squareness = 0.22f),
                Ring(0.312f, rx = 0.036f, rzFront = 0.040f, rzBack = 0.042f, offsetZ = -0.004f)
            ),
            segments = 14
        )

        private fun buildBrowRidge(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.016f, rx = 0.088f, rzFront = 0.026f, rzBack = 0.014f, squareness = 0.5f),
                Ring(0.016f, rx = 0.092f, rzFront = 0.030f, rzBack = 0.016f, squareness = 0.5f)
            ),
            segments = 10
        )

        private fun buildNose(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.032f, rx = 0.022f, rzFront = 0.034f, rzBack = 0.012f, offsetZ = 0.008f),
                Ring(0.000f, rx = 0.020f, rzFront = 0.028f, rzBack = 0.012f, offsetZ = 0.006f),
                Ring(0.036f, rx = 0.014f, rzFront = 0.018f, rzBack = 0.010f)
            ),
            segments = 8
        )

        /**
         * Heavy muscular upper arm (deltoid + bicep bulge), extending downward from y = 0 to y = -0.34.
         */
        private fun buildUpperArm(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.34f, rx = 0.072f, rzFront = 0.076f, rzBack = 0.076f), // elbow
                Ring(-0.22f, rx = 0.094f, rzFront = 0.106f, rzBack = 0.100f), // bicep/tricep
                Ring(-0.10f, rx = 0.112f, rzFront = 0.118f, rzBack = 0.116f), // deltoid
                Ring(0.02f, rx = 0.100f, rzFront = 0.104f, rzBack = 0.104f)
            ),
            segments = 12
        )

        /**
         * Powerful tapered forearm, extending downward from y = 0 to y = -0.32.
         */
        private fun buildForearm(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.32f, rx = 0.056f, rzFront = 0.060f, rzBack = 0.060f), // wrist
                Ring(-0.20f, rx = 0.074f, rzFront = 0.078f, rzBack = 0.078f),
                Ring(-0.08f, rx = 0.090f, rzFront = 0.094f, rzBack = 0.090f), // heavy upper forearm
                Ring(0.01f, rx = 0.074f, rzFront = 0.078f, rzBack = 0.078f)
            ),
            segments = 10
        )

        private fun buildGauntlet(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.10f, rx = 0.054f, rzFront = 0.062f, rzBack = 0.058f, squareness = 0.45f),
                Ring(-0.04f, rx = 0.068f, rzFront = 0.078f, rzBack = 0.068f, squareness = 0.45f),
                Ring(0.02f, rx = 0.064f, rzFront = 0.066f, rzBack = 0.066f, squareness = 0.35f)
            ),
            segments = 10
        )

        /**
         * Thick muscular thigh (matching reference quads/hamstrings), y = 0 (hip) down to y = -0.44 (knee).
         */
        private fun buildThigh(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.44f, rx = 0.092f, rzFront = 0.098f, rzBack = 0.094f), // knee
                Ring(-0.30f, rx = 0.118f, rzFront = 0.132f, rzBack = 0.122f, offsetZ = 0.008f),
                Ring(-0.14f, rx = 0.140f, rzFront = 0.152f, rzBack = 0.146f, offsetZ = 0.005f),
                Ring(0.03f, rx = 0.136f, rzFront = 0.144f, rzBack = 0.150f)
            ),
            segments = 12
        )

        /**
         * Strong sculpted calf muscle (rear bulge high on shin), y = 0 (knee) down to y = -0.42 (ankle).
         */
        private fun buildCalf(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.42f, rx = 0.068f, rzFront = 0.074f, rzBack = 0.078f), // ankle
                Ring(-0.27f, rx = 0.088f, rzFront = 0.086f, rzBack = 0.110f, offsetZ = -0.010f),
                Ring(-0.14f, rx = 0.106f, rzFront = 0.098f, rzBack = 0.126f, offsetZ = -0.014f), // calf bulge
                Ring(0.01f, rx = 0.092f, rzFront = 0.098f, rzBack = 0.094f)
            ),
            segments = 12
        )

        /**
         * Grounded armored medieval boot with flat sole at y = -0.08 relative to ankle.
         */
        private fun buildBoot(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.085f, rx = 0.088f, rzFront = 0.215f, rzBack = 0.095f, offsetZ = 0.068f, squareness = 0.55f),
                Ring(-0.025f, rx = 0.084f, rzFront = 0.190f, rzBack = 0.092f, offsetZ = 0.056f, squareness = 0.48f),
                Ring(0.035f, rx = 0.078f, rzFront = 0.098f, rzBack = 0.092f, offsetZ = 0.008f, squareness = 0.30f),
                Ring(0.110f, rx = 0.082f, rzFront = 0.088f, rzBack = 0.090f, offsetZ = 0.0f)
            ),
            segments = 12
        )

        /**
         * Curved armored shoulder pauldron hugging the deltoid.
         */
        private fun buildPauldron(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.12f, rx = 0.148f, rzFront = 0.160f, rzBack = 0.160f, squareness = 0.22f),
                Ring(-0.02f, rx = 0.162f, rzFront = 0.168f, rzBack = 0.168f, squareness = 0.20f),
                Ring(0.08f, rx = 0.128f, rzFront = 0.132f, rzBack = 0.132f),
                Ring(0.14f, rx = 0.055f, rzFront = 0.058f, rzBack = 0.058f)
            ),
            segments = 12
        )

        /**
         * Slightly curved tapered cloak/cape segment hanging from y = 0 down to y = -length.
         */
        private fun buildCapeSegment(topW: Float, botW: Float, length: Float, curveBack: Float): GlMesh {
            val acc = VertexAcc(8 * 6 * 8)
            val cols = 5
            val t = 0.038f
            for (c in 0 until cols) {
                val f0 = c.toFloat() / cols
                val f1 = (c + 1).toFloat() / cols
                val x0t = (f0 - 0.5f) * topW
                val x1t = (f1 - 0.5f) * topW
                val x0b = (f0 - 0.5f) * botW
                val x1b = (f1 - 0.5f) * botW
                val z0 = -sin(f0 * PI.toFloat()) * 0.04f
                val z1 = -sin(f1 * PI.toFloat()) * 0.04f
                val z0b = z0 - curveBack
                val z1b = z1 - curveBack

                // Outer back face (-Z)
                acc.quad(
                    x1t, 0f, z1 - t * 0.5f, f1, 0f,
                    x0t, 0f, z0 - t * 0.5f, f0, 0f,
                    x0b, -length, z0b - t * 0.5f, f0, 1f,
                    x1b, -length, z1b - t * 0.5f, f1, 1f,
                    0f, 0.1f, -1f
                )
                // Inner front face (+Z)
                acc.quad(
                    x0t, 0f, z0 + t * 0.5f, f0, 0f,
                    x1t, 0f, z1 + t * 0.5f, f1, 0f,
                    x1b, -length, z1b + t * 0.5f, f1, 1f,
                    x0b, -length, z0b + t * 0.5f, f0, 1f,
                    0f, -0.1f, 1f
                )
            }
            // Side hems
            acc.quad(
                -topW * 0.5f, 0f, t * 0.5f, 0f, 0f,
                -topW * 0.5f, 0f, -t * 0.5f, 1f, 0f,
                -botW * 0.5f, -length, -curveBack - t * 0.5f, 1f, 1f,
                -botW * 0.5f, -length, -curveBack + t * 0.5f, 0f, 1f,
                -1f, 0f, 0f
            )
            acc.quad(
                topW * 0.5f, 0f, -t * 0.5f, 0f, 0f,
                topW * 0.5f, 0f, t * 0.5f, 1f, 0f,
                botW * 0.5f, -length, -curveBack + t * 0.5f, 1f, 1f,
                botW * 0.5f, -length, -curveBack - t * 0.5f, 0f, 1f,
                1f, 0f, 0f
            )
            return GlMesh(acc.toArray())
        }

        private fun buildHelmBarbute(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.02f, rx = 0.132f, rzFront = 0.148f, rzBack = 0.144f, squareness = 0.42f),
                Ring(0.08f, rx = 0.138f, rzFront = 0.156f, rzBack = 0.150f, squareness = 0.45f),
                Ring(0.18f, rx = 0.142f, rzFront = 0.160f, rzBack = 0.156f, squareness = 0.35f),
                Ring(0.27f, rx = 0.128f, rzFront = 0.140f, rzBack = 0.146f, squareness = 0.25f),
                Ring(0.33f, rx = 0.068f, rzFront = 0.075f, rzBack = 0.084f)
            ),
            segments = 14
        )

        private fun buildHelmExecutioner(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.03f, rx = 0.150f, rzFront = 0.162f, rzBack = 0.162f, squareness = 0.48f),
                Ring(0.12f, rx = 0.144f, rzFront = 0.156f, rzBack = 0.156f, squareness = 0.50f),
                Ring(0.28f, rx = 0.138f, rzFront = 0.148f, rzBack = 0.148f, squareness = 0.48f),
                Ring(0.33f, rx = 0.118f, rzFront = 0.126f, rzBack = 0.126f, squareness = 0.45f)
            ),
            segments = 12
        )

        private fun buildHelmKettle(): GlMesh = buildLoft(
            rings = listOf(
                Ring(0.14f, rx = 0.228f, rzFront = 0.242f, rzBack = 0.242f), // wide iron brim
                Ring(0.17f, rx = 0.212f, rzFront = 0.225f, rzBack = 0.225f),
                Ring(0.20f, rx = 0.142f, rzFront = 0.152f, rzBack = 0.152f),
                Ring(0.28f, rx = 0.122f, rzFront = 0.132f, rzBack = 0.132f),
                Ring(0.33f, rx = 0.056f, rzFront = 0.060f, rzBack = 0.060f)
            ),
            segments = 16
        )

        /**
         * Curved pointed medieval heater shield facing local -X (left arm side) outward,
         * or rotated cleanly by renderer. Built flat in YZ plane, normal along -X.
         */
        private fun buildShieldHeater(): GlMesh {
            val acc = VertexAcc(12 * 6 * 8)
            val rows = listOf(
                Triple(0.30f, 0.23f, 0.00f),
                Triple(0.14f, 0.235f, 0.025f),
                Triple(-0.04f, 0.21f, 0.03f),
                Triple(-0.20f, 0.14f, 0.02f),
                Triple(-0.34f, 0.02f, 0.0f)
            )
            val th = 0.05f
            for (i in 0 until rows.size - 1) {
                val (y0, w0, curve0) = rows[i]
                val (y1, w1, curve1) = rows[i + 1]
                // Outer face (-X)
                acc.quad(
                    -th - curve0, y0, w0, 1f, 0f,
                    -th - curve0, y0, -w0, 0f, 0f,
                    -th - curve1, y1, -w1, 0f, 1f,
                    -th - curve1, y1, w1, 1f, 1f,
                    -1f, 0f, 0f
                )
                // Inner face (+X)
                acc.quad(
                    th - curve0, y0, -w0, 0f, 0f,
                    th - curve0, y0, w0, 1f, 0f,
                    th - curve1, y1, w1, 1f, 1f,
                    th - curve1, y1, -w1, 0f, 1f,
                    1f, 0f, 0f
                )
                // Front & back thickness edges
                acc.quad(
                    th - curve0, y0, w0, 0f, 0f,
                    -th - curve0, y0, w0, 1f, 0f,
                    -th - curve1, y1, w1, 1f, 1f,
                    th - curve1, y1, w1, 0f, 1f,
                    0f, 0f, 1f
                )
                acc.quad(
                    -th - curve0, y0, -w0, 0f, 0f,
                    th - curve0, y0, -w0, 1f, 0f,
                    th - curve1, y1, -w1, 1f, 1f,
                    -th - curve1, y1, -w1, 0f, 1f,
                    0f, 0f, -1f
                )
            }
            // Top rim
            val (yt, wt, ct) = rows.first()
            acc.quad(
                th - ct, yt, -wt, 0f, 0f,
                -th - ct, yt, -wt, 1f, 0f,
                -th - ct, yt, wt, 1f, 1f,
                th - ct, yt, wt, 0f, 1f,
                0f, 1f, 0f
            )
            return GlMesh(acc.toArray())
        }

        private fun buildShieldBuckler(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.025f, rx = 0.21f, rzFront = 0.21f, rzBack = 0.21f),
                Ring(0.015f, rx = 0.21f, rzFront = 0.21f, rzBack = 0.21f),
                Ring(0.055f, rx = 0.08f, rzFront = 0.08f, rzBack = 0.08f)
            ),
            segments = 14
        )

        /**
         * Tapered double-edged diamond-section sword blade extending along +Z (0 .. 0.96).
         */
        private fun buildSwordBlade(): GlMesh {
            val acc = VertexAcc(16 * 3 * 8)
            val hw0 = 0.052f
            val ht0 = 0.022f
            val hw1 = 0.036f
            val ht1 = 0.016f
            val z0 = 0.0f
            val z1 = 0.72f
            val zTip = 0.98f

            // Diamond body (4 bevel faces)
            fun face(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, nx: Float, ny: Float, nz: Float) {
                acc.vert(ax, ay, az, nx, ny, nz, 0f, 0f)
                acc.vert(bx, by, bz, nx, ny, nz, 1f, 0f)
                acc.vert(cx, cy, cz, nx, ny, nz, 0.5f, 1f)
            }
            // Right-upper & lower, left-upper & lower
            fun quadFace(
                x0a: Float, y0a: Float, x0b: Float, y0b: Float,
                x1a: Float, y1a: Float, x1b: Float, y1b: Float,
                nx: Float, ny: Float
            ) {
                acc.vert(x0a, y0a, z0, nx, ny, 0.05f, 0f, 0f)
                acc.vert(x0b, y0b, z0, nx, ny, 0.05f, 1f, 0f)
                acc.vert(x1b, y1b, z1, nx, ny, 0.05f, 1f, 1f)
                acc.vert(x0a, y0a, z0, nx, ny, 0.05f, 0f, 0f)
                acc.vert(x1b, y1b, z1, nx, ny, 0.05f, 1f, 1f)
                acc.vert(x1a, y1a, z1, nx, ny, 0.05f, 0f, 1f)
            }
            quadFace(0f, ht0, hw0, 0f, 0f, ht1, hw1, 0f, 0.55f, 0.83f)
            quadFace(hw0, 0f, 0f, -ht0, hw1, 0f, 0f, -ht1, 0.55f, -0.83f)
            quadFace(0f, -ht0, -hw0, 0f, 0f, -ht1, -hw1, 0f, -0.55f, -0.83f)
            quadFace(-hw0, 0f, 0f, ht0, -hw1, 0f, 0f, ht1, -0.55f, 0.83f)

            // Tapered point
            face(0f, ht1, z1, hw1, 0f, z1, 0f, 0f, zTip, 0.45f, 0.72f, 0.52f)
            face(hw1, 0f, z1, 0f, -ht1, z1, 0f, 0f, zTip, 0.45f, -0.72f, 0.52f)
            face(0f, -ht1, z1, -hw1, 0f, z1, 0f, 0f, zTip, -0.45f, -0.72f, 0.52f)
            face(-hw1, 0f, z1, 0f, ht1, z1, 0f, 0f, zTip, -0.45f, 0.72f, 0.52f)
            return GlMesh(acc.toArray())
        }

        /**
         * Curved bearded medieval axe blade centered near z = 0, extending along +X/-Y edge.
         */
        private fun buildAxeBlade(): GlMesh {
            val acc = VertexAcc(18 * 6 * 8)
            val cols = 5
            for (i in 0 until cols) {
                val t0 = i.toFloat() / cols
                val t1 = (i + 1).toFloat() / cols
                val z0 = -0.14f + t0 * 0.44f
                val z1 = -0.14f + t1 * 0.44f
                val reach0 = 0.24f + sin(t0 * PI.toFloat()) * 0.20f
                val reach1 = 0.24f + sin(t1 * PI.toFloat()) * 0.20f
                val spineThick = 0.045f
                val edgeThick = 0.008f
                // Upper face
                acc.quad(
                    0.02f, spineThick, z0, t0, 0f,
                    reach0, edgeThick, z0 - 0.04f, t0, 1f,
                    reach1, edgeThick, z1 - 0.04f, t1, 1f,
                    0.02f, spineThick, z1, t1, 0f,
                    0f, 1f, 0f
                )
                // Lower face
                acc.quad(
                    reach0, -edgeThick, z0 - 0.04f, t0, 1f,
                    0.02f, -spineThick, z0, t0, 0f,
                    0.02f, -spineThick, z1, t1, 0f,
                    reach1, -edgeThick, z1 - 0.04f, t1, 1f,
                    0f, -1f, 0f
                )
                // Cutting edge bevel
                acc.quad(
                    reach0, edgeThick, z0 - 0.04f, t0, 0f,
                    reach0, -edgeThick, z0 - 0.04f, t0, 1f,
                    reach1, -edgeThick, z1 - 0.04f, t1, 1f,
                    reach1, edgeThick, z1 - 0.04f, t1, 0f,
                    1f, 0f, 0f
                )
            }
            return GlMesh(acc.toArray())
        }

        /**
         * Six-flanged heavy gothic mace head oriented along Z.
         */
        private fun buildMaceHead(): GlMesh = buildLoft(
            rings = listOf(
                Ring(-0.14f, rx = 0.068f, rzFront = 0.068f, rzBack = 0.068f),
                Ring(-0.07f, rx = 0.145f, rzFront = 0.145f, rzBack = 0.145f, squareness = 0.65f),
                Ring(0.02f, rx = 0.165f, rzFront = 0.165f, rzBack = 0.165f, squareness = 0.65f),
                Ring(0.11f, rx = 0.130f, rzFront = 0.130f, rzBack = 0.130f, squareness = 0.55f),
                Ring(0.17f, rx = 0.048f, rzFront = 0.048f, rzBack = 0.048f)
            ),
            segments = 12
        )

        /**
         * Gently curved single-edged falchion / saber blade along +Z.
         */
        private fun buildSaberBlade(): GlMesh {
            val acc = VertexAcc(12 * 6 * 8)
            val segs = 6
            val len = 0.88f
            for (i in 0 until segs) {
                val t0 = i.toFloat() / segs
                val t1 = (i + 1).toFloat() / segs
                val z0 = t0 * len
                val z1 = t1 * len
                val curve0 = t0 * t0 * 0.13f
                val curve1 = t1 * t1 * 0.13f
                val w0 = 0.044f + sin(t0 * PI.toFloat() * 0.85f) * 0.032f
                val w1 = (0.044f + sin(t1 * PI.toFloat() * 0.85f) * 0.032f) * (if (i == segs - 1) 0.18f else 1f)
                val spine = 0.022f
                // Top & bottom
                acc.quad(
                    curve0, spine, z0, t0, 0f,
                    curve0 + w0, 0.005f, z0, t0, 1f,
                    curve1 + w1, 0.005f, z1, t1, 1f,
                    curve1, spine, z1, t1, 0f,
                    0f, 1f, 0f
                )
                acc.quad(
                    curve0 + w0, -0.005f, z0, t0, 1f,
                    curve0, -spine, z0, t0, 0f,
                    curve1, -spine, z1, t1, 0f,
                    curve1 + w1, -0.005f, z1, t1, 1f,
                    0f, -1f, 0f
                )
            }
            return GlMesh(acc.toArray())
        }

        /**
         * Halberd head: spear tip + crescent axe face + rear armor-piercing fluke.
         */
        private fun buildHalberdHead(): GlMesh {
            val acc = VertexAcc(16 * 6 * 8)
            // Central spear spike along +Z (0 .. 0.56)
            acc.vert(0f, 0.025f, 0f, 0.5f, 0.8f, 0.2f, 0f, 0f)
            acc.vert(0.055f, 0f, 0f, 0.5f, 0.8f, 0.2f, 1f, 0f)
            acc.vert(0f, 0f, 0.56f, 0.3f, 0.8f, 0.5f, 0.5f, 1f)

            acc.vert(0.055f, 0f, 0f, 0.5f, -0.8f, 0.2f, 0f, 0f)
            acc.vert(0f, -0.025f, 0f, 0.5f, -0.8f, 0.2f, 1f, 0f)
            acc.vert(0f, 0f, 0.56f, 0.3f, -0.8f, 0.5f, 0.5f, 1f)

            acc.vert(0f, -0.025f, 0f, -0.5f, -0.8f, 0.2f, 0f, 0f)
            acc.vert(-0.055f, 0f, 0f, -0.5f, -0.8f, 0.2f, 1f, 0f)
            acc.vert(0f, 0f, 0.56f, -0.3f, -0.8f, 0.5f, 0.5f, 1f)

            acc.vert(-0.055f, 0f, 0f, -0.5f, 0.8f, 0.2f, 0f, 0f)
            acc.vert(0f, 0.025f, 0f, -0.5f, 0.8f, 0.2f, 1f, 0f)
            acc.vert(0f, 0f, 0.56f, -0.3f, 0.8f, 0.5f, 0.5f, 1f)

            // Axe wing (+X)
            acc.quad(
                0.02f, 0.032f, -0.22f, 0f, 0f,
                0.36f, 0.008f, -0.18f, 1f, 0f,
                0.38f, 0.008f, 0.14f, 1f, 1f,
                0.02f, 0.032f, 0.16f, 0f, 1f,
                0f, 1f, 0f
            )
            acc.quad(
                0.36f, -0.008f, -0.18f, 1f, 0f,
                0.02f, -0.032f, -0.22f, 0f, 0f,
                0.02f, -0.032f, 0.16f, 0f, 1f,
                0.38f, -0.008f, 0.14f, 1f, 1f,
                0f, -1f, 0f
            )
            // Rear fluke spike (-X)
            acc.vert(-0.02f, 0.025f, -0.08f, -0.4f, 0.9f, 0f, 0f, 0f)
            acc.vert(-0.02f, 0.025f, 0.08f, -0.4f, 0.9f, 0f, 1f, 0f)
            acc.vert(-0.28f, 0f, -0.02f, -0.6f, 0.8f, 0f, 0.5f, 1f)

            acc.vert(-0.02f, -0.025f, 0.08f, -0.4f, -0.9f, 0f, 0f, 0f)
            acc.vert(-0.02f, -0.025f, -0.08f, -0.4f, -0.9f, 0f, 1f, 0f)
            acc.vert(-0.28f, 0f, -0.02f, -0.6f, -0.8f, 0f, 0.5f, 1f)

            return GlMesh(acc.toArray())
        }
    }
}

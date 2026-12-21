package com.example.gl

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dedicated smooth-shaded procedural meshes for dungeon NPCs, hounds, weapons, and armor pieces.
 * Paired with `HeroMeshSet` anatomical limbs so every mob reads as a grounded dark-medieval fighter.
 */
class EnemyMeshSet(
    val houndBody: GlMesh,
    val houndHead: GlMesh,
    val houndSnout: GlMesh,
    val houndEar: GlMesh,
    val houndLeg: GlMesh,
    val houndTail: GlMesh,
    val houndCollar: GlMesh,
    val hoodPointed: GlMesh,
    val robeSkirt: GlMesh,
    val apron: GlMesh,
    val crownGreathelm: GlMesh,
    val helmCrest: GlMesh,
    val clubHead: GlMesh,
    val morningstar: GlMesh,
    val spearHead: GlMesh,
    val executionerAxe: GlMesh,
    val warhammerHead: GlMesh,
    val crossbowProd: GlMesh
) {
    fun dispose() {
        houndBody.dispose(); houndHead.dispose(); houndSnout.dispose(); houndEar.dispose()
        houndLeg.dispose(); houndTail.dispose(); houndCollar.dispose()
        hoodPointed.dispose(); robeSkirt.dispose(); apron.dispose()
        crownGreathelm.dispose(); helmCrest.dispose()
        clubHead.dispose(); morningstar.dispose(); spearHead.dispose()
        executionerAxe.dispose(); warhammerHead.dispose(); crossbowProd.dispose()
    }

    private class Ring(
        val y: Float,
        val rx: Float,
        val rz: Float,
        val ox: Float = 0f,
        val oz: Float = 0f
    )

    companion object {
        fun build(): EnemyMeshSet = EnemyMeshSet(
            houndBody = buildHoundBody(),
            houndHead = buildLoft(
                listOf(
                    Ring(-0.085f, 0.082f, 0.095f),
                    Ring(0.00f, 0.104f, 0.118f),
                    Ring(0.082f, 0.092f, 0.098f),
                    Ring(0.118f, 0.048f, 0.056f)
                ),
                segs = 18
            ),
            houndSnout = buildLoft(
                listOf(
                    Ring(0.00f, 0.068f, 0.066f),
                    Ring(0.085f, 0.054f, 0.050f),
                    Ring(0.165f, 0.036f, 0.032f),
                    Ring(0.190f, 0.018f, 0.018f)
                ),
                segs = 14
            ),
            houndEar = buildLoft(
                listOf(
                    Ring(0.00f, 0.028f, 0.016f),
                    Ring(0.065f, 0.018f, 0.012f),
                    Ring(0.125f, 0.004f, 0.004f)
                ),
                segs = 10
            ),
            houndLeg = buildLoft(
                listOf(
                    Ring(-0.32f, 0.034f, 0.042f, oz = 0.015f),
                    Ring(-0.22f, 0.030f, 0.034f, oz = -0.012f),
                    Ring(-0.10f, 0.044f, 0.056f, oz = 0.004f),
                    Ring(0.02f, 0.056f, 0.068f)
                ),
                segs = 14
            ),
            houndTail = buildLoft(
                listOf(
                    Ring(0.00f, 0.028f, 0.028f),
                    Ring(0.14f, 0.020f, 0.020f, oz = -0.04f),
                    Ring(0.28f, 0.010f, 0.010f, oz = -0.10f)
                ),
                segs = 10
            ),
            houndCollar = buildLoft(
                listOf(
                    Ring(-0.028f, 0.118f, 0.126f),
                    Ring(0.028f, 0.118f, 0.126f)
                ),
                segs = 18
            ),
            hoodPointed = buildLoft(
                listOf(
                    Ring(-0.04f, 0.142f, 0.150f, oz = -0.010f),
                    Ring(0.09f, 0.126f, 0.136f, oz = -0.008f),
                    Ring(0.20f, 0.106f, 0.116f, oz = -0.024f),
                    Ring(0.32f, 0.056f, 0.068f, oz = -0.088f),
                    Ring(0.41f, 0.014f, 0.018f, oz = -0.165f)
                ),
                segs = 20
            ),
            robeSkirt = buildLoft(
                listOf(
                    Ring(-0.74f, 0.285f, 0.235f),
                    Ring(-0.46f, 0.246f, 0.198f),
                    Ring(-0.18f, 0.214f, 0.166f),
                    Ring(0.06f, 0.196f, 0.148f)
                ),
                segs = 22,
                capBottom = false
            ),
            apron = buildApron(),
            crownGreathelm = buildLoft(
                listOf(
                    Ring(-0.02f, 0.128f, 0.142f),
                    Ring(0.11f, 0.122f, 0.136f),
                    Ring(0.24f, 0.116f, 0.128f),
                    Ring(0.29f, 0.132f, 0.146f),
                    Ring(0.36f, 0.134f, 0.148f),
                    Ring(0.39f, 0.082f, 0.092f)
                ),
                segs = 20
            ),
            helmCrest = buildHelmCrest(),
            clubHead = buildLoft(
                listOf(
                    Ring(-0.05f, 0.028f, 0.028f),
                    Ring(0.10f, 0.052f, 0.052f),
                    Ring(0.28f, 0.072f, 0.072f),
                    Ring(0.42f, 0.058f, 0.058f),
                    Ring(0.48f, 0.024f, 0.024f)
                ),
                segs = 14
            ),
            morningstar = buildMorningstar(),
            spearHead = buildSpearHead(),
            executionerAxe = buildExecutionerAxe(),
            warhammerHead = buildWarhammerHead(),
            crossbowProd = buildCrossbowProd()
        )

        private fun buildHoundBody(): GlMesh {
            // Oriented along +Z (chest forward, haunches back), built as horizontal loft rotated into Z
            val rings = listOf(
                Ring(-0.34f, 0.095f, 0.115f, oz = -0.02f),
                Ring(-0.22f, 0.135f, 0.155f, oz = 0.00f),
                Ring(-0.05f, 0.118f, 0.122f, oz = -0.01f),
                Ring(0.14f, 0.148f, 0.175f, oz = 0.01f),
                Ring(0.30f, 0.142f, 0.165f, oz = 0.02f),
                Ring(0.40f, 0.088f, 0.098f, oz = 0.04f)
            )
            val cols = 18
            val rows = rings.size
            val acc = VertexAcc(rows * cols * 6 * 8)
            val px = Array(rows) { FloatArray(cols) }
            val py = Array(rows) { FloatArray(cols) }
            val pz = Array(rows) { FloatArray(cols) }
            for (r in 0 until rows) {
                val ring = rings[r]
                for (c in 0 until cols) {
                    val a = (c.toFloat() / cols) * 2f * PI.toFloat()
                    px[r][c] = cos(a) * ring.rx + ring.ox
                    py[r][c] = sin(a) * ring.rz + ring.oz
                    pz[r][c] = ring.y
                }
            }
            for (r in 0 until rows - 1) {
                val v0 = r.toFloat() / (rows - 1); val v1 = (r + 1).toFloat() / (rows - 1)
                for (c in 0 until cols) {
                    val cn = (c + 1) % cols
                    val u0 = c.toFloat() / cols; val u1 = (c + 1).toFloat() / cols
                    val aMid = ((c + 0.5f) / cols) * 2f * PI.toFloat()
                    val nx = cos(aMid); val ny = sin(aMid)
                    acc.quad(
                        px[r][c], py[r][c], pz[r][c], u0, v0,
                        px[r][cn], py[r][cn], pz[r][cn], u1, v0,
                        px[r + 1][cn], py[r + 1][cn], pz[r + 1][cn], u1, v1,
                        px[r + 1][c], py[r + 1][c], pz[r + 1][c], u0, v1,
                        nx, ny, 0f
                    )
                }
            }
            return GlMesh(acc.toArray())
        }

        private fun buildLoft(rings: List<Ring>, segs: Int, capBottom: Boolean = true, capTop: Boolean = true): GlMesh {
            val rows = rings.size
            val acc = VertexAcc((rows * segs * 6 + segs * 6) * 8)
            val px = Array(rows) { FloatArray(segs) }
            val py = Array(rows) { FloatArray(segs) }
            val pz = Array(rows) { FloatArray(segs) }
            for (r in 0 until rows) {
                val ring = rings[r]
                for (c in 0 until segs) {
                    val a = (c.toFloat() / segs) * 2f * PI.toFloat()
                    px[r][c] = ring.ox + cos(a) * ring.rx
                    py[r][c] = ring.y
                    pz[r][c] = ring.oz + sin(a) * ring.rz
                }
            }
            for (r in 0 until rows - 1) {
                val v0 = 1f - r.toFloat() / (rows - 1); val v1 = 1f - (r + 1).toFloat() / (rows - 1)
                for (c in 0 until segs) {
                    val cn = (c + 1) % segs
                    val u0 = c.toFloat() / segs; val u1 = (c + 1).toFloat() / segs
                    val dx = px[r][cn] - px[r][c]; val dz = pz[r][cn] - pz[r][c]
                    val ux = px[r + 1][c] - px[r][c]; val uy = py[r + 1][c] - py[r][c]; val uz = pz[r + 1][c] - pz[r][c]
                    var nx = uy * dz - uz * 0f
                    var ny = uz * dx - ux * dz
                    var nz = ux * 0f - uy * dx
                    val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                    nx /= len; ny /= len; nz /= len
                    acc.quad(
                        px[r][c], py[r][c], pz[r][c], u0, v0,
                        px[r][cn], py[r][cn], pz[r][cn], u1, v0,
                        px[r + 1][cn], py[r + 1][cn], pz[r + 1][cn], u1, v1,
                        px[r + 1][c], py[r + 1][c], pz[r + 1][c], u0, v1,
                        nx, ny, nz
                    )
                }
            }
            if (capBottom) {
                val r0 = rings.first()
                for (c in 0 until segs) {
                    val cn = (c + 1) % segs
                    acc.vert(r0.ox, r0.y, r0.oz, 0f, -1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[0][c], py[0][c], pz[0][c], 0f, -1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[0][cn], py[0][cn], pz[0][cn], 0f, -1f, 0f, 0.5f, 0.5f)
                }
            }
            if (capTop) {
                val last = rows - 1; val rt = rings[last]
                for (c in 0 until segs) {
                    val cn = (c + 1) % segs
                    acc.vert(rt.ox, rt.y, rt.oz, 0f, 1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[last][cn], py[last][cn], pz[last][cn], 0f, 1f, 0f, 0.5f, 0.5f)
                    acc.vert(px[last][c], py[last][c], pz[last][c], 0f, 1f, 0f, 0.5f, 0.5f)
                }
            }
            return GlMesh(acc.toArray())
        }

        private fun buildApron(): GlMesh {
            val acc = VertexAcc(12 * 8)
            val hwTop = 0.165f; val hwBot = 0.215f
            val yTop = 0.04f; val yBot = -0.58f
            val zF = 0.185f; val th = 0.022f
            acc.quad(-hwTop, yTop, zF, 0f, 0f, hwTop, yTop, zF, 1f, 0f, hwBot, yBot, zF + 0.03f, 1f, 1f, -hwBot, yBot, zF + 0.03f, 0f, 1f, 0f, 0f, 1f)
            acc.quad(hwTop, yTop, zF - th, 0f, 0f, -hwTop, yTop, zF - th, 1f, 0f, -hwBot, yBot, zF + 0.03f - th, 1f, 1f, hwBot, yBot, zF + 0.03f - th, 0f, 1f, 0f, 0f, -1f)
            return GlMesh(acc.toArray())
        }

        private fun buildHelmCrest(): GlMesh {
            // Ridged iron plume crest running front-to-back along +Z / -Z
            val acc = VertexAcc(48 * 8)
            val segs = 7
            val hw = 0.020f
            for (i in 0 until segs) {
                val t0 = i.toFloat() / segs; val t1 = (i + 1).toFloat() / segs
                val z0 = 0.14f - t0 * 0.42f; val z1 = 0.14f - t1 * 0.42f
                val h0 = 0.08f + sin(t0 * PI.toFloat()) * 0.15f
                val h1 = 0.08f + sin(t1 * PI.toFloat()) * 0.15f
                val y0 = 0.30f; val y1 = 0.30f
                acc.quad(-hw, y0, z0, t0, 0f, -hw, y0, z1, t1, 0f, -hw * 0.4f, y1 + h1, z1, t1, 1f, -hw * 0.4f, y0 + h0, z0, t0, 1f, -1f, 0.1f, 0f)
                acc.quad(hw, y0, z1, t1, 0f, hw, y0, z0, t0, 0f, hw * 0.4f, y0 + h0, z0, t0, 1f, hw * 0.4f, y1 + h1, z1, t1, 1f, 1f, 0.1f, 0f)
                acc.quad(-hw * 0.4f, y0 + h0, z0, 0f, t0, -hw * 0.4f, y1 + h1, z1, 0f, t1, hw * 0.4f, y1 + h1, z1, 1f, t1, hw * 0.4f, y0 + h0, z0, 1f, t0, 0f, 1f, 0f)
            }
            return GlMesh(acc.toArray())
        }

        private fun buildMorningstar(): GlMesh {
            val acc = VertexAcc(320 * 8)
            val r = 0.105f
            // Octagonal ball core + 8 forged spikes
            val segs = 10; val rings = 5
            for (ri in 0 until rings) {
                val p0 = -PI.toFloat() * 0.5f + PI.toFloat() * (ri.toFloat() / rings)
                val p1 = -PI.toFloat() * 0.5f + PI.toFloat() * ((ri + 1).toFloat() / rings)
                for (si in 0 until segs) {
                    val a0 = 2f * PI.toFloat() * (si.toFloat() / segs)
                    val a1 = 2f * PI.toFloat() * ((si + 1).toFloat() / segs)
                    val x00 = cos(p0) * cos(a0) * r; val y00 = sin(p0) * r; val z00 = cos(p0) * sin(a0) * r
                    val x01 = cos(p0) * cos(a1) * r; val y01 = sin(p0) * r; val z01 = cos(p0) * sin(a1) * r
                    val x11 = cos(p1) * cos(a1) * r; val y11 = sin(p1) * r; val z11 = cos(p1) * sin(a1) * r
                    val x10 = cos(p1) * cos(a0) * r; val y10 = sin(p1) * r; val z10 = cos(p1) * sin(a0) * r
                    acc.quad(x00, y00, z00, 0f, 0f, x01, y01, z01, 1f, 0f, x11, y11, z11, 1f, 1f, x10, y10, z10, 0f, 1f, x00 / r, y00 / r, z00 / r)
                }
            }
            fun spike(dx: Float, dy: Float, dz: Float) {
                val bx = dy; val by = -dx; val bz = 0f
                val bl = sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(0.01f)
                val ux = (bx / bl) * 0.025f; val uy = (by / bl) * 0.025f; val uz = (bz / bl) * 0.025f
                val vx = (dy * uz - dz * uy) * 40f * 0.025f; val vy = (dz * ux - dx * uz) * 40f * 0.025f; val vz = (dx * uy - dy * ux) * 40f * 0.025f
                val tx = dx * 0.21f; val ty = dy * 0.21f; val tz = dz * 0.21f
                val cx = dx * 0.08f; val cy = dy * 0.08f; val cz = dz * 0.08f
                val pts = arrayOf(
                    floatArrayOf(cx + ux, cy + uy, cz + uz),
                    floatArrayOf(cx + vx, cy + vy, cz + vz),
                    floatArrayOf(cx - ux, cy - uy, cz - uz),
                    floatArrayOf(cx - vx, cy - vy, cz - vz)
                )
                for (i in 0..3) {
                    val p = pts[i]; val q = pts[(i + 1) % 4]
                    acc.vert(p[0], p[1], p[2], dx, dy, dz, 0f, 0f)
                    acc.vert(q[0], q[1], q[2], dx, dy, dz, 1f, 0f)
                    acc.vert(tx, ty, tz, dx, dy, dz, 0.5f, 1f)
                }
            }
            spike(1f, 0f, 0f); spike(-1f, 0f, 0f); spike(0f, 1f, 0f); spike(0f, -1f, 0f)
            spike(0f, 0f, 1f); spike(0.7f, 0.7f, 0f); spike(-0.7f, 0.7f, 0f)
            return GlMesh(acc.toArray())
        }

        private fun buildSpearHead(): GlMesh {
            val acc = VertexAcc(48 * 8)
            fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, nx: Float, ny: Float, nz: Float) {
                acc.vert(ax, ay, az, nx, ny, nz, 0.5f, 0f)
                acc.vert(bx, by, bz, nx, ny, nz, 1f, 0f)
                acc.vert(cx, cy, cz, nx, ny, nz, 0.5f, 1f)
            }
            val hw = 0.056f; val ht = 0.020f; val midZ = 0.14f; val tipZ = 0.44f
            // Rear taper
            tri(0f, ht, 0f, hw, 0f, midZ, 0f, ht, midZ, 0.35f, 0.9f, -0.2f)
            tri(0f, ht, 0f, 0f, ht, midZ, -hw, 0f, midZ, -0.35f, 0.9f, -0.2f)
            tri(0f, -ht, 0f, 0f, -ht, midZ, hw, 0f, midZ, 0.35f, -0.9f, -0.2f)
            tri(0f, -ht, 0f, -hw, 0f, midZ, 0f, -ht, midZ, -0.35f, -0.9f, -0.2f)
            // Forward diamond point
            tri(0f, ht, midZ, hw, 0f, midZ, 0f, 0f, tipZ, 0.5f, 0.8f, 0.35f)
            tri(-hw, 0f, midZ, 0f, ht, midZ, 0f, 0f, tipZ, -0.5f, 0.8f, 0.35f)
            tri(hw, 0f, midZ, 0f, -ht, midZ, 0f, 0f, tipZ, 0.5f, -0.8f, 0.35f)
            tri(0f, -ht, midZ, -hw, 0f, midZ, 0f, 0f, tipZ, -0.5f, -0.8f, 0.35f)
            return GlMesh(acc.toArray())
        }

        private fun buildExecutionerAxe(): GlMesh {
            // Giant curved double-bearded cleaver blade oriented forward (+X cutting edge before rotZ(-90))
            val cols = 10
            val acc = VertexAcc(cols * 24 * 8)
            for (i in 0 until cols) {
                val t0 = i.toFloat() / cols; val t1 = (i + 1).toFloat() / cols
                val z0 = -0.22f + t0 * 0.58f; val z1 = -0.22f + t1 * 0.58f
                val r0 = 0.28f + sin(t0 * PI.toFloat()) * 0.26f
                val r1 = 0.28f + sin(t1 * PI.toFloat()) * 0.26f
                val sp = 0.044f; val ed = 0.008f
                acc.quad(0.02f, sp, z0, 0.4f, t0, r0, ed, z0, 1f, t0, r1, ed, z1, 1f, t1, 0.02f, sp, z1, 0.4f, t1, 0f, 1f, 0f)
                acc.quad(r0, -ed, z0, 1f, t0, 0.02f, -sp, z0, 0.4f, t0, 0.02f, -sp, z1, 0.4f, t1, r1, -ed, z1, 1f, t1, 0f, -1f, 0f)
                acc.quad(r0, ed, z0, 0.9f, t0, r0, -ed, z0, 1f, t0, r1, -ed, z1, 1f, t1, r1, ed, z1, 0.9f, t1, 1f, 0f, 0f)
            }
            return GlMesh(acc.toArray())
        }

        private fun buildWarhammerHead(): GlMesh {
            val acc = VertexAcc(120 * 8)
            fun box(cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float) {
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
            // Central socket
            box(0f, 0f, 0f, 0.08f, 0.075f, 0.085f)
            // Heavy striking hammer block (+X)
            box(0.18f, 0f, 0f, 0.13f, 0.088f, 0.095f)
            box(0.32f, 0f, 0f, 0.025f, 0.102f, 0.108f)
            // Rear armor-piercing beak (-X)
            acc.vert(-0.08f, 0.065f, 0.055f, -0.4f, 0.8f, 0.3f, 0f, 0f)
            acc.vert(-0.08f, 0.065f, -0.055f, -0.4f, 0.8f, -0.3f, 1f, 0f)
            acc.vert(-0.34f, 0f, 0f, -0.8f, 0.5f, 0f, 0.5f, 1f)
            acc.vert(-0.08f, -0.065f, -0.055f, -0.4f, -0.8f, -0.3f, 0f, 0f)
            acc.vert(-0.08f, -0.065f, 0.055f, -0.4f, -0.8f, 0.3f, 1f, 0f)
            acc.vert(-0.34f, 0f, 0f, -0.8f, -0.5f, 0f, 0.5f, 1f)
            // Top finial spike (+Z)
            acc.vert(0.05f, 0f, 0.085f, 0.8f, 0f, 0.5f, 0f, 0f)
            acc.vert(0f, 0.05f, 0.085f, 0f, 0.8f, 0.5f, 1f, 0f)
            acc.vert(0f, 0f, 0.38f, 0.4f, 0.4f, 0.8f, 0.5f, 1f)
            acc.vert(-0.05f, 0f, 0.085f, -0.8f, 0f, 0.5f, 0f, 0f)
            acc.vert(0f, -0.05f, 0.085f, 0f, -0.8f, 0.5f, 1f, 0f)
            acc.vert(0f, 0f, 0.38f, -0.4f, -0.4f, 0.8f, 0.5f, 1f)
            return GlMesh(acc.toArray())
        }

        private fun buildCrossbowProd(): GlMesh {
            // Swept steel bow prod spanning +-X at Z=+0.28
            val acc = VertexAcc(64 * 8)
            val segs = 8
            val hw = 0.018f
            for (i in 0 until segs) {
                val f0 = (i.toFloat() / segs) * 2f - 1f
                val f1 = ((i + 1).toFloat() / segs) * 2f - 1f
                val x0 = f0 * 0.34f; val x1 = f1 * 0.34f
                val z0 = -f0 * f0 * 0.14f; val z1 = -f1 * f1 * 0.14f
                acc.quad(x0, -hw, z0, 0f, 0f, x1, -hw, z1, 1f, 0f, x1, hw, z1, 1f, 1f, x0, hw, z0, 0f, 1f, 0f, 0f, 1f)
                acc.quad(x0, hw, z0 - 0.02f, 0f, 0f, x1, hw, z1 - 0.02f, 1f, 0f, x1, -hw, z1 - 0.02f, 1f, 1f, x0, -hw, z0 - 0.02f, 0f, 1f, 0f, 0f, -1f)
                acc.quad(x0, hw, z0, 0f, 0f, x1, hw, z1, 1f, 0f, x1, hw, z1 - 0.02f, 1f, 1f, x0, hw, z0 - 0.02f, 0f, 1f, 0f, 1f, 0f)
            }
            return GlMesh(acc.toArray())
        }
    }
}

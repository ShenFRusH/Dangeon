package com.example

import com.example.gl.PbrMapGenerator
import com.example.gl.PbrSurfaceProfile
import com.example.gl.ShadowMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PbrAndShadowTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        0xFF000000.toInt() or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun chR(c: Int) = (c ushr 16) and 0xFF
    private fun chG(c: Int) = (c ushr 8) and 0xFF
    private fun chB(c: Int) = c and 0xFF

    @Test
    fun uniformImageProducesFlatNormal() {
        val size = 32
        val src = IntArray(size * size) { rgb(120, 120, 120) }
        val maps = PbrMapGenerator.generateFromArgb(src, size, PbrSurfaceProfile.STONE_FLOOR, wrap = true)
        for (px in maps.normalArgb) {
            assertTrue("Expected nr ~128, got ${chR(px)}", abs(chR(px) - 128) <= 1)
            assertTrue("Expected ng ~128, got ${chG(px)}", abs(chG(px) - 128) <= 1)
            assertEquals(255, chB(px))
        }
    }

    @Test
    fun horizontalAndVerticalRampsTiltNormalsCorrectly() {
        val size = 32
        val horiz = IntArray(size * size) { i ->
            val x = i % size
            val v = (x * 255) / (size - 1)
            rgb(v, v, v)
        }
        val hMaps = PbrMapGenerator.generateFromArgb(horiz, size, PbrSurfaceProfile.STONE_WALL, wrap = false)
        val center = (size / 2) * size + (size / 2)
        val hPx = hMaps.normalArgb[center]
        assertTrue("Rising +X ramp should tilt nx negative (nr < 126), got ${chR(hPx)}", chR(hPx) < 126)
        assertTrue("Expected nb >= 128, got ${chB(hPx)}", chB(hPx) >= 128)

        val vert = IntArray(size * size) { i ->
            val y = i / size
            val v = (y * 255) / (size - 1)
            rgb(v, v, v)
        }
        val vMaps = PbrMapGenerator.generateFromArgb(vert, size, PbrSurfaceProfile.STONE_WALL, wrap = false)
        val vPx = vMaps.normalArgb[center]
        assertTrue("Rising +Y ramp should tilt ny negative (ng < 126), got ${chG(vPx)}", chG(vPx) < 126)
        assertTrue("Expected nb >= 128, got ${chB(vPx)}", chB(vPx) >= 128)
    }

    @Test
    fun narrowDarkCreviceLowersAmbientOcclusion() {
        val size = 32
        val src = IntArray(size * size) { i ->
            val x = i % size
            if (x == 15 || x == 16) rgb(16, 16, 16) else rgb(186, 186, 186)
        }
        val maps = PbrMapGenerator.generateFromArgb(src, size, PbrSurfaceProfile.STONE_FLOOR, wrap = false)
        val creviceAo = chR(maps.ormArgb[16 * size + 16])
        val flatAo = chR(maps.ormArgb[16 * size + 4])
        assertTrue("Crevice AO ($creviceAo) must be lower than flat AO ($flatAo)", creviceAo < flatAo)
    }

    @Test
    fun rustAwareSteelSeparatesRustFromCleanSteel() {
        val size = 32
        val src = IntArray(size * size) { i ->
            if (i % size < size / 2) rgb(176, 180, 184) else rgb(148, 86, 42)
        }
        val maps = PbrMapGenerator.generateFromArgb(src, size, PbrSurfaceProfile.RUSTED_STEEL, wrap = false)
        val steel = maps.ormArgb[16 * size + 6]
        val rust = maps.ormArgb[16 * size + 26]
        assertTrue(
            "Rust metallic (${chB(rust)}) should be much lower than steel (${chB(steel)})",
            chB(rust) < chB(steel) - 100
        )
        assertTrue(
            "Rust roughness (${chG(rust)}) should be much higher than steel (${chG(steel)})",
            chG(rust) > chG(steel) + 80
        )
    }

    @Test
    fun brassAwareBrigandinePopsRivetsFromLeather() {
        val size = 32
        val src = IntArray(size * size) { i ->
            if (i % size < size / 2) rgb(44, 34, 28) else rgb(204, 166, 72)
        }
        val maps = PbrMapGenerator.generateFromArgb(src, size, PbrSurfaceProfile.BRIGANDINE, wrap = false)
        val leather = maps.ormArgb[16 * size + 6]
        val brass = maps.ormArgb[16 * size + 26]
        assertTrue(
            "Brass metallic (${chB(brass)}) should far exceed leather (${chB(leather)})",
            chB(brass) > chB(leather) + 150
        )
        assertTrue(
            "Brass roughness (${chG(brass)}) should be much lower than leather (${chG(leather)})",
            chG(brass) < chG(leather) - 100
        )
    }

    @Test
    fun chainmailGapsDropMetallicAndAo() {
        val size = 32
        val src = IntArray(size * size) { i ->
            if (i % size < size / 2) rgb(180, 182, 186) else rgb(8, 8, 8)
        }
        val maps = PbrMapGenerator.generateFromArgb(src, size, PbrSurfaceProfile.CHAINMAIL, wrap = false)
        val link = maps.ormArgb[16 * size + 6]
        val gap = maps.ormArgb[16 * size + 26]
        assertTrue(
            "Gap metallic (${chB(gap)}) should be far below link (${chB(link)})",
            chB(gap) < chB(link) - 150
        )
        assertTrue(
            "Gap AO (${chR(gap)}) should be far below link (${chR(link)})",
            chR(gap) < chR(link) - 100
        )
    }

    @Test
    fun allSurfaceProfilesProduceValidUpperHemisphereNormals() {
        val size = 16
        val src = IntArray(size * size) { i ->
            val x = i % size
            val y = i / size
            rgb((x * 16).coerceIn(0, 255), (y * 16).coerceIn(0, 255), ((x + y) * 8).coerceIn(0, 255))
        }
        assertEquals(18, PbrSurfaceProfile.entries.size)
        for (profile in PbrSurfaceProfile.entries) {
            val maps = PbrMapGenerator.generateFromArgb(src, size, profile, wrap = true)
            assertEquals(size * size, maps.normalArgb.size)
            assertEquals(size * size, maps.ormArgb.size)
            for (px in maps.normalArgb) {
                assertTrue("${profile.name} produced nb < 128: ${chB(px)}", chB(px) >= 128)
            }
        }
    }

    @Test
    fun shadowKeyLightIsUnitLengthAndAboveHorizon() {
        val d = ShadowMap.KEY_LIGHT_DIR
        val len = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        assertEquals(1f, len, 1e-4f)
        assertTrue("Expected key light y > 0.5, got ${d[1]}", d[1] > 0.5f)
    }

    @Test
    fun shadowDepthPackUnpackRoundTripIsAccurate() {
        val samples = mutableListOf(0.001f, 0.0137f, 0.125f, 0.333333f, 0.5f, 0.72891f, 0.999f)
        for (k in 1..254 step 17) samples.add(k / 255f)
        for (d in samples) {
            val enc = ShadowMap.packDepthRgb(d)
            val dec = ShadowMap.unpackDepthRgb(enc[0], enc[1], enc[2])
            val err = abs(dec - d)
            assertTrue("Depth $d round-trip error $err >= 0.0001 (enc=${enc.contentToString()})", err < 0.0001f)
        }
    }

    @Test
    fun snappedLightMatrixAlignsTranslationToTexelGrid() {
        val mapSize = 1024
        val texelStep = 2f / mapSize
        val out = FloatArray(16)
        val view = FloatArray(16)
        val ortho = FloatArray(16)
        val origin = FloatArray(4)

        val centers = listOf(
            Triple(3.17f, 0f, 7.83f),
            Triple(-4.42f, 0.25f, 12.19f),
            Triple(19.991f, 0f, 0.013f)
        )
        for ((cx, cy, cz) in centers) {
            ShadowMap.buildSnappedLightMatrix(
                out, view, ortho, origin,
                cx, cy, cz, ShadowMap.DEFAULT_HALF_EXTENT, mapSize
            )
            val tx = out[12] / texelStep
            val ty = out[13] / texelStep
            assertEquals("out[12] not snapped for ($cx,$cy,$cz)", round(tx), tx, 1e-3f)
            assertEquals("out[13] not snapped for ($cx,$cy,$cz)", round(ty), ty, 1e-3f)
        }
    }
}

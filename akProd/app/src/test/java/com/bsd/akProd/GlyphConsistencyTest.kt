package com.bsd.akProd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/** PBI-IMM-02 (HYUNDAI 5단 사출 및 보압): slashed 0s read as 2/3/6 are corrected, real digits next to 0 are kept. */
class GlyphConsistencyTest {
    private fun crop(b: FloatArray): Triple<Int, Int, IntArray> {
        val image = ImageIO.read(File("src/androidTest/assets/pbfive1130/pbi02_104143.jpg"))
        val w = image.width; val h = image.height
        val l = (b[0] * w).toInt(); val t = (b[1] * h).toInt(); val r = (b[2] * w).toInt(); val bt = (b[3] * h).toInt()
        val px = IntArray((r - l) * (bt - t)); image.getRGB(l, t, r - l, bt - t, px, 0, r - l)
        return Triple(r - l, bt - t, px)
    }
    private fun correct(b: FloatArray, text: String) = crop(b).let { (w, h, px) -> GlyphConsistency.correct(w, h, px, text) }

    private val ht2 = floatArrayOf(.362f, .5478f, .435f, .5700f)
    private val ht1 = floatArrayOf(.435f, .5497f, .507f, .5720f)

    @Test
    fun slashedZeroReadAsTwoBecomesZero() {
        // HT2 000.0, read 200.0 twice.
        assertEquals("000.0", correct(ht2, "200.0"))
    }

    @Test
    fun eightShapedLikeTheCellsZerosBecomesZero() {
        // HT1 020.0 read 820.0: its "8" measures like the cell's own 0s on slash and middle bar.
        assertEquals("020.0", correct(ht1, "820.0"))
    }

    @Test
    fun realEightsNextToZeroStay() {
        // PB 6호기 BP 08, S5 080.0, IP4 038: a real 8 has a clearly stronger middle bar than the 0 beside it.
        for ((photo, box, text) in listOf(
            Triple("pbmiracon1127/pb6_0522.jpg", floatArrayOf(.3693f, .4275f, .3893f, .4370f), "08"),
            Triple("pbmiracon1127/pb6_0522.jpg", floatArrayOf(.3180f, .4925f, .3713f, .5020f), "080.0"),
            Triple("pbinjection1127/pb6inj_9.jpg", floatArrayOf(.2673f, .3640f, .3120f, .3795f), "038"))) {
            val image = ImageIO.read(File("src/androidTest/assets/$photo"))
            val w = image.width; val h = image.height
            val padY = (box[3] - box[1]) * .25f; val padX = (box[3] - box[1]) * .3f
            val l = ((box[0] - padX) * w).toInt(); val r = ((box[2] + padX) * w).toInt()
            val t = ((box[1] - padY) * h).toInt(); val b = ((box[3] + padY) * h).toInt()
            val px = IntArray((r - l) * (b - t)); image.getRGB(l, t, r - l, b - t, px, 0, r - l)
            assertNull("$photo $text", GlyphConsistency.correct(r - l, b - t, px, text))
        }
    }

    @Test
    fun realDigitsNextToZeroStay() {
        assertNull(correct(ht1, "020.0"))
        assertNull(correct(floatArrayOf(.150f, .4423f, .215f, .4573f), "032"))
        assertNull(correct(floatArrayOf(.222f, .4423f, .287f, .4573f), "036"))
        // A real 8 resembles a slashed 0 on the grid; its middle bar (no slash) keeps it.
        assertNull(correct(floatArrayOf(.294f, .4423f, .359f, .4573f), "038"))
    }

    @Test
    fun cursorBoxOnlyWhereTheCursorIs() {
        // HP1 040 in the cursor box at the end of a wide cell crop; IP1/IV1 bold digits with the ▓ marker are not boxes.
        assertNotNull(crop(floatArrayOf(.435f, .5188f, .507f, .5381f)).let { (w, h, px) -> CursorCell.box(w, h, px) })
        assertNull(crop(floatArrayOf(.430f, .4400f, .510f, .4620f)).let { (w, h, px) -> CursorCell.box(w, h, px) })
        assertNull(crop(floatArrayOf(.430f, .4660f, .510f, .4890f)).let { (w, h, px) -> CursorCell.box(w, h, px) })
        assertNull(crop(ht1).let { (w, h, px) -> CursorCell.box(w, h, px) })
    }
}

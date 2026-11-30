package com.bsd.akProd

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/** Color HYUNDAI 사출·보압 (colored1130/20261130_100930): the empty 보압 3/2 시간 cells show "0.0", which ML Kit skips. */
class ColorZeroPointTest {
    private val image = ImageIO.read(File("src/androidTest/assets/colored1130/20261130_100930.jpg"))

    /** The cell crop of the app: the green header's column, rows found by the color reader (시간 row at .380–.440). */
    private fun cell(left: Float, right: Float, dy: Float = 0f): Boolean {
        val top = .3804696f + dy; val bottom = .43993005f + dy; val cw = right - left; val ch = bottom - top
        val x = ((left + cw * .06f) * image.width).toInt(); val y = ((top + ch * .10f) * image.height).toInt()
        val w = ((right - cw * .06f) * image.width).toInt() - x; val h = ((bottom - ch * .10f) * image.height).toInt() - y
        val px = IntArray(w * h); image.getRGB(x, y, w, h, px, 0, w)
        return ColorZeroGlyph.zeroPointZero(w, h, px)
    }

    @Test
    fun emptyHoldTimesAreZero() {
        assertEquals(true, cell(.22714286f, .2907143f)) // 보압 3 시간 0.0
        assertEquals(true, cell(.2957143f, .35785714f)) // 보압 2 시간 0.0
    }

    @Test
    fun otherNumbersAreNot() {
        assertEquals(false, cell(.36357144f, .42571428f)) // 보압 1 시간 30.0
        assertEquals(false, cell(.44f, .50142854f)) // 사출 5 시간 25.0
        assertEquals(false, cell(.44f, .50142854f, .045f)) // 사출 5 위치 28.0 (half in the crop)
        assertEquals(false, cell(.36357144f, .42571428f, -.075f)) // 보압 1 속도 20 (red cell)
        assertEquals(false, cell(.22714286f, .2907143f, -.075f)) // 보압 3 압력: a single 0
    }
}

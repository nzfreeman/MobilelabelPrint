package com.labelprint.godex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageFitTest {

    private val B = ImageFit.BLACK
    private val W = ImageFit.WHITE

    @Test
    fun containKeepsRatioAndCenters() {
        // 200×100 그림을 100×100 영역에: 가로에 맞춰 100×50, 위아래 25씩 빈칸
        val b = ImageFit.place(200f, 100f, 100f, 100f, FIT_CONTAIN)
        assertEquals(ImageFit.Box(0f, 25f, 100f, 75f), b)
    }

    @Test
    fun coverFillsAndOverflows() {
        // 꽉 채우기: 세로에 맞춰 200×100, 좌우로 50씩 넘쳐서 잘림
        val b = ImageFit.place(200f, 100f, 100f, 100f, FIT_COVER)
        assertEquals(ImageFit.Box(-50f, 0f, 150f, 100f), b)
    }

    @Test
    fun stretchUsesWholeArea() {
        assertEquals(ImageFit.Box(0f, 0f, 80f, 30f), ImageFit.place(10f, 10f, 80f, 30f, FIT_STRETCH))
    }

    @Test
    fun transparentCountsAsWhitePaper() {
        assertEquals(255, ImageFit.luminance(0x00000000))
        assertEquals(0, ImageFit.luminance(B))
        assertEquals(255, ImageFit.luminance(W))
    }

    @Test
    fun contentBoundsTrimsWhiteBorder() {
        // 5×4, 가운데 (1,1)~(3,2)에만 검정
        val w = 5; val h = 4
        val px = IntArray(w * h) { W }
        px[1 * w + 1] = B; px[2 * w + 3] = B
        assertEquals(ImageFit.Box(1f, 1f, 4f, 3f), ImageFit.contentBounds(px, w, h))
    }

    @Test
    fun contentBoundsNullWhenBlank() {
        assertNull(ImageFit.contentBounds(IntArray(9) { W }, 3, 3))
        assertNull(ImageFit.contentBounds(IntArray(9) { 0 }, 3, 3))
    }

    @Test
    fun thresholdSplitsByBrightness() {
        val gray = { v: Int -> (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val px = intArrayOf(gray(50), gray(127), gray(128), gray(200))
        assertEquals(listOf(B, B, W, W), ImageFit.toMono(px, 4, 1, 128, false).toList())
        // 진하기를 올리면 더 밝은 회색도 검정이 된다
        assertEquals(listOf(B, B, B, W), ImageFit.toMono(px, 4, 1, 180, false).toList())
    }

    @Test
    fun ditherMakesMidGrayAboutHalfBlack() {
        val w = 40; val h = 40
        val mid = (0xFF shl 24) or (128 shl 16) or (128 shl 8) or 128
        val out = ImageFit.toMono(IntArray(w * h) { mid }, w, h, 128, true)
        val black = out.count { it == B }
        assertTrue("검정 점 $black 개", black in (w * h * 2 / 5)..(w * h * 3 / 5))
        assertTrue(out.all { it == B || it == W })
    }

    @Test
    fun ditherKeepsPureBlackAndWhite() {
        val px = intArrayOf(B, W, B, W)
        assertEquals(px.toList(), ImageFit.toMono(px, 2, 2, 128, true).toList())
    }

    @Test
    fun detectsFileKinds() {
        assertEquals(ImageFit.KIND_PDF, ImageFit.kindOf("%PDF-1.7".toByteArray()))
        assertEquals(ImageFit.KIND_PNG, ImageFit.kindOf(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())))
        assertEquals(ImageFit.KIND_JPG, ImageFit.kindOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertEquals(ImageFit.KIND_OTHER, ImageFit.kindOf("GIF89a".toByteArray()))
        assertEquals(ImageFit.KIND_OTHER, ImageFit.kindOf(ByteArray(0)))
    }

    @Test
    fun fitAreaToAspectKeepsWidthThenShrinks() {
        val a = PrintArea(xMm = 2f, yMm = 5f, wMm = 40f, hMm = 10f)
        // 가로 40 유지, 2:1이면 세로 20
        val r = Ezpl.fitAreaToAspect(a, 2f, 47f, 100f)
        assertEquals(40f, r.wMm, 0.001f); assertEquals(20f, r.hMm, 0.001f)
        // 세로로 긴 그림(1:4)이면 160이 필요하지만 남은 95까지만, 가로는 23.7(내림)
        val tall = Ezpl.fitAreaToAspect(a, 0.25f, 47f, 100f)
        assertEquals(95f, tall.hMm, 0.001f); assertEquals(23.7f, tall.wMm, 0.001f)
        assertEquals(null, Ezpl.areaProblem(LabelTemplate(id = "x", name = "x", imagePath = "", widthMm = 47f, lengthMm = 100f), tall))
    }

    @Test
    fun fullLabelAreaStaysInsideLabel() {
        val t = LabelTemplate(id = "x", name = "x", imagePath = "", widthMm = 47f, lengthMm = 143.37f, rotation = 90)
        val a = Ezpl.fullLabelArea(PrintArea(image = true), t)
        val (dw, dh) = Ezpl.designSize(t)
        assertEquals(0f, a.xMm, 0f)
        assertTrue(a.wMm <= dw && a.hMm <= dh)
        assertNull(Ezpl.areaProblem(t, a))
    }

    @Test
    fun imageAreasDoNotNeedBatchOrText() {
        val t = LabelTemplate(
            id = "x", name = "x", imagePath = "",
            areas = listOf(PrintArea(image = true, imagePath = "/a.png", text = "{BATCH}")),
        )
        assertFalse(Ezpl.uses(t, "batch"))
        assertTrue(Ezpl.areaLines(t.areas[0], "B1", "", "BB", t.options).isEmpty())
        assertNull(Ezpl.missingImage(t))
        assertEquals(0, Ezpl.missingImage(t.copy(areas = listOf(PrintArea(image = true)))))
    }
}

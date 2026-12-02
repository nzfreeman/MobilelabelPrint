package com.labelprint.godex

import kotlin.math.max
import kotlin.math.min

/**
 * 그림(PDF·PNG·JPG)을 인쇄 영역에 맞추고 흑백 점으로 바꾸는 계산. 안드로이드 클래스에 의존하지 않는다.
 * 픽셀은 ARGB 정수 배열(가로 w × 세로 h)이다.
 */
object ImageFit {

    /** 사각형(픽셀 단위, 오른쪽·아래는 포함하지 않음). */
    data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        val w get() = r - l
        val h get() = b - t
    }

    /** 투명은 흰 종이로 보고 밝기(0 검정 ~ 255 흰색)를 구한다. */
    fun luminance(p: Int): Int {
        val a = (p ushr 24) and 0xff
        val lum = (((p shr 16) and 0xff) * 299 + ((p shr 8) and 0xff) * 587 + (p and 0xff) * 114) / 1000
        return (lum * a + 255 * (255 - a)) / 255
    }

    /**
     * 흰(또는 투명) 여백을 뺀 내용 범위. 밝기가 limit보다 어두운 점이 하나도 없으면 null.
     * PDF나 스캔 파일 둘레의 빈 종이를 잘라 내어 그림이 영역을 꽉 채우게 한다.
     */
    fun contentBounds(px: IntArray, w: Int, h: Int, limit: Int = 235): Box? {
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (luminance(px[row + x]) < limit) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
            }
        }
        return if (r < 0) null else Box(l.toFloat(), t.toFloat(), (r + 1).toFloat(), (b + 1).toFloat())
    }

    /**
     * 그림(sw × sh)을 영역(dw × dh)의 어디에 그릴지.
     * FIT_CONTAIN은 비율을 지키며 영역 안에 다 보이게(가운데), FIT_COVER는 비율을 지키며 영역을 꽉 채우고
     * 넘치는 부분은 잘리게(가운데), FIT_STRETCH는 비율을 무시하고 영역에 맞춰 늘린다.
     */
    fun place(sw: Float, sh: Float, dw: Float, dh: Float, mode: Int): Box {
        if (sw <= 0f || sh <= 0f || mode == FIT_STRETCH) return Box(0f, 0f, dw, dh)
        val s = if (mode == FIT_COVER) max(dw / sw, dh / sh) else min(dw / sw, dh / sh)
        val w = sw * s
        val h = sh * s
        val l = (dw - w) / 2f
        val t = (dh - h) / 2f
        return Box(l, t, l + w, t + h)
    }

    /**
     * 회색 그림을 검정(0xFF000000)·흰색(0xFFFFFFFF) 두 색으로 바꾼다.
     * dither가 false면 밝기가 threshold보다 어두운 점만 검정(로고·글자·바코드용).
     * true면 오차 확산(Floyd–Steinberg)으로 회색을 점의 밀도로 나타낸다(사진용).
     */
    fun toMono(px: IntArray, w: Int, h: Int, threshold: Int, dither: Boolean): IntArray {
        val out = IntArray(w * h)
        val cut = threshold.coerceIn(1, 254)
        if (!dither) {
            for (i in out.indices) out[i] = if (luminance(px[i]) < cut) BLACK else WHITE
            return out
        }
        // 밝기 기준을 옮기면 전체가 밝아지거나 어두워지도록, 오차 확산 전에 밝기를 그만큼 민다.
        val shift = 128 - cut
        val lum = FloatArray(w * h) { (luminance(px[it]) + shift).toFloat() }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val old = lum[i]
                val black = old < 128f
                out[i] = if (black) BLACK else WHITE
                val err = old - (if (black) 0f else 255f)
                if (x + 1 < w) lum[i + 1] += err * 7f / 16f
                if (y + 1 < h) {
                    if (x > 0) lum[i + w - 1] += err * 3f / 16f
                    lum[i + w] += err * 5f / 16f
                    if (x + 1 < w) lum[i + w + 1] += err * 1f / 16f
                }
            }
        }
        return out
    }

    /** 파일 앞부분으로 종류를 알아낸다. */
    fun kindOf(head: ByteArray): String = when {
        head.size >= 4 && head[0] == '%'.code.toByte() && head[1] == 'P'.code.toByte() &&
            head[2] == 'D'.code.toByte() && head[3] == 'F'.code.toByte() -> KIND_PDF
        head.size >= 3 && (head[0].toInt() and 0xff) == 0x89 && head[1] == 'P'.code.toByte() &&
            head[2] == 'N'.code.toByte() -> KIND_PNG
        head.size >= 2 && (head[0].toInt() and 0xff) == 0xFF && (head[1].toInt() and 0xff) == 0xD8 -> KIND_JPG
        else -> KIND_OTHER
    }

    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()

    const val KIND_PDF = "pdf"
    const val KIND_PNG = "png"
    const val KIND_JPG = "jpg"
    const val KIND_OTHER = "other"
}

/** 그림 맞춤 방식. */
const val FIT_CONTAIN = 0
const val FIT_COVER = 1
const val FIT_STRETCH = 2

val FIT_MODES = listOf(FIT_CONTAIN to "비율 유지 (다 보이게)", FIT_COVER to "꽉 채우기 (넘치면 자름)", FIT_STRETCH to "늘려서 맞춤")

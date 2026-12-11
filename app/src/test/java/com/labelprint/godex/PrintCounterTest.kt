package com.labelprint.godex

import org.junit.Assert.assertEquals
import org.junit.Test

class PrintCounterTest {

    /**
     * 가짜 프린터. 한 장을 받으면 printMs 동안 "50"(인쇄 중)을 돌려주고 끝나면 "00".
     * failAt번째 장(1부터)을 찍는 도중 errorCode로 멈춘다. readyError면 처음부터 그 코드.
     */
    private class FakePrinter(
        val printMs: Long = 2000,
        val failAt: Int = -1,
        val errorCode: String = "02",
        var readyError: String = "",
        val showBusy: Boolean = true,
        val silentAfterSend: Int = -1,
        val failSendAt: Int = -1,
    ) : PrinterIo {
        var clock = 0L
        var sent = 0
        var finished = 0
        private var busyUntil = -1L
        var error = ""

        override fun send(data: ByteArray) {
            if (sent + 1 == failSendAt) throw java.net.ConnectException("connect timed out")
            sent++
            busyUntil = clock + printMs
        }

        override fun status(): String {
            if (silentAfterSend in 1..sent) return ""
            if (readyError.isNotEmpty()) return readyError
            if (error.isNotEmpty()) return error
            if (busyUntil >= 0) {
                if (sent == failAt && clock >= busyUntil / 2) { error = errorCode; return error }
                if (clock < busyUntil) return if (showBusy) "50" else "00"
                finished = sent; busyUntil = -1
            }
            return "00"
        }

        override fun sleep(ms: Long) { clock += ms }
        override fun now(): Long = clock
    }

    private val job = byteArrayOf(1)

    @Test
    fun printsAllAndCountsEach() {
        val p = FakePrinter()
        val progress = ArrayList<Int>()
        val r = PrintCounter(p, labelMs = 2000).run(job, 5) { progress += it }
        assertEquals(PrintCounter.Result(5, 0, PrintCounter.Stop.DONE, ""), r)
        assertEquals(listOf(1, 2, 3, 4, 5), progress)
        assertEquals(5, p.sent)
    }

    @Test
    fun errorWhilePrintingThirdLeavesTwoConfirmedOneUncertain() {
        val p = FakePrinter(failAt = 3, errorCode = "02")
        val r = PrintCounter(p, labelMs = 2000).run(job, 10)
        assertEquals(PrintCounter.Result(2, 1, PrintCounter.Stop.ERROR, "02"), r)
        assertEquals(3, p.sent) // 오류 뒤에는 더 보내지 않는다
    }

    @Test
    fun errorBeforeSendingIsNotUncertain() {
        val p = FakePrinter(readyError = "04")
        val r = PrintCounter(p, labelMs = 2000).run(job, 3)
        assertEquals(PrintCounter.Result(0, 0, PrintCounter.Stop.NOT_READY, "04"), r)
        assertEquals(0, p.sent)
    }

    @Test
    fun userStopFinishesCurrentLabelFirst() {
        val p = FakePrinter()
        var stop = false
        val r = PrintCounter(p, labelMs = 2000).run(job, 10, { stop }) { if (it == 4) stop = true }
        assertEquals(PrintCounter.Result(4, 0, PrintCounter.Stop.USER, ""), r)
        assertEquals(4, p.sent)
    }

    @Test
    fun readyRightAfterSendIsNotTrustedUntilLabelTime() {
        // 인쇄 중(50)을 보여 주지 않는 프린터: 보낸 직후의 00은 믿지 않고 한 장 시간의 80%가 지나야 인정한다.
        val p = FakePrinter(printMs = 3000, showBusy = false)
        val r = PrintCounter(p, labelMs = 3000).run(job, 2)
        assertEquals(PrintCounter.Stop.DONE, r.stop)
        assertEquals(2, r.printed)
        assertEquals(true, p.clock >= 2 * 3000 * 8 / 10)
    }

    @Test
    fun lostConnectionAfterSendMakesThatLabelUncertain() {
        val p = FakePrinter(silentAfterSend = 2)
        val r = PrintCounter(p, labelMs = 2000).run(job, 5)
        assertEquals(PrintCounter.Result(1, 1, PrintCounter.Stop.NO_REPLY, ""), r)
    }

    @Test
    fun sendFailureIsNotUncertain() {
        val p = FakePrinter(failSendAt = 3)
        val r = PrintCounter(p, labelMs = 2000).run(job, 5)
        assertEquals(2, r.printed)
        assertEquals(0, r.uncertain)
        assertEquals(PrintCounter.Stop.SEND_FAILED, r.stop)
    }

    @Test
    fun resumingAfterFixContinuesCount() {
        val p = FakePrinter(readyError = "01")
        val counter = PrintCounter(p, labelMs = 2000)
        assertEquals(0, counter.run(job, 3).printed)
        p.readyError = "" // 용지를 채움
        assertEquals(PrintCounter.Result(3, 0, PrintCounter.Stop.DONE, ""), counter.run(job, 3))
    }

    @Test
    fun labelTimeFromLengthAndSpeed() {
        // (143 + 3) mm ÷ (2 inch/s × 25.4) ≈ 2.87 s
        val t = LabelTemplate(id = "x", name = "x", imagePath = "", lengthMm = 143f, gapMm = 3f)
        assertEquals(2874L, PrintCounter.labelMs(t, PrinterSettings(speed = 2)))
    }

    @Test
    fun messagesNameTheUncertainLabel() {
        val r = PrintCounter.Result(2, 1, PrintCounter.Stop.ERROR, "04")
        val m = countedMessage(r, before = 5, requested = 20, ip = "1.2.3.4")
        assertEquals(true, m.contains("8번째"))
        assertEquals(true, m.contains("7장"))
    }

    @Test
    fun logCountShowsRequestedWhenShort() {
        val e = PrintLog(0, "a", "a", "", "", "", count = 7, requested = 10, verified = true)
        assertEquals("7장 찍음 (요청 10장)", logCount(e))
        assertEquals("3장 보냄", logCount(e.copy(count = 3, verified = false)))
    }
}

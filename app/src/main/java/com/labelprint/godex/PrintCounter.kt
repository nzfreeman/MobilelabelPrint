package com.labelprint.godex

/** 프린터와 주고받기. 테스트에서는 가짜 프린터로 바꾼다. */
interface PrinterIo {
    fun send(data: ByteArray)

    /** ~S,CHECK 응답(예: "00"). 연결이 안 되면 빈 글자. */
    fun status(): String
    fun sleep(ms: Long)
    fun now(): Long
}

/**
 * 한 장짜리 인쇄 작업을 한 장씩 보내고, 프린터가 그 장을 다 찍고 준비 상태(00)로 돌아온 것을 확인한 뒤
 * 다음 장을 보낸다. 그래서 중간에 멈추거나 오류가 나도 "확실히 찍힌 장수"를 정확히 셀 수 있다.
 *
 * 오류가 그 장을 찍는 도중에 났으면 그 한 장은 찍혔는지 앱이 알 수 없으므로 uncertain으로 따로 알려 준다
 * (사람이 라벨을 보고 정한다). 프린터 쪽 장수 세는 명령에 기대지 않으므로 펌웨어와 상관없이 동작한다.
 *
 * @param labelMs 라벨 한 장을 찍는 데 걸린다고 보는 시간. 프린터가 "인쇄 중"을 보여 주지 않고 바로 00을
 *   돌려주는 경우에도, 이 시간의 80%가 지나기 전에는 다 찍었다고 보지 않는다.
 */
class PrintCounter(
    private val io: PrinterIo,
    private val labelMs: Long,
    private val pollMs: Long = 500,
) {
    enum class Stop {
        /** 모두 찍음. */
        DONE,

        /** 사용자가 멈춤을 눌러 다음 장을 보내지 않음. */
        USER,

        /** 보내기 전에 프린터가 오류 상태였음. 아직 보내지 않은 장이라 불확실한 장 없음. */
        NOT_READY,

        /** 보낸 장을 찍는 도중(또는 직후) 오류. 그 장은 불확실. */
        ERROR,

        /** 보낸 뒤 프린터가 응답하지 않거나 너무 오래 걸림. 그 장은 불확실. */
        NO_REPLY,

        /** 프린터에 연결하지 못해 그 장을 보내지 못함. 불확실한 장 없음. */
        SEND_FAILED,
    }

    /**
     * @param printed 확실히 찍힌 장수.
     * @param uncertain 찍혔는지 모르는 장수(0 또는 1).
     * @param code 멈춘 이유가 된 상태 코드(없으면 빈 글자).
     */
    data class Result(val printed: Int, val uncertain: Int, val stop: Stop, val code: String)

    /** 한 장이 끝나기를 기다리는 최대 시간. 용지를 찾느라 오래 걸리는 경우를 넉넉히 둔다. */
    private val labelTimeoutMs = labelMs * 4 + 15_000

    /** 보내기 전 프린터가 이전 일을 끝내기를 기다리는 최대 시간. */
    private val readyTimeoutMs = labelMs * 2 + 20_000

    /**
     * @param job 한 장(^P1)짜리 인쇄 작업.
     * @param count 찍을 장수.
     * @param stopRequested true가 되면 지금 장을 마친 뒤 멈춘다.
     * @param onProgress 한 장이 확인될 때마다 지금까지 찍힌 장수.
     */
    fun run(job: ByteArray, count: Int, stopRequested: () -> Boolean = { false }, onProgress: (Int) -> Unit = {}): Result {
        var printed = 0
        while (printed < count) {
            if (stopRequested()) return Result(printed, 0, Stop.USER, "")
            val ready = waitReady()
            if (ready != READY) {
                return Result(printed, 0, if (ready.isBlank()) Stop.NO_REPLY else Stop.NOT_READY, ready)
            }
            try {
                io.send(job)
            } catch (e: Exception) {
                return Result(printed, 0, Stop.SEND_FAILED, e.message ?: "")
            }
            val sentAt = io.now()
            val done = waitPrinted(sentAt)
            if (done != READY) {
                return Result(printed, 1, if (done.isBlank()) Stop.NO_REPLY else Stop.ERROR, done)
            }
            printed++
            onProgress(printed)
        }
        return Result(printed, 0, Stop.DONE, "")
    }

    private fun status(): String = try { io.status().trim().take(2) } catch (e: Exception) { "" }

    /** 프린터가 준비(00)되면 "00", 오류면 그 코드, 응답이 없거나 너무 오래 바쁘면 빈 글자. */
    private fun waitReady(): String {
        val start = io.now()
        var silent = 0
        while (true) {
            val st = status()
            when {
                st == READY -> return READY
                st.isEmpty() -> if (++silent >= MAX_SILENT) return ""
                !Ezpl.isBusy(st) -> return st
            }
            if (io.now() - start > readyTimeoutMs) return ""
            io.sleep(pollMs)
        }
    }

    /**
     * 보낸 한 장을 다 찍었는지 기다린다. "00"이면 다 찍음, 오류 코드면 그 코드, 응답 없음·시간 초과면 빈 글자.
     * 보낸 직후에는 프린터가 아직 데이터를 읽기 전이라 00이 나올 수 있으므로, "인쇄 중(50)·처리 중(60)"을
     * 한 번이라도 봤거나 한 장 찍을 만한 시간이 지난 뒤의 00만 인정한다.
     */
    private fun waitPrinted(sentAt: Long): String {
        var sawBusy = false
        var silent = 0
        while (true) {
            io.sleep(pollMs)
            val st = status()
            val elapsed = io.now() - sentAt
            when {
                st.isEmpty() -> if (++silent >= MAX_SILENT) return ""
                Ezpl.isBusy(st) -> { sawBusy = true; silent = 0 }
                st == READY -> if (sawBusy || elapsed >= labelMs * 8 / 10) return READY
                else -> return st
            }
            if (elapsed > labelTimeoutMs) return ""
        }
    }

    companion object {
        private const val READY = "00"

        /** 연속으로 이만큼 응답이 없으면 연결이 끊긴 것으로 본다. */
        private const val MAX_SILENT = 6

        /** 라벨 한 장(길이+간격)을 찍는 데 걸리는 시간(ms). 속도는 inch/s. */
        fun labelMs(t: LabelTemplate, s: PrinterSettings): Long =
            ((t.lengthMm + t.gapMm) / (s.speed.coerceIn(2, 7) * 25.4f) * 1000f).toLong().coerceAtLeast(300)
    }
}

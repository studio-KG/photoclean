package com.photoclean.app.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

/** 프로토타입(index.html)의 표기 규칙과 동일한 숫자·날짜 포맷터. */
object Formatters {
    private const val KB = 1024L
    private const val MB = 1024L * 1024L
    private const val GB = 1024L * 1024L * 1024L

    fun bytes(b: Long): String {
        if (b >= GB) return String.format(Locale.US, "%.2fGB", b.toDouble() / GB)
        if (b >= MB) return String.format(Locale.US, "%.1fMB", b.toDouble() / MB)
        if (b <= 0L) return "0MB"
        return "${maxOf(1L, (b.toDouble() / KB).roundToLong())}KB"
    }

    /** 큰 숫자 표시용: ("1.99", "GB") 처럼 값과 단위를 분리한다. */
    fun bytesSplit(b: Long): Pair<String, String> = when {
        b >= GB -> String.format(Locale.US, "%.2f", b.toDouble() / GB) to "GB"
        b >= MB -> String.format(Locale.US, "%.1f", b.toDouble() / MB) to "MB"
        b <= 0L -> "0" to "MB"
        else -> maxOf(1L, (b.toDouble() / KB).roundToLong()).toString() to "KB"
    }

    fun count(n: Int, unit: String = "장"): String = String.format(Locale.KOREA, "%,d%s", n, unit)

    /** "8월 14일 오후 7:30" / 다른 해면 "2025. 8월 14일 오전 9:05" */
    fun date(ms: Long): String {
        if (ms <= 0L) return "촬영일 정보 없음"
        val d = Date(ms)
        val cal = Calendar.getInstance().apply { time = d }
        val now = Calendar.getInstance()
        val sameYear = cal.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val ampm = if (hour24 < 12) "오전" else "오후"
        var hour12 = hour24 % 12
        if (hour12 == 0) hour12 = 12
        val minute = String.format(Locale.US, "%02d", cal.get(Calendar.MINUTE))
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val prefix = if (sameYear) "" else "${cal.get(Calendar.YEAR)}. "
        return "${prefix}${month}월 ${day}일 $ampm $hour12:$minute"
    }

    fun stamp(ms: Long): String =
        SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(if (ms > 0L) ms else System.currentTimeMillis()))

    /** "1:23" / "1:02:03" */
    fun duration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
}

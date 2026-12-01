package com.thsvkd.commute

import java.time.DayOfWeek
import java.time.LocalDateTime

/** 평일 이 시간대에 집을 나선 것만 출근으로 본다. 저녁 외출이나 주말 외출은 보내지 않는다. */
const val COMMUTE_FROM_MINUTES = 6 * 60
const val COMMUTE_UNTIL_MINUTES = 11 * 60

private fun minuteOfDay(t: LocalDateTime) = t.hour * 60 + t.minute

// shortcut: 공휴일은 모른다. 평일 공휴일 아침에 외출하면 메시지가 간다. 거슬리면 공휴일 목록을 넣는다.
fun isCommute(t: LocalDateTime): Boolean =
    t.dayOfWeek != DayOfWeek.SATURDAY && t.dayOfWeek != DayOfWeek.SUNDAY &&
        minuteOfDay(t) in COMMUTE_FROM_MINUTES until COMMUTE_UNTIL_MINUTES

/** 마감 분까지는 초와 상관없이 성공이다. 마감이 8:45면 8:45:59는 성공, 8:46:00은 실패다. */
fun onTime(t: LocalDateTime, deadlineMinutes: Int): Boolean = minuteOfDay(t) <= deadlineMinutes

fun hhmm(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

/** "8:45", "08:45" 모두 받는다. 형식이 틀리면 null. */
fun parseHhmm(text: String): Int? {
    val (h, m) = text.trim().split(":").takeIf { it.size == 2 } ?: return null
    val hour = h.toIntOrNull()?.takeIf { it in 0..23 } ?: return null
    val minute = m.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    return hour * 60 + minute
}

fun commuteText(left: LocalDateTime, deadlineMinutes: Int): String {
    val verdict = if (onTime(left, deadlineMinutes)) "성공" else "실패"
    val at = "%02d:%02d:%02d".format(left.hour, left.minute, left.second)
    return "출근 인증 $verdict: $at 집 출발 (마감 ${hhmm(deadlineMinutes)})"
}

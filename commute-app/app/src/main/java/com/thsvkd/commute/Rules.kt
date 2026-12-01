package com.thsvkd.commute

import java.time.DayOfWeek
import java.time.LocalDateTime

/** 평일 이 시간대의 진입만 출근으로 본다. 퇴근길이나 주말 방문은 보내지 않는다. */
const val COMMUTE_FROM_MINUTES = 6 * 60
const val COMMUTE_UNTIL_MINUTES = 11 * 60

private fun minuteOfDay(t: LocalDateTime) = t.hour * 60 + t.minute

// shortcut: 공휴일은 모른다. 공휴일에 회사 근처를 지나면 메시지가 간다. 거슬리면 공휴일 목록을 넣는다.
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

fun commuteText(arrival: LocalDateTime, deadlineMinutes: Int): String {
    val verdict = if (onTime(arrival, deadlineMinutes)) "성공" else "실패"
    val at = "%02d:%02d:%02d".format(arrival.hour, arrival.minute, arrival.second)
    return "출근 인증 $verdict $at (마감 ${hhmm(deadlineMinutes)})"
}

package com.thsvkd.commute

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RulesTest {

    private val deadline = 8 * 60 + 45
    // 2026-12-01은 화요일이다.
    private fun tue(h: Int, m: Int, s: Int = 0) = LocalDateTime.of(2026, 12, 1, h, m, s)

    @Test
    fun deadlineMinuteIsInclusiveUpTo59Seconds() {
        assertTrue(onTime(tue(8, 45, 59), deadline))
        assertFalse(onTime(tue(8, 46, 0), deadline))
    }

    @Test
    fun onlyWeekdayMorningsCount() {
        assertTrue(isCommute(tue(6, 0)))
        assertTrue(isCommute(tue(10, 59)))
        assertFalse(isCommute(tue(5, 59)))
        assertFalse(isCommute(tue(11, 0)))
        assertFalse(isCommute(tue(18, 30)))
        assertFalse(isCommute(LocalDateTime.of(2026, 12, 5, 8, 0))) // 토요일
        assertFalse(isCommute(LocalDateTime.of(2026, 12, 6, 8, 0))) // 일요일
    }

    @Test
    fun textCarriesVerdictTimeAndDeadline() {
        assertEquals("출근 인증 성공: 08:43:07 집 출발 (마감 08:45)", commuteText(tue(8, 43, 7), deadline))
        assertEquals("출근 인증 실패: 08:46:00 집 출발 (마감 08:45)", commuteText(tue(8, 46, 0), deadline))
    }

    @Test
    fun parsesDeadline() {
        assertEquals(deadline, parseHhmm("8:45"))
        assertEquals(deadline, parseHhmm(" 08:45 "))
        assertNull(parseHhmm("8시45분"))
        assertNull(parseHhmm("24:00"))
    }
}

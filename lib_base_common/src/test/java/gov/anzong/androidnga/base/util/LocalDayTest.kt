package gov.anzong.androidnga.base.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 「每天首次打开」这类节流全靠这里判天，锁住三个边界：
 * 同一天的零点与末尾算同一天；跨零点算不同天；没有记录（0 / 负数）一律按不同天。
 */
class LocalDayTest {

    private fun millisOf(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return LocalDateTime.of(year, month, day, hour, minute)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
    }

    @Test
    fun sameLocalDayIsSameDay() {
        assertTrue(LocalDay.isSameDay(
                millisOf(2026, 12, 6, 0, 0),
                millisOf(2026, 12, 6, 23, 59)))
    }

    @Test
    fun crossingMidnightIsNotSameDay() {
        assertFalse(LocalDay.isSameDay(
                millisOf(2026, 12, 6, 23, 59),
                millisOf(2026, 12, 7, 0, 0)))
    }

    @Test
    fun monthBoundaryIsNotSameDay() {
        assertFalse(LocalDay.isSameDay(
                millisOf(2026, 12, 31, 23, 0),
                millisOf(2027, 1, 1, 1, 0)))
    }

    @Test
    fun invalidTimestampCountsAsDifferentDay() {
        val now = millisOf(2026, 12, 6, 12, 0)
        assertFalse(LocalDay.isSameDay(0L, now))
        assertFalse(LocalDay.isSameDay(now, 0L))
        assertFalse(LocalDay.isSameDay(-1L, now))
    }
}

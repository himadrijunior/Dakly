package cfd.invokeil.mail.core.common

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Time grouping for inbox rows ("This evening", "Yesterday", dates). */
class TimeFormatTest {

    private val zone: ZoneId = ZoneId.systemDefault()

    private fun at(date: LocalDate, time: LocalTime): Long =
        LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()

    private val today: LocalDate = LocalDate.now(zone)
    private val now: Long = at(today, LocalTime.NOON)

    @Test fun `today renders as clock time`() {
        val t = at(today, LocalTime.of(18, 11))
        assertEquals("6:11 PM", TimeFormat.rowTime(t, now))
    }

    @Test fun `yesterday label`() {
        val t = at(today.minusDays(1), LocalTime.of(9, 0))
        assertEquals("Yesterday", TimeFormat.rowTime(t, now))
    }

    @Test fun `within the week renders weekday`() {
        val t = at(today.minusDays(3), LocalTime.of(9, 0))
        val expected = t.let {
            java.time.format.DateTimeFormatter.ofPattern("EEEE", java.util.Locale.ENGLISH)
                .format(Instant.ofEpochMilli(it).atZone(zone).toLocalDate())
        }
        assertEquals(expected, TimeFormat.rowTime(t, now))
    }

    @Test fun `older renders month day`() {
        val t = at(today.minusDays(30), LocalTime.of(9, 0))
        val expected = t.let {
            java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH)
                .format(Instant.ofEpochMilli(it).atZone(zone).toLocalDate())
        }
        assertEquals(expected, TimeFormat.rowTime(t, now))
    }

    @Test fun `group label by daypart`() {
        val evening = at(today, LocalTime.of(20, 0))
        assertEquals("This evening", TimeFormat.groupLabel(evening, now))
        val afternoon = at(today, LocalTime.of(14, 0))
        assertEquals("This afternoon", TimeFormat.groupLabel(afternoon, now))
        val morning = at(today, LocalTime.of(8, 0))
        assertEquals("This morning", TimeFormat.groupLabel(morning, now))
        val yesterday = at(today.minusDays(1), LocalTime.of(8, 0))
        assertEquals("Yesterday", TimeFormat.groupLabel(yesterday, now))
    }
}

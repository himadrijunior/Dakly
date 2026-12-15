package cfd.invokeil.mail.core.common

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeFormat {
    private val zone: ZoneId = ZoneId.systemDefault()

    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val weekdayFmt = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
    private val monthDayFmt = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

    /** Row time: "6:11 PM" today, "Yesterday", weekday within 6 days, else "Dec 11". */
    fun rowTime(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        val t = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val n = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            t == n -> timeFmt.format(Instant.ofEpochMilli(epochMillis).atZone(zone))
            t == n.minusDays(1) -> "Yesterday"
            t.isAfter(n.minusDays(6)) -> weekdayFmt.format(t)
            else -> monthDayFmt.format(t)
        }
    }

    /** Time-group labels: This evening / This afternoon / This morning / Yesterday / weekday / date. */
    fun groupLabel(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        val zt = Instant.ofEpochMilli(epochMillis).atZone(zone)
        val t = zt.toLocalDate()
        val n = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            t == n -> {
                val hour = zt.hour
                when {
                    hour >= 18 -> "This evening"
                    hour >= 12 -> "This afternoon"
                    else -> "This morning"
                }
            }
            t == n.minusDays(1) -> "Yesterday"
            t.isAfter(n.minusDays(6)) -> weekdayFmt.format(t)
            else -> monthDayFmt.format(t)
        }
    }

    fun fullDate(epochMillis: Long): String =
        DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy 'at' h:mm a", Locale.ENGLISH)
            .format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    fun localDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    fun daysAgo(epochMillis: Long, now: Long = System.currentTimeMillis()): Int =
        java.time.temporal.ChronoUnit.DAYS.between(
            Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate(),
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        ).toInt()
}

package xyz.pearos.apps

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TimeTest {
    private val ny = ZoneId.of("America/New_York")
    private fun t(s: String) = ZonedDateTime.of(java.time.LocalDateTime.parse(s), ny).toInstant().toEpochMilli()
    @Test fun alarms() { // 2026-12-16 is a Wednesday
        assertEquals(t("2026-12-16T07:00"), Clock.next(7, 0, 0, t("2026-12-16T06:59"), ny))
        assertEquals(t("2026-12-17T07:00"), Clock.next(7, 0, 0, t("2026-12-16T07:00"), ny))
        assertEquals(t("2026-12-21T07:00"), Clock.next(7, 0, 1, t("2026-12-16T06:00"), ny))
        assertEquals(t("2026-12-23T07:00"), Clock.next(7, 0, 4, t("2026-12-16T08:00"), ny))
        assertEquals(t("2026-03-08T07:00"), Clock.next(7, 0, 0, t("2026-03-07T08:00"), ny)) // summer time starts
        assertEquals(t("2026-03-08T03:30"), Clock.next(2, 30, 0, t("2026-03-07T08:00"), ny)) // 2:30 does not exist
    }
    @Test fun repeats() {
        assertEquals(t("2026-12-17T09:00"), Reminders.nextDue(t("2026-12-10T09:00"), 1, t("2026-12-16T12:00"), ny))
        assertEquals(t("2026-03-31T09:00"), Reminders.nextDue(t("2026-01-31T09:00"), 3, t("2026-03-01T00:00"), ny))
    }
}

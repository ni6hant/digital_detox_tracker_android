package org.digitaldetox.domain

import org.digitaldetox.domain.time.DurationCalculator
import org.digitaldetox.domain.time.DurationParts
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** SRS §4 test vectors (FR-016). */
class DurationCalculatorTest {

    private fun parts(start: String, now: String, zone: String) =
        DurationCalculator.between(Instant.parse(start), Instant.parse(now), ZoneId.of(zone))

    @Test
    fun `vector 1 - Jan 31 to Feb 28 is 1 month`() {
        assertEquals(DurationParts(months = 1), parts("2026-01-31T12:00:00Z", "2026-02-28T12:00:00Z", "UTC"))
    }

    @Test
    fun `vector 2 - Jan 31 to Mar 1 is 1 month 1 day`() {
        assertEquals(DurationParts(months = 1, days = 1), parts("2026-01-31T12:00:00Z", "2026-03-01T12:00:00Z", "UTC"))
    }

    @Test
    fun `vector 3 - leap day to next Feb 28 is 1 year`() {
        assertEquals(DurationParts(years = 1), parts("2024-02-29T12:00:00Z", "2025-02-28T12:00:00Z", "UTC"))
    }

    @Test
    fun `vector 4 - Mar 31 to Apr 30 is 1 month`() {
        assertEquals(DurationParts(months = 1), parts("2026-03-31T09:00:00Z", "2026-04-30T09:00:00Z", "UTC"))
    }

    @Test
    fun `vector 5 - DST spring forward is 1 day`() {
        assertEquals(
            DurationParts(days = 1),
            parts("2026-03-07T17:00:00Z", "2026-03-08T16:00:00Z", "America/New_York"),
        )
    }

    @Test
    fun `vector 6 - mixed units`() {
        assertEquals(
            DurationParts(years = 1, months = 2, days = 3, hours = 5, minutes = 6),
            parts("2025-01-01T00:00:00Z", "2026-03-04T05:06:59Z", "UTC"),
        )
    }

    @Test
    fun `DST fall back day counts as one calendar day`() {
        // 2026-11-01 02:00 EDT -> 2026-11-01 01:00 EST is the overlap; one wall day later is 25 hours.
        assertEquals(
            DurationParts(days = 1),
            parts("2026-10-31T16:00:00Z", "2026-11-01T17:00:00Z", "America/New_York"),
        )
    }

    @Test
    fun `clock moved backwards is never negative`() {
        val p = parts("2026-05-01T12:00:00Z", "2026-04-30T12:00:00Z", "UTC")
        assertEquals(DurationParts(), p)
        assertEquals("Just started", DurationCalculator.format(p))
    }

    @Test
    fun `under one minute is just started`() {
        val p = parts("2026-05-01T12:00:00Z", "2026-05-01T12:00:59Z", "UTC")
        assertEquals(DurationParts(), p)
        assertEquals("Just started", DurationCalculator.format(p))
    }

    @Test
    fun `format omits zero units and pluralises`() {
        assertEquals("Just started", DurationCalculator.format(DurationParts()))
        assertEquals("1 minute", DurationCalculator.format(DurationParts(minutes = 1)))
        assertEquals("2 hours, 1 minute", DurationCalculator.format(DurationParts(hours = 2, minutes = 1)))
        assertEquals(
            "1 year, 2 months, 3 days, 5 hours, 6 minutes",
            DurationCalculator.format(DurationParts(1, 2, 3, 5, 6)),
        )
        assertEquals("2 years, 2 months", DurationCalculator.format(DurationParts(years = 2, months = 2)))
    }

    @Test
    fun `widget format omits minutes and shows less than an hour under one hour`() {
        assertEquals("Less than an hour", DurationCalculator.formatWidget(DurationParts(minutes = 45)))
        assertEquals("Less than an hour", DurationCalculator.formatWidget(DurationParts()))
        assertEquals("3 hours", DurationCalculator.formatWidget(DurationParts(hours = 3, minutes = 40)))
        assertEquals("2 months, 1 day, 5 hours", DurationCalculator.formatWidget(DurationParts(months = 2, days = 1, hours = 5)))
        assertEquals("1 year", DurationCalculator.formatWidget(DurationParts(years = 1, minutes = 7)))
    }

    @Test
    fun `month clamp across year boundary`() {
        assertEquals(
            DurationParts(years = 1, months = 1),
            parts("2025-12-31T12:00:00Z", "2027-01-31T12:00:00Z", "UTC"),
        )
    }

    @Test
    fun `zone with half hour offset works`() {
        assertEquals(
            DurationParts(days = 1, hours = 2),
            parts("2026-01-01T00:00:00Z", "2026-01-02T02:00:00Z", "Asia/Kolkata"),
        )
    }
}

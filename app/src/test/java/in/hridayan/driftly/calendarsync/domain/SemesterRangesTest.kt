package `in`.hridayan.driftly.calendarsync.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SemesterRangesTest {

    private val spring = SemesterRange(LocalDate.of(2027, 1, 11), LocalDate.of(2027, 5, 7))

    @Test
    fun encodeDecodeRoundTrips() {
        assertEquals(spring, SemesterRanges.decode(SemesterRanges.encode(spring)))
        assertEquals("", SemesterRanges.encode(null))
    }

    @Test
    fun decodeRejectsBlankCorruptAndInvalid() {
        assertNull(SemesterRanges.decode(""))
        assertNull(SemesterRanges.decode("2027-01-11"))
        assertNull(SemesterRanges.decode("2027-13-01/2027-05-07"))
        assertNull(SemesterRanges.decode("2027-05-07/2027-01-11"))
        assertNull(SemesterRanges.decode("2027-01-01/2028-12-31"))
    }

    @Test
    fun validity() {
        assertTrue(SemesterRanges.isValid(SemesterRange(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 1))))
        assertFalse(SemesterRanges.isValid(SemesterRange(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 1))))
        val start = LocalDate.of(2027, 1, 1)
        assertTrue(SemesterRanges.isValid(SemesterRange(start, start.plusDays(SemesterRanges.MAX_DAYS - 1))))
        assertFalse(SemesterRanges.isValid(SemesterRange(start, start.plusDays(SemesterRanges.MAX_DAYS))))
    }

    @Test
    fun windowIncludesTheWholeLastDay() {
        val zone = ZoneId.of("America/New_York")
        val window = SemesterRanges.window(spring, zone)
        assertEquals(
            LocalDateTime.of(2027, 1, 11, 0, 0).atZone(zone).toInstant().toEpochMilli(),
            window.startMillis
        )
        assertEquals(
            LocalDateTime.of(2027, 5, 8, 0, 0).atZone(zone).toInstant().toEpochMilli(),
            window.endMillis
        )
    }
}

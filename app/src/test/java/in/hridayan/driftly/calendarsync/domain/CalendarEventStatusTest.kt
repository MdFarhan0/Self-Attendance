package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarEventStatusTest {

    @Test
    fun fromProviderValue_mapsCalendarContractConstants() {
        // CalendarContract.Events.STATUS_TENTATIVE / CONFIRMED / CANCELED
        assertEquals(CalendarEventStatus.TENTATIVE, CalendarEventStatus.fromProviderValue(0))
        assertEquals(CalendarEventStatus.CONFIRMED, CalendarEventStatus.fromProviderValue(1))
        assertEquals(CalendarEventStatus.CANCELLED, CalendarEventStatus.fromProviderValue(2))
        assertEquals(CalendarEventStatus.UNKNOWN, CalendarEventStatus.fromProviderValue(null))
        assertEquals(CalendarEventStatus.UNKNOWN, CalendarEventStatus.fromProviderValue(7))
    }
}

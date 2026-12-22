package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarSelectionTest {

    private fun calendar(id: Long, key: String, synced: Boolean = true) = DeviceCalendar(
        id = id,
        stableKey = key,
        displayName = "Calendar $id",
        accountName = "student@example.com",
        accountType = "com.google",
        color = null,
        isSyncedToDevice = synced,
        isVisible = true
    )

    @Test
    fun stableKey_prefersSyncIdOverNameAndRowId() {
        val a = CalendarSelection.stableKey("com.google", "a@example.com", "sem1@group", "Semester", 5)
        val b = CalendarSelection.stableKey("com.google", "a@example.com", "sem1@group", "Renamed", 99)
        assertEquals("Row id and internal name changes must not change identity", a, b)
    }

    @Test
    fun stableKey_fallsBackToNameThenRowId() {
        val byName1 = CalendarSelection.stableKey("LOCAL", "Phone", null, "Classes", 1)
        val byName2 = CalendarSelection.stableKey("LOCAL", "Phone", "", "Classes", 2)
        assertEquals(byName1, byName2)

        val byId1 = CalendarSelection.stableKey("LOCAL", "Phone", null, null, 1)
        val byId2 = CalendarSelection.stableKey("LOCAL", "Phone", null, null, 2)
        assertNotEquals(byId1, byId2)
    }

    @Test
    fun stableKey_differsAcrossAccounts() {
        val personal = CalendarSelection.stableKey("com.google", "me@example.com", "primary", null, 1)
        val school = CalendarSelection.stableKey("com.google", "me@school.edu", "primary", null, 1)
        assertNotEquals(personal, school)
    }

    @Test
    fun encodeDecode_roundTrips() {
        val keys = setOf("a\u001Fb\u001Fsync:x", "key with \"quotes\" and , commas")
        assertEquals(keys, CalendarSelection.decode(CalendarSelection.encode(keys)))
    }

    @Test
    fun decode_toleratesBlankAndCorruptInput() {
        assertTrue(CalendarSelection.decode("").isEmpty())
        assertTrue(CalendarSelection.decode("not json").isEmpty())
        assertEquals("", CalendarSelection.encode(emptySet()))
    }

    @Test
    fun resolveIds_mapsKeysToCurrentRowIds() {
        val calendars = listOf(calendar(10, "k1"), calendar(11, "k2"), calendar(12, "k3"))
        assertEquals(setOf(10L, 12L), CalendarSelection.resolveIds(calendars, setOf("k1", "k3")))
    }

    @Test
    fun resolveIds_followsRowIdChangesAfterResync() {
        val before = listOf(calendar(10, "k1"))
        val after = listOf(calendar(42, "k1"))
        assertEquals(setOf(10L), CalendarSelection.resolveIds(before, setOf("k1")))
        assertEquals(setOf(42L), CalendarSelection.resolveIds(after, setOf("k1")))
    }

    @Test
    fun resolveSyncableIds_leavesOutCalendarsNotSyncedToTheDevice() {
        val calendars = listOf(calendar(10, "k1"), calendar(11, "k2", synced = false), calendar(12, "k3"))
        assertEquals(setOf(10L), CalendarSelection.resolveSyncableIds(calendars, setOf("k1", "k2")))
        // The preview still lists it, so the user can see why it isn't used.
        assertEquals(setOf(10L, 11L), CalendarSelection.resolveIds(calendars, setOf("k1", "k2")))
    }

    @Test
    fun resolveSyncableIds_withNothingSelectedReadsNoCalendars() {
        val calendars = listOf(calendar(10, "k1"), calendar(11, "k2"))
        assertTrue(CalendarSelection.resolveSyncableIds(calendars, emptySet()).isEmpty())
        assertTrue(CalendarSelection.decode("").isEmpty())
    }

    @Test
    fun missingKeys_reportsRemovedCalendarsWithoutDroppingThem() {
        val calendars = listOf(calendar(10, "k1"))
        assertEquals(setOf("gone"), CalendarSelection.missingKeys(calendars, setOf("k1", "gone")))
        assertTrue(CalendarSelection.resolveIds(emptyList(), setOf("k1")).isEmpty())
    }
}

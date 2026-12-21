package `in`.hridayan.driftly.settings.domain.model

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSeriesLinkEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupDataCompatibilityTest {

    // Same configuration as SettingsModule.provideJson().
    private val json = Json {
        prettyPrint = true
        isLenient = true
        ignoreUnknownKeys = true
    }

    @Test
    fun backupWithoutCalendarLinksStillDecodes() {
        val old = """{"subjects":[{"id":3,"subject":"Fake Subject"}],"backupTime":"20-12-2026 10:00"}"""

        val data = json.decodeFromString(BackupData.serializer(), old)

        assertEquals("Fake Subject", data.subjects!!.single().subject)
        assertNull(data.calendarLinks)
    }

    @Test
    fun calendarLinksRoundTrip() {
        val links = listOf(
            CalendarSeriesLinkEntity("cal\u001Euid:fake-1", "MATH 101", subjectId = 3),
            CalendarSeriesLinkEntity("cal\u001Euid:fake-2", "Office hours", excluded = true)
        )
        val encoded = json.encodeToString(
            BackupData.serializer(),
            BackupData(backupTime = "20-12-2026 10:00", calendarLinks = links)
        )

        assertEquals(links, json.decodeFromString(BackupData.serializer(), encoded).calendarLinks)
    }
}

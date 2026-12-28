package `in`.hridayan.driftly.calendarsync.work

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSyncDao
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.calendarsync.reminders.CalendarSessionAlarmScheduler
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository

/** For workers and receivers, which the app creates without Hilt injection. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface CalendarSyncEntryPoint {
    fun coordinator(): CalendarSyncCoordinator
    fun alarmScheduler(): CalendarSessionAlarmScheduler
    fun calendarSyncDao(): CalendarSyncDao
    fun calendarSyncRepository(): CalendarSyncRepository
    fun subjectRepository(): SubjectRepository
    fun settingsRepository(): SettingsRepository
}

package `in`.hridayan.driftly.core.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import `in`.hridayan.driftly.calendarsync.data.CalendarSyncRepositoryImpl
import `in`.hridayan.driftly.calendarsync.data.DeviceCalendarRepositoryImpl
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
import `in`.hridayan.driftly.core.data.repository.AttendanceRepositoryImpl
import `in`.hridayan.driftly.core.data.repository.ClassScheduleRepositoryImpl
import `in`.hridayan.driftly.core.data.repository.SubjectRepositoryImpl
import `in`.hridayan.driftly.core.domain.repository.AttendanceRepository
import `in`.hridayan.driftly.core.domain.repository.ClassScheduleRepository
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.settings.data.local.repository.BackupAndRestoreRepositoryImpl
import `in`.hridayan.driftly.settings.domain.repository.BackupAndRestoreRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindSubjectRepository(
        subjectRepositoryImpl: SubjectRepositoryImpl
    ): SubjectRepository

    @Binds
    @Singleton
    abstract fun bindAttendanceRepository(
        attendanceRepositoryImpl: AttendanceRepositoryImpl
    ): AttendanceRepository

    @Binds
    @Singleton
    abstract fun bindClassScheduleRepository(
        classScheduleRepositoryImpl: ClassScheduleRepositoryImpl
    ): ClassScheduleRepository

    @Binds
    @Singleton
    abstract fun bindBackupAndRestoreRepository(
        backupAndRestoreRepositoryImpl: BackupAndRestoreRepositoryImpl
    ): BackupAndRestoreRepository

    @Binds
    @Singleton
    abstract fun bindDeviceCalendarRepository(
        deviceCalendarRepositoryImpl: DeviceCalendarRepositoryImpl
    ): DeviceCalendarRepository

    @Binds
    @Singleton
    abstract fun bindCalendarSyncRepository(
        calendarSyncRepositoryImpl: CalendarSyncRepositoryImpl
    ): CalendarSyncRepository
}


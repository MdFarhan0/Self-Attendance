package `in`.hridayan.driftly.core.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSyncDao
import `in`.hridayan.driftly.core.data.database.AttendanceDao
import `in`.hridayan.driftly.core.data.database.ClassScheduleDao
import `in`.hridayan.driftly.core.data.database.MIGRATION_2_3
import `in`.hridayan.driftly.core.data.database.MIGRATION_3_4
import `in`.hridayan.driftly.core.data.database.MIGRATION_4_5
import `in`.hridayan.driftly.core.data.database.MIGRATION_5_6
import `in`.hridayan.driftly.core.data.database.MIGRATION_6_7
import `in`.hridayan.driftly.core.data.database.MIGRATION_7_8
import `in`.hridayan.driftly.core.data.database.MIGRATION_8_9
import `in`.hridayan.driftly.core.data.database.MIGRATION_9_10
import `in`.hridayan.driftly.core.data.database.MIGRATION_10_11
import `in`.hridayan.driftly.core.data.database.MIGRATION_11_12
import `in`.hridayan.driftly.core.data.database.MIGRATION_12_13
import `in`.hridayan.driftly.core.data.database.MIGRATION_13_14
import `in`.hridayan.driftly.core.data.database.SubjectDao
import `in`.hridayan.driftly.core.data.database.SubjectDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SubjectDatabase =
        Room.databaseBuilder(
            context,
            SubjectDatabase::class.java,
            "attendance_app_db"
        )
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
            .fallbackToDestructiveMigration(true)
            .build()

    @Provides
    fun provideSubjectDao(db: SubjectDatabase): SubjectDao = db.subjectDao()

    @Provides
    fun provideAttendanceDao(db: SubjectDatabase): AttendanceDao = db.attendanceDao()

    @Provides
    fun provideClassScheduleDao(db: SubjectDatabase): ClassScheduleDao = db.classScheduleDao()

    @Provides
    fun provideCalendarSyncDao(db: SubjectDatabase): CalendarSyncDao = db.calendarSyncDao()
}


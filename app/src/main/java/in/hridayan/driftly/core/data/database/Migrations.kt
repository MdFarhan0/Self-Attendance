package `in`.hridayan.driftly.core.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subjects ADD COLUMN savedMonth INTEGER")
        db.execSQL("ALTER TABLE subjects ADD COLUMN savedYear INTEGER")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subjects ADD COLUMN subjectCode TEXT")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subjects ADD COLUMN targetPercentage REAL NOT NULL DEFAULT 75.0")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subjects ADD COLUMN histogramLabel TEXT")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subjects ADD COLUMN isTargetSet INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS class_schedules (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                subjectId INTEGER NOT NULL,
                dayOfWeek INTEGER NOT NULL,
                startTime TEXT NOT NULL,
                endTime TEXT NOT NULL,
                location TEXT,
                isEnabled INTEGER NOT NULL DEFAULT 1
            )
        """.trimIndent())
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subjects ADD COLUMN orderIndex INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // previous migration - no-op placeholder for version tracking
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE attendance ADD COLUMN note TEXT")
    }
}

/** Adds calendar sync tables. Existing tables are not modified. */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `calendar_series_links` (`seriesKey` TEXT NOT NULL, `title` TEXT NOT NULL, `subjectId` INTEGER, `excluded` INTEGER NOT NULL, PRIMARY KEY(`seriesKey`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `calendar_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `seriesKey` TEXT NOT NULL, `occurrenceKey` TEXT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `location` TEXT, `startMillis` INTEGER NOT NULL, `endMillis` INTEGER NOT NULL, `date` TEXT NOT NULL, `startTime` TEXT NOT NULL, `endTime` TEXT NOT NULL, `cancelled` INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_calendar_sessions_seriesKey_occurrenceKey` ON `calendar_sessions` (`seriesKey`, `occurrenceKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_calendar_sessions_date` ON `calendar_sessions` (`date`)")
    }
}

/**
 * Records when each imported calendar class was stored. Classes imported before this version
 * count as imported now, so automatic marking never backfills them.
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_sessions` ADD COLUMN `importedAtMillis` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `calendar_sessions` SET `importedAtMillis` = CAST(strftime('%s', 'now') AS INTEGER) * 1000")
    }
}

/**
 * Records when a calendar read confirmed each imported class after it ended. Existing classes
 * start unconfirmed; recent ones are confirmed by the next sync, older ones are never auto-marked.
 */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_sessions` ADD COLUMN `confirmedAtMillis` INTEGER NOT NULL DEFAULT 0")
    }
}

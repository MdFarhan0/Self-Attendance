package `in`.hridayan.driftly.settings.data.local

import androidx.appcompat.app.AppCompatDelegate
import `in`.hridayan.driftly.core.domain.model.SubjectCardStyle
import `in`.hridayan.driftly.core.domain.provider.SeedColorProvider

enum class SettingsKeys(val default: Any?) {
    LOOK_AND_FEEL(null),
    ABOUT(null),
    BEHAVIOR(null),
    STREAK_MODIFIER(true),
    LANGUAGE(null),
    THEME_MODE(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    DARK_THEME(null),
    HIGH_CONTRAST_DARK_MODE(false),
    PRIMARY_SEED(SeedColorProvider.primary),
    SECONDARY_SEED(SeedColorProvider.secondary),
    TERTIARY_SEED(SeedColorProvider.tertiary),
    DYNAMIC_COLORS(true),
    HAPTICS_AND_VIBRATION(true),
    VERSION(null),
    CHANGELOGS(null),
    REPORT(null),
    FEATURE_REQUEST(null),
    PRIVACY_POLICY(null),
    GITHUB(null),
    LICENSE(null),
    CUSTOMISATION(null),
    FEATURES(null),
    LOCK_ATTENDANCE(false),
    SUBJECT_CARD_CORNER_RADIUS(12f),
    AUTO_HANDLE_UNMARKED_DAYS(false),
    AUTO_HANDLE_UNMARKED_DAYS_BEHAVIOR(2),

    SUBJECT_CARD_STYLE(SubjectCardStyle.CARD_STYLE_A),
    HOME_SUBJECT_CARD_LAYOUT_MODE(0),
    SAVED_VERSION_CODE(0),
    LAST_MIGRATED_VERSION(0),
    REMEMBER_CALENDAR_MONTH_YEAR(false),
    START_WEEK_ON_MONDAY(false),
    BACKUP_AND_RESTORE(null),
    BACKUP_APP_SETTINGS(null),
    BACKUP_APP_DATABASE(null),
    BACKUP_APP_DATA(null),
    RESTORE_APP_DATA(null),
    RESET_APP_SETTINGS(null),
    LAST_BACKUP_TIME(""),
    NOTIFICATION_SETTINGS(null),
    REMINDER_MARK_ATTENDANCE(true),
    NOTIFY_MISSED_ATTENDANCE(true),
    ENABLE_NOTIFICATIONS(true),
    NOTIFICATION_PERMISSION_DIALOG_SHOWN(false),
    SHOW_GITHUB_WARNING_DIALOG(true),
    // Defaults to on: class reminders have always been sent unless the user switched this off.
    ENABLE_TIMETABLE_NOTIFICATIONS(true),
    PERSISTENT_NOTIFICATIONS(false),  // Keep notifications until user acts
    GRACE_PERIOD_MINUTES(60),  // Default: 1 hour
    DEFAULT_START_MINUTE(45), // Default start minute (e.g., 9:45)
    DEFAULT_CLASS_DURATION(60), // Default duration in minutes
    FONT_FAMILY(null),
    CALENDAR_INTEGRATION(null),
    CALENDAR_INTEGRATION_ENABLED(false),
    // Stable keys of selected device calendars (JSON list). Like the other calendar setup
    // settings, a settings restore keeps this phone's value, since calendars depend on the
    // accounts on the phone.
    CALENDAR_SELECTED_CALENDARS(""),
    // "yyyy-mm-dd/yyyy-mm-dd", or empty for the default upcoming window.
    CALENDAR_SEMESTER_RANGE(""),
    // Legacy: series links from an earlier development build. Copied into the
    // calendar_series_links table on first use, then cleared.
    CALENDAR_SERIES_MAPPINGS(""),
    // Last calendar sync time and outcome (JSON CalendarSyncStatus). App state, not a preference.
    CALENDAR_SYNC_STATUS(""),
    // Ids of imported classes with a reminder alarm set (JSON list), so stale ones can be cancelled.
    CALENDAR_SESSION_ALARM_IDS("")
}

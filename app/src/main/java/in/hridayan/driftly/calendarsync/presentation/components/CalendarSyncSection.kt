package `in`.hridayan.driftly.calendarsync.presentation.components

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.calendarsync.domain.model.SyncFailure
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CalendarSyncMessage
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CalendarSyncUiState
import `in`.hridayan.driftly.core.presentation.components.card.RoundedCornerCard
import `in`.hridayan.driftly.settings.presentation.components.shape.CardCornerShape

/**
 * Imported classes: Sync now, last sync status, upcoming counts and removal.
 * With [canSync] false (integration off or no permission) only removal is offered.
 */
internal fun LazyListScope.syncSection(
    sync: CalendarSyncUiState,
    canSync: Boolean,
    onSync: () -> Unit,
    onRemove: () -> Unit
) {
    item(key = "sync_header") {
        SectionHeader(text = stringResource(R.string.calendar_sync_imported_header))
    }
    item(key = "sync_row") {
        val context = LocalContext.current
        RoundedCornerCard(
            modifier = Modifier.fillMaxWidth(),
            roundedCornerShape = CardCornerShape.SINGLE_CARD
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 15.dp, top = 15.dp, bottom = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = sync.status.lastSuccessMillis
                            ?.let { stringResource(R.string.calendar_sync_last_synced, formatTime(context, it)) }
                            ?: stringResource(R.string.calendar_sync_never_synced),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.calendar_sync_upcoming_count,
                            sync.upcomingCount,
                            sync.upcomingCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(0.6f)
                    )
                    if (sync.upcomingCancelledCount > 0) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.calendar_sync_upcoming_cancelled,
                                sync.upcomingCancelledCount,
                                sync.upcomingCancelledCount
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.alpha(0.6f)
                        )
                    }
                }
                if (canSync) {
                    FilledTonalButton(onClick = onSync, enabled = !sync.isSyncing) {
                        if (sync.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(stringResource(R.string.calendar_sync_sync_now))
                        }
                    }
                }
            }
        }
    }

    val failure = sync.status.lastFailure
    if (canSync && failure != null) {
        item(key = "sync_failure") {
            Text(
                text = failureText(failure),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 25.dp, end = 25.dp, top = 10.dp)
            )
        }
    }

    val lastSuccess = sync.status.lastSuccessMillis
    if (canSync && sync.hasImported && lastSuccess != null &&
        System.currentTimeMillis() - lastSuccess > STALE_AFTER_MILLIS
    ) {
        item(key = "sync_stale") {
            Text(
                text = stringResource(R.string.calendar_sync_stale),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 25.dp, end = 25.dp, top = 10.dp)
            )
        }
    }

    if (sync.hasImported) {
        item(key = "sync_remove") {
            TextButton(
                onClick = onRemove,
                modifier = Modifier.padding(start = 10.dp, top = 5.dp)
            ) {
                Text(stringResource(R.string.calendar_sync_remove_imported))
            }
        }
    }

    item(key = "sync_hint") {
        HintText(
            text = stringResource(R.string.calendar_sync_sync_hint),
            modifier = Modifier.padding(start = 25.dp, end = 25.dp, top = 10.dp)
        )
    }
}

/** Imported classes older than this since the last successful sync may be out of date. */
private const val STALE_AFTER_MILLIS = 3L * 24 * 60 * 60 * 1000

@Composable
internal fun RemoveImportedDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.calendar_sync_remove_title)) },
        text = { Text(stringResource(R.string.calendar_sync_remove_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.calendar_sync_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.calendar_sync_cancel))
            }
        }
    )
}

@Composable
private fun failureText(failure: SyncFailure): String = stringResource(
    when (failure) {
        SyncFailure.NOT_ENABLED -> R.string.calendar_sync_failed_not_enabled
        SyncFailure.PERMISSION_MISSING -> R.string.calendar_sync_failed_permission
        SyncFailure.CALENDAR_UNAVAILABLE -> R.string.calendar_sync_failed_unavailable
    }
)

/** Text for a one-shot result message (shown as a toast). */
internal fun CalendarSyncMessage.text(context: Context): String = when (this) {
    is CalendarSyncMessage.Synced -> context.getString(
        R.string.calendar_sync_done, added, changed, cancelled, removed
    )
    is CalendarSyncMessage.SyncFailed -> context.getString(
        when (reason) {
            SyncFailure.NOT_ENABLED -> R.string.calendar_sync_failed_not_enabled
            SyncFailure.PERMISSION_MISSING -> R.string.calendar_sync_failed_permission
            SyncFailure.CALENDAR_UNAVAILABLE -> R.string.calendar_sync_failed_unavailable
        }
    )
    is CalendarSyncMessage.Removed -> context.resources.getQuantityString(
        R.plurals.calendar_sync_removed, count, count
    )
}

private fun formatTime(context: Context, millis: Long): String = DateUtils.formatDateTime(
    context,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
)

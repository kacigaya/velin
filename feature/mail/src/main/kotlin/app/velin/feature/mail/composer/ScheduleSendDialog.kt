package app.velin.feature.mail.composer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.velin.feature.mail.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Send later: pick a date, then a time. The dates offered run from today to 31 days ahead, the range upstream
 * accepts; the view model refuses a time outside it and the dialog shows why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleSendDialog(state: ScheduleUi, onEvent: (ComposerEvent) -> Unit, zone: ZoneId = ZoneId.systemDefault()) {
    val initial = remember(state.initialMillis) { Instant.ofEpochMilli(state.initialMillis).atZone(zone) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    // The date picker works in UTC midnights.
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initial.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = remember(zone) {
            object : SelectableDates {
                val today = LocalDate.now(zone)
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val date = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return !date.isBefore(today) && !date.isAfter(today.plusDays(31))
                }
            }
        },
    )
    val context = LocalContext.current
    val timeState = rememberTimePickerState(initial.hour, initial.minute, android.text.format.DateFormat.is24HourFormat(context))
    val cancel = { onEvent(ComposerEvent.CancelSchedule) }
    if (!pickingTime) {
        DatePickerDialog(
            onDismissRequest = cancel,
            confirmButton = {
                TextButton(onClick = { pickingTime = true }, enabled = dateState.selectedDateMillis != null) {
                    Text(stringResource(R.string.composer_schedule_next))
                }
            },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.composer_schedule_cancel)) } },
        ) {
            DatePicker(dateState, title = { Text(stringResource(R.string.composer_send_later), Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) })
        }
    } else {
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.composer_send_later)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimePicker(timeState)
                    state.error?.let { error ->
                        Text(
                            stringResource(when (error) {
                                ScheduleError.TooSoon -> R.string.composer_schedule_too_soon
                                ScheduleError.TooLate -> R.string.composer_schedule_too_late
                            }),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val date = Instant.ofEpochMilli(dateState.selectedDateMillis ?: return@TextButton).atZone(ZoneOffset.UTC).toLocalDate()
                    onEvent(ComposerEvent.ScheduleSend(date.atTime(LocalTime.of(timeState.hour, timeState.minute)).atZone(zone).toInstant()))
                }) { Text(stringResource(R.string.composer_schedule_action)) }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text(stringResource(R.string.composer_schedule_back)) } },
        )
    }
}

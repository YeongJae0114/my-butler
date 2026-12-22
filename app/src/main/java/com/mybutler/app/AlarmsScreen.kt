package com.mybutler.app

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun AlarmsScreen(
    alarms: List<Alarm>,
    issues: List<SetupIssue>,
    now: ZonedDateTime,
    onTest: (volume: Int) -> Unit,
    onFix: (Intent) -> Unit,
    onClose: () -> Unit,
) {
    var selected by remember { mutableStateOf(alarms.firstOrNull() ?: Alarm()) }
    BackHandler(onBack = onClose)

    Surface(Modifier.fillMaxSize()) {
        Row(Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(0.42f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("시계로 돌아가기") }
                    TextButton(onClick = { selected = Alarm() }) { Text("새 알람") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(issues, key = { it.title }) { IssueRow(it, onFix) }
                    if (alarms.isEmpty()) {
                        item { Text("아직 알람이 없어요. 오른쪽에서 시간을 정하고 저장하세요.", Modifier.padding(12.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(alarms, key = { it.id }) { alarm ->
                        AlarmRow(alarm, alarm.id == selected.id, onSelect = { selected = alarm })
                    }
                }
            }
            key(selected.id) {
                AlarmEditor(
                    selected, now, onTest,
                    onSave = { draft -> selected = draft.copy(id = Alarms.save(draft)) },
                    onDelete = {
                        Alarms.delete(selected.id)
                        selected = alarms.firstOrNull { it.id != selected.id } ?: Alarm()
                    },
                    modifier = Modifier.weight(0.58f),
                )
            }
        }
    }
}

@Composable
private fun IssueRow(issue: SetupIssue, onFix: (Intent) -> Unit) {
    val click = issue.fix?.let { fix -> Modifier.clickable(onClickLabel = "설정 열기") { onFix(fix) } } ?: Modifier
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Apricot.copy(alpha = 0.14f)).then(click)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(issue.title, color = Apricot, fontWeight = FontWeight.Medium)
        Text(issue.detail, fontSize = 13.sp)
    }
}

@Composable
private fun AlarmRow(alarm: Alarm, selected: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.surfaceContainerHighest else colors.surfaceVariant)
            .selectable(selected, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Column {
            Text(
                clockText(alarm.hour, alarm.minute),
                color = if (alarm.enabled) Cream else colors.outline,
                fontSize = 30.sp, style = TextStyle(fontFeatureSettings = "tnum"),
            )
            Text(daysText(alarm.days), color = colors.onSurfaceVariant, fontSize = 14.sp)
        }
        Switch(
            alarm.enabled, onCheckedChange = { Alarms.setEnabled(alarm.id, it) },
            Modifier.semantics { contentDescription = "${clockText(alarm.hour, alarm.minute)} 알람" },
        )
    }
}

@Composable
private fun AlarmEditor(
    alarm: Alarm,
    now: ZonedDateTime,
    onTest: (Int) -> Unit,
    onSave: (Alarm) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf(alarm) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(modifier.fillMaxHeight()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                Wheel("시", 0..23, draft.hour) { draft = draft.copy(hour = it) }
                Text(":", Modifier.padding(horizontal = 8.dp), fontSize = 40.sp)
                Wheel("분", 0..59, draft.minute) { draft = draft.copy(minute = it) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { day ->
                    DayToggle(day, day in draft.days, Modifier.weight(1f)) {
                        draft = draft.copy(days = if (day in draft.days) draft.days - day else draft.days + day)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("소리 ${draft.volume}%", Modifier.width(88.dp))
                Slider(
                    draft.volume / 10f, { draft = draft.copy(volume = it.roundToInt() * 10) },
                    Modifier.weight(1f).semantics { contentDescription = "소리 크기" }, valueRange = 1f..10f, steps = 8,
                )
                TextButton(onClick = { onTest(draft.volume) }) { Text("미리듣기") }
            }
        }
        val ring = draft.nextAfter(ZonedDateTime.now().let { if (it.isAfter(now)) it else now })
        Text(
            "${daysText(draft.days)} · ${whenText(ring, now)}에 울려요 (${untilText(ring, now)} 뒤)",
            Modifier.padding(vertical = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            if (alarm.id != 0) {
                OutlinedButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }, Modifier.height(52.dp)) {
                    Text(if (confirmDelete) "한 번 더 누르면 삭제" else "삭제", color = MaterialTheme.colorScheme.error)
                }
            }
            Button(onClick = { onSave(draft); confirmDelete = false }, Modifier.weight(1f).height(52.dp)) {
                Text("저장", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DayToggle(day: DayOfWeek, on: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.height(48.dp).clip(CircleShape).background(if (on) colors.primary else colors.surfaceVariant)
            .toggleable(on, role = Role.Checkbox) { onToggle() }
            .semantics { contentDescription = "${day.letter}요일" },
        Alignment.Center,
    ) {
        Text(day.letter, Modifier.clearAndSetSemantics {}, color = if (on) colors.onPrimary else colors.onSurfaceVariant, fontWeight = FontWeight.Medium)
    }
}

/** Scroll to choose a number; 23 wraps around to 0. */
@Composable
private fun Wheel(label: String, range: IntRange, value: Int, onChange: (Int) -> Unit) {
    val count = range.last + 1
    val rowHeight = 52.dp
    // Starts in the middle of a very long list, so it scrolls round in both directions.
    val list = rememberLazyListState(count * 500 + value - 1)
    val scope = rememberCoroutineScope()
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex to list.isScrollInProgress }.collect { (first, moving) ->
            if (!moving) onChange((first + 1) % count)
        }
    }
    LazyColumn(
        state = list,
        flingBehavior = rememberSnapFlingBehavior(list),
        modifier = Modifier.width(96.dp).height(rowHeight * 3).clearAndSetSemantics {
            contentDescription = "$value$label"
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..range.last.toFloat(), range.last - 1)
            setProgress { target -> scope.launch { list.scrollToItem(count * 500 + target.roundToInt() - 1) }; true }
        },
    ) {
        items(count * 1000) { index ->
            val number = index % count
            Box(
                Modifier.fillMaxWidth().height(rowHeight).clickable { scope.launch { list.animateScrollToItem(index - 1) } },
                Alignment.Center,
            ) {
                Text(
                    "%02d".format(number),
                    color = if (number == value) Cream else MaterialTheme.colorScheme.outline,
                    fontSize = if (number == value) 42.sp else 26.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

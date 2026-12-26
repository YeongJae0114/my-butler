package com.mybutler.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
private fun Modifier.page() = fillMaxSize().background(Color.Black).safeDrawingPadding()
    .padding(horizontal = 24.dp, vertical = if (wide) 20.dp else 24.dp)

@Composable
fun BackHeader(title: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        IconButton(R.drawable.ic_back, "뒤로", onBack)
        Text(title, Modifier.weight(1f), style = Type.strong)
        action()
    }
}

/** What Alex has to say on a page, in two lines, with a quieter line below. */
@Composable
private fun Saying(title: String, text: String?) {
    Column {
        Text(title, style = Type.title)
        if (text != null) Text(mixed(text), Modifier.padding(top = 8.dp), style = Type.body)
    }
}

/** @param briefing whether [onListen] plays today's briefing; without a server there is only the alarm to listen to */
@Composable
fun AlarmsScreen(
    alarms: List<Alarm>, next: ZonedDateTime?, now: ZonedDateTime,
    onEdit: (Alarm) -> Unit, onToggle: (Alarm, Boolean) -> Unit, onListen: () -> Unit, onBack: () -> Unit,
    briefing: Boolean = true, onVoiceSettings: (() -> Unit)? = null,
) {
    val headerAction: @Composable () -> Unit = {
        if (onVoiceSettings != null) {
            Box(
                Modifier.heightIn(min = 40.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp))
                    .clickable(onClick = onVoiceSettings).padding(horizontal = 12.dp, vertical = 8.dp),
                Alignment.Center,
            ) {
                Text("음성 설정", style = Type.note, color = Tone.text)
            }
        }
    }
    val buttons: @Composable RowScope.() -> Unit = {
        PressButton(if (briefing) "브리핑 듣기" else "알람 들어보기", Modifier.weight(1f), onClick = onListen)
        PressButton("알람 추가", Modifier.weight(1f), primary = true) { onEdit(Alarm()) }
    }
    if (alarms.isEmpty()) {
        TalkFrame(
            header = { BackHeader("알람", onBack, action = headerAction) },
            core = { AlexCore(Core.Waiting) },
            body = { Box(Modifier.padding(bottom = if (wide) 0.dp else 48.dp)) { Saying("몇 시에\n깨워드릴까요?", "아직 정해 둔 알람이 없어요.") } },
            footer = { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), content = buttons) },
            top = if (wide) 20.dp else 24.dp,
        )
        return
    }
    val saying = @Composable {
        if (next == null) Saying("켜 둔 알람이\n없어요", "내일은 깨워드리지 않아요.")
        else Saying("${whenText(next, now)}에\n깨워드릴게요", "${untilText(next, ZonedDateTime.now())} 남았어요")
    }
    val list = @Composable { modifier: Modifier ->
        LazyColumn(modifier) {
            items(alarms, key = { it.id }) { AlarmRow(it, now, onToggle = { on -> onToggle(it, on) }) { onEdit(it) } }
        }
    }
    if (wide) {
        Split(
            Modifier.page(),
            left = {
                BackHeader("알람", onBack, action = headerAction)
                saying()
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), content = buttons)
            },
            right = { list(Modifier.fillMaxSize()) },
        )
    } else {
        Column(Modifier.page()) {
            BackHeader("알람", onBack, action = headerAction)
            Gap(32.dp)
            saying()
            Gap(32.dp)
            list(Modifier.weight(1f))
            Gap(16.dp)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), content = buttons)
        }
    }
}

/** The booked ring, which a snooze may have moved, or for an alarm that is off the one it would have. */
private fun Alarm.upcoming(now: ZonedDateTime) = nextAt?.let { Instant.ofEpochMilli(it).atZone(now.zone) } ?: nextAfter(now)

@Composable
private fun AlarmRow(alarm: Alarm, now: ZonedDateTime, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().lineAbove().clickable(onClickLabel = "알람 고치기", onClick = onClick).heightIn(min = 88.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(Modifier, Arrangement.spacedBy(10.dp), Alignment.Bottom) {
                Figures(clockText(alarm.hour, alarm.minute), 31.dp, color = if (alarm.enabled) Tone.text else Tone.muted, spacing = -0.03f)
                if (alarm.label.isNotBlank()) {
                    Text(alarm.label, Modifier.padding(bottom = 2.dp), color = if (alarm.enabled) Tone.secondary else Tone.muted, style = Type.note, maxLines = 1)
                }
            }
            val days = daysText(alarm.days)
            val base = if (alarm.days.isEmpty()) "$days · ${dateText(alarm.upcoming(now).toLocalDate())}" else days
            val extras = buildList {
                if (alarm.snoozeMinutes != 5) add("스누즈 ${alarm.snoozeMinutes}분")
                if (!alarm.autoBriefing) add("브리핑 끔")
            }
            val detail = if (extras.isEmpty()) base else "$base · ${extras.joinToString(" · ")}"
            Text(detail, Modifier.padding(top = 12.dp), style = Type.note)
        }
        Box(
            Modifier.height(48.dp).toggleable(alarm.enabled, role = Role.Switch, onValueChange = onToggle)
                .semantics { contentDescription = "${clockText(alarm.hour, alarm.minute)} 알람" },
            Alignment.Center,
        ) { Image(painterResource(if (alarm.enabled) R.drawable.switch_on else R.drawable.switch_off), null) }
    }
}

/** Lies over the alarm list and says what will be gone. */
@Composable
fun DeleteSheet(alarm: Alarm, now: ZonedDateTime, onDelete: () -> Unit, onKeep: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB8000000)).clickable(interactionSource = null, indication = null, onClickLabel = "그대로 두기", onClick = onKeep), Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().background(Tone.surface).lineAbove(Tone.lineStrong)
                .clickable(interactionSource = null, indication = null) {}
                .safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
        ) {
            Saying(
                "${if (alarm.days.isEmpty()) "" else daysText(alarm.days) + " "}${clockText(alarm.hour, alarm.minute)} 알람을\n지울까요?".let { if (wide) it.replace('\n', ' ') else it },
                if (alarm.enabled) "지우면 ${whenText(alarm.upcoming(now), now)}에는 깨워드리지 않아요." else "지금은 꺼져 있는 알람이에요.",
            )
            Row(Modifier.fillMaxWidth().padding(top = 28.dp), Arrangement.spacedBy(8.dp)) {
                PressButton("지우기", Modifier.weight(1f), onClick = onDelete)
                PressButton("그대로 두기", Modifier.weight(1f), primary = true, onClick = onKeep)
            }
        }
    }
}

private val REPEATS = listOf(
    "한 번" to emptySet(),
    "평일" to DayOfWeek.entries.take(5).toSet(),
    "주말" to DayOfWeek.entries.drop(5).toSet(),
    "매일" to DayOfWeek.entries.toSet(),
)

@Composable
fun AlarmEditor(
    draft: Alarm,
    onChange: (Alarm) -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onPreview: (Int) -> Unit = {},
) {
    val time = ZonedDateTime.now()
    val header = @Composable {
        BackHeader(if (draft.id == 0) "알람 추가" else "알람 수정", onBack) {
            Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.clickable(role = Role.Button, onClick = { onPreview(draft.volume) }).heightIn(min = 48.dp).padding(horizontal = 8.dp), Alignment.Center) {
                    Text("미리 듣기", style = Type.note, color = Tone.text)
                }
                if (draft.id != 0) {
                    Box(Modifier.clickable(role = Role.Button, onClick = onDelete).heightIn(min = 48.dp).padding(start = 4.dp), Alignment.Center) {
                        Text("지우기", style = Type.body)
                    }
                }
            }
        }
    }
    val wheels = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Wheel("시", 0..23, draft.hour) { onChange(draft.copy(hour = it)) }
            Canvas(Modifier.size(8.dp, 36.dp)) {
                drawCircle(Tone.text, 4.dp.toPx(), Offset(size.width / 2, 4.dp.toPx()))
                drawCircle(Tone.text, 4.dp.toPx(), Offset(size.width / 2, size.height - 4.dp.toPx()))
            }
            Wheel("분", 0..59, draft.minute) { onChange(draft.copy(minute = it)) }
        }
    }
    val repeats = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                REPEATS.forEach { (name, days) -> Choice(name, draft.days == days, Modifier.weight(1f), Role.RadioButton) { onChange(draft.copy(days = days)) } }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (wide) 11.dp else 5.dp)) {
                DayOfWeek.entries.forEach { day ->
                    Choice(day.letter, day in draft.days, Modifier.weight(1f).semantics { contentDescription = "${day.letter}요일" }) {
                        onChange(draft.copy(days = if (day in draft.days) draft.days - day else draft.days + day))
                    }
                }
            }
        }
    }
    val extras = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                Text("알람 이름", style = Type.note)
                BasicTextField(
                    value = draft.label,
                    onValueChange = { if (it.length <= 20) onChange(draft.copy(label = it)) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "알람 이름" },
                    textStyle = Type.body.copy(color = Tone.text),
                    singleLine = true,
                    cursorBrush = SolidColor(Tone.text),
                    decorationBox = { field ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                .border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            Alignment.CenterStart,
                        ) {
                            if (draft.label.isEmpty()) Text("예: 출근, 주말 운동", style = Type.note)
                            field()
                        }
                    },
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text("스누즈 간격", Modifier.weight(1f), style = Type.note)
                listOf(5, 10).forEach { mins ->
                    Choice("${mins}분", draft.snoozeMinutes == mins, Modifier.width(72.dp), Role.RadioButton) {
                        onChange(draft.copy(snoozeMinutes = mins))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Text("알람 후 브리핑 자동 재생", style = Type.strong)
                    Text("끄면 주말·낮잠 알람처럼 소리만 울려요.", style = Type.note)
                }
                Box(
                    Modifier.height(48.dp).toggleable(draft.autoBriefing, role = Role.Switch, onValueChange = { onChange(draft.copy(autoBriefing = it)) })
                        .semantics { contentDescription = "알람 후 브리핑 자동 재생" },
                    Alignment.Center,
                ) { Image(painterResource(if (draft.autoBriefing) R.drawable.switch_on else R.drawable.switch_off), null) }
            }
        }
    }
    val promise = @Composable { Text(mixed("${whenText(draft.nextAfter(time), time, weekday = true)}에 깨워드릴게요"), style = Type.strong) }
    val volume = @Composable { VolumeRuler(draft.volume) { onChange(draft.copy(volume = it)) } }
    val save = @Composable { PressButton("저장", Modifier.fillMaxWidth(), primary = true, onClick = onSave) }
    if (wide) {
        Split(
            Modifier.page(),
            left = { header(); wheels(); promise() },
            right = {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                    repeats()
                    volume()
                    extras()
                }
                Gap(12.dp)
                save()
            },
        )
    } else {
        Column(Modifier.page()) {
            header()
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Spread out as in the design; on a short screen it scrolls instead.
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 8.dp), Arrangement.spacedBy(20.dp)) {
                    wheels()
                    repeats()
                    volume()
                    extras()
                }
            }
            Gap(12.dp)
            promise()
            Gap(12.dp)
            save()
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, modifier: Modifier, role: Role = Role.Checkbox, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier.height(48.dp).clip(shape).then(if (on) Modifier.background(Tone.text) else Modifier.border(1.dp, Tone.lineStrong, shape))
            .toggleable(on, role = role) { onToggle() },
        Alignment.Center,
    ) { Text(label, color = if (on) Color.Black else Tone.secondary, style = Type.strong, maxLines = 1) }
}

/** A ruler from 0 to 100, one mark for every 2. An alarm always keeps at least 10. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeRuler(volume: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("목표 볼륨", style = Type.note)
            Text("$volume", style = Type.data)
        }
        Slider(
            volume.toFloat(), { onChange(((it / 2).roundToInt() * 2).coerceAtLeast(10)) },
            Modifier.fillMaxWidth().semantics { contentDescription = "목표 볼륨" },
            valueRange = 0f..100f, thumb = { Spacer(Modifier.size(1.dp, 44.dp)) },
            track = {
                Canvas(Modifier.fillMaxWidth().height(44.dp)) {
                    val step = (size.width - 2.dp.toPx()) / 50
                    val x = { mark: Float -> 1.dp.toPx() + step * mark }
                    repeat(51) { mark ->
                        drawLine(
                            if (mark * 2 <= volume) Tone.text else Color.White.copy(alpha = 0.22f),
                            Offset(x(mark.toFloat()), (if (mark % 5 == 0) 14 else 24).dp.toPx()), Offset(x(mark.toFloat()), 36.dp.toPx()), 1.dp.toPx(),
                        )
                    }
                    drawRoundRect(Tone.text, Offset(x(volume / 2f) - 4.dp.toPx(), 6.dp.toPx()), Size(8.dp.toPx(), 36.dp.toPx()), CornerRadius(2.dp.toPx()))
                }
            },
        )
    }
}

private val WHEEL_ROW = 63.dp

/** The row nearest the middle of three. A wheel may come to rest a pixel early, with a sliver of the row before still showing. */
fun middleRow(first: Int, offset: Int, rowHeight: Int) = first + 1 + if (offset * 2 > rowHeight) 1 else 0

/** Scroll to choose a number, or press the one above or below; 23 wraps around to 0. */
@Composable
private fun Wheel(label: String, range: IntRange, value: Int, onChange: (Int) -> Unit) {
    val count = range.last + 1
    // Starts in the middle of a very long list, so it scrolls round in both directions.
    val list = rememberLazyListState(count * 500 + value - 1)
    val scope = rememberCoroutineScope()
    val report = androidx.compose.runtime.rememberUpdatedState(onChange)
    LaunchedEffect(list) {
        snapshotFlow {
            val row = list.layoutInfo.visibleItemsInfo.firstOrNull()?.size
            if (row == null || list.isScrollInProgress) null else middleRow(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, row)
        }.collect { if (it != null) report.value(it % count) }
    }
    LazyColumn(
        state = list,
        flingBehavior = rememberSnapFlingBehavior(list),
        modifier = Modifier.width(116.dp).height(WHEEL_ROW * 3).clearAndSetSemantics {
            contentDescription = "$value$label"
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..range.last.toFloat(), range.last - 1)
            setProgress { target -> scope.launch { list.scrollToItem(count * 500 + target.roundToInt() - 1) }; true }
        },
    ) {
        items(count * 1000) { index ->
            // 0 in the middle row, 1 in the rows above and below.
            val away = {
                val row = list.layoutInfo.visibleItemsInfo.find { it.index == index }
                if (row == null) 1f else (abs(row.offset - row.size).toFloat() / row.size).coerceAtMost(1f)
            }
            Box(
                Modifier.fillMaxWidth().height(WHEEL_ROW).clickable(interactionSource = null, indication = null) { scope.launch { list.animateScrollToItem(index - 1) } },
                Alignment.Center,
            ) {
                TwoDigits(index % count, 62.dp, 58.dp, Modifier.graphicsLayer { scaleX = 1f - 0.7f * away(); scaleY = scaleX; alpha = 1f - (away() * 1.6f).coerceAtMost(1f); compositingStrategy = CompositingStrategy.ModulateAlpha })
                Text("%02d".format(index % count), Modifier.graphicsLayer { alpha = ((away() - 0.6f) * 2.5f).coerceIn(0f, 1f) }, Tone.muted, style = Type.data)
            }
        }
    }
}

/** The phone settings alarms depend on. What is left to do comes first. */
@Composable
fun SetupScreen(checks: List<SetupCheck>, onFix: (SetupCheck) -> Unit, onLater: () -> Unit, onFirstAlarm: () -> Unit) {
    val left = checks.count { !it.done }
    val progress = @Composable {
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Label("Setup ${checks.size - left}/${checks.size}")
            Text("나중에", Modifier.clickable(role = Role.Button, onClick = onLater).padding(start = 24.dp, top = 12.dp, bottom = 12.dp), style = Type.note)
        }
    }
    val title = if (left == 0) "준비가 끝났어요.\n몇 시에 깨워드릴까요?" else "${countText(left)}만 더\n확인해 주세요"
    val why = if (left == 0) null else "폰 설정이 끝나야 확실히 깨워드릴 수 있어요."
    val list = @Composable { Column { checks.sortedBy { it.done }.forEach { CheckRow(it) { onFix(it) } } } }
    val care = @Composable {
        Row(Modifier.fillMaxWidth().lineAbove().heightIn(min = if (wide) 40.dp else 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Label("Device care")
            Text("배터리 80% 보호 권장", color = Tone.text, style = Type.note)
        }
    }
    val begin = @Composable { if (left == 0) PressButton("첫 알람 만들기", Modifier.fillMaxWidth(), primary = true, onClick = onFirstAlarm) }
    if (wide) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 8.dp)) {
            Split(
                Modifier.weight(1f).padding(bottom = 16.dp),
                left = {
                    progress()
                    Text(title, style = Type.title)
                    if (why != null) Text(why, style = Type.note) else begin()
                },
                right = { Box(Modifier.padding(top = 12.dp).verticalScroll(rememberScrollState())) { list() } },
            )
            care()
        }
    } else {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = if (left == 0) 24.dp else 12.dp)) {
            progress()
            Gap(20.dp)
            Saying(title, why)
            Gap(32.dp)
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) { list() }
            care()
            if (left == 0) Gap(12.dp)
            begin()
        }
    }
}

@Composable
private fun CheckRow(check: SetupCheck, onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().lineBelow().then(if (check.done) Modifier.semantics { contentDescription = "${check.name} 완료" } else Modifier.clickable(onClickLabel = "설정 열기", onClick = onFix))
            .heightIn(min = 48.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(check.name, Modifier.weight(1f), if (check.done) Tone.secondary else Tone.text, style = Type.strong)
        if (check.done) Image(painterResource(R.drawable.ic_check), null) else Text("열기", style = Type.strong)
    }
}

package com.mybutler.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZonedDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Silent reader for today's morning briefing cards and recent voice Q&A exchanges, with per-item audio replay. */
@Composable
fun HistoryScreen(
    now: ZonedDateTime,
    onPlayBriefingAt: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speaker = remember { Speaker(context, scope) }
    DisposableEffect(Unit) { onDispose { speaker.close() } }

    var tab by remember { mutableIntStateOf(0) }
    val cachedBriefing by Server.lastBriefing.collectAsState()
    val records by HistoryStore.records.collectAsState()
    var loading by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var speakingJob by remember { mutableStateOf<Job?>(null) }
    var speakingKey by remember { mutableStateOf<String?>(null) }

    fun toggleSpeak(key: String, text: String) {
        if (speakingKey == key) {
            speakingJob?.cancel()
            speakingKey = null
            return
        }
        speakingJob?.cancel()
        speakingKey = key
        speakingJob = scope.launch {
            try {
                speaker.speak(text)
            } finally {
                if (speakingKey == key) speakingKey = null
            }
        }
    }

    LaunchedEffect(Unit) {
        if (cachedBriefing == null || cachedBriefing?.date != now.toLocalDate()) {
            loading = true
            val loaded = Server.briefing()
            loading = false
            if (loaded == null) statusNote = "오늘 브리핑을 불러오지 못했어요."
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = if (wide) 20.dp else 24.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        BackHeader("브리핑 · 대화 기록", onBack) {
            if (tab == 0) {
                Box(
                    Modifier.heightIn(min = 40.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) {
                            if (!loading) {
                                loading = true
                                statusNote = "최신 브리핑을 새로 불러오고 있어요."
                                scope.launch {
                                    val refreshed = Server.briefing(forceRefresh = true)
                                    loading = false
                                    statusNote = if (refreshed != null) "최신 브리핑으로 갱신했어요." else "새로고침에 실패했어요."
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    Alignment.Center,
                ) {
                    Text(if (loading) "불러오는 중" else "새로고침", style = Type.note, color = Tone.text)
                }
            } else if (records.isNotEmpty()) {
                Box(
                    Modifier.heightIn(min = 40.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) { HistoryStore.clear() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    Alignment.Center,
                ) {
                    Text("비우기", style = Type.note, color = Tone.secondary)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            HistoryTab("오늘 브리핑", selected = tab == 0, modifier = Modifier.weight(1f)) { tab = 0 }
            HistoryTab("최근 대화 (${records.size})", selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
        }

        if (tab == 0) {
            statusNote?.let { Text(it, style = Type.note, color = Tone.secondary) }
            val briefing = cachedBriefing
            when {
                loading && briefing == null -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Text("오늘 브리핑을 불러오고 있어요.", style = Type.body)
                }
                briefing == null || briefing.parts.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Text("표시할 브리핑이 아직 없어요.", style = Type.body)
                }
                else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(briefing.parts) { idx, part ->
                        val key = "briefing-$idx"
                        val playing = speakingKey == key
                        Column(
                            Modifier.fillMaxWidth()
                                .border(1.dp, Tone.lineStrong, RoundedCornerShape(8.dp))
                                .background(Tone.surface, RoundedCornerShape(8.dp))
                                .padding(16.dp),
                            Arrangement.spacedBy(8.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Label("PART ${idx + 1} / ${briefing.parts.size}")
                                Row(Modifier, Arrangement.spacedBy(8.dp)) {
                                    SmallAction(if (playing) "멈추기" else "이 파트 듣기") { toggleSpeak(key, part.speech) }
                                    SmallAction("이어서 재생") {
                                        speakingJob?.cancel()
                                        onPlayBriefingAt(idx)
                                    }
                                }
                            }
                            Text(part.caption.replace('\n', ' '), style = Type.strong, color = Tone.text)
                            Text(part.speech, style = Type.body, color = Tone.secondary)
                        }
                    }
                }
            }
        } else {
            if (records.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Text("아직 나눈 대화가 없어요.\n시계 화면을 눌러 Alex에게 물어보세요.", style = Type.body)
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(records, key = { it.atMillis }) { item ->
                        val key = "qa-${item.atMillis}"
                        val playing = speakingKey == key
                        val timeText = momentText(Instant.ofEpochMilli(item.atMillis).atZone(now.zone), now)
                        Column(
                            Modifier.fillMaxWidth()
                                .border(1.dp, Tone.lineStrong, RoundedCornerShape(8.dp))
                                .background(Tone.surface, RoundedCornerShape(8.dp))
                                .padding(16.dp),
                            Arrangement.spacedBy(8.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(mixed(timeText), style = Type.note, color = Tone.secondary)
                                SmallAction(if (playing) "멈추기" else "다시 듣기") { toggleSpeak(key, item.answer) }
                            }
                            Text("“${item.question}”", style = Type.strong, color = Tone.text)
                            Text(item.answer, style = Type.body, color = Tone.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier.heightIn(min = 44.dp)
            .background(if (selected) Tone.text else Color.Transparent, shape)
            .border(1.dp, if (selected) Tone.text else Tone.lineStrong, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        Alignment.Center,
    ) {
        Text(label, style = Type.strong, color = if (selected) Color.Black else Tone.secondary, maxLines = 1)
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier.border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        Alignment.Center,
    ) {
        Text(label, style = Type.note, color = Tone.text)
    }
}

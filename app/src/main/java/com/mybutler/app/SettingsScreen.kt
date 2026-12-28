package com.mybutler.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val NIGHT_OPTIONS = listOf(
    23 to "23시",
    0 to "0시",
    1 to "1시",
    -1 to "끄기",
)

/** Unified bedside settings hub: voice, night schedule, post-briefing behavior, server connection, and device checks. */
@Composable
fun SettingsScreen(
    connected: Boolean,
    serverAddress: String,
    checksDone: Int,
    checksTotal: Int,
    onVoiceSettings: () -> Unit,
    onRefreshBriefing: () -> Unit,
    onPreviewAlarm: () -> Unit,
    onConnect: () -> Unit,
    onSetup: () -> Unit,
    onDndSettings: () -> Unit = {},
    onBack: () -> Unit,
) {
    val nightStartHour by AppPrefs.nightStartHour.collectAsState()
    val askAfterBriefing by AppPrefs.askAfterBriefing.collectAsState()

    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = if (wide) 20.dp else 24.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        BackHeader("설정", onBack)
        Gap(4.dp)

        if (connected) {
            SettingsCard(
                title = "음성 설정 (Google TTS)",
                detail = "단일 비서 목소리(Kore) · 낭독 스타일 · 월간 사용량 확인",
                onClick = onVoiceSettings,
            )
            SettingsCard(
                title = "오늘 브리핑 새로고침 후 듣기",
                detail = "서버 캐시를 갱신해 최신 날씨·시황·뉴스로 다시 생성해요.",
                onClick = onRefreshBriefing,
            )
            Row(
                Modifier.fillMaxWidth()
                    .border(1.dp, Tone.lineStrong, RoundedCornerShape(8.dp))
                    .background(Tone.surface, RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp), Arrangement.spacedBy(4.dp)) {
                    Text("브리핑 후 자동 질문 대기", style = Type.strong, color = Tone.text)
                    Text(
                        if (askAfterBriefing) "브리핑이 끝나면 12초간 추가 질문을 들어요."
                        else "브리핑이 끝나면 바로 시계 화면으로 돌아가요.",
                        style = Type.note,
                        color = Tone.secondary,
                    )
                }
                Box(
                    Modifier.height(48.dp)
                        .toggleable(askAfterBriefing, role = Role.Switch, onValueChange = AppPrefs::setAskAfterBriefing)
                        .semantics { contentDescription = "브리핑 후 자동 질문 대기" },
                    Alignment.Center,
                ) {
                    Image(painterResource(if (askAfterBriefing) R.drawable.switch_on else R.drawable.switch_off), null)
                }
            }
        }

        Column(
            Modifier.fillMaxWidth()
                .border(1.dp, Tone.lineStrong, RoundedCornerShape(8.dp))
                .background(Tone.surface, RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Text("야간 모드 시작 시간", style = Type.strong, color = Tone.text)
            Text("선택한 시간부터 아침 알람 전까지 시계가 어둡게 유지돼요.", style = Type.note, color = Tone.secondary)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                NIGHT_OPTIONS.forEach { (hour, label) ->
                    val selected = nightStartHour == hour
                    val shape = RoundedCornerShape(6.dp)
                    Box(
                        Modifier.weight(1f).heightIn(min = 42.dp)
                            .background(if (selected) Tone.text else Color.Transparent, shape)
                            .border(1.dp, if (selected) Tone.text else Tone.lineStrong, shape)
                            .clickable(role = Role.RadioButton) { AppPrefs.setNightStartHour(hour) },
                        Alignment.Center,
                    ) {
                        Text(label, style = Type.strong, color = if (selected) Color.Black else Tone.secondary)
                    }
                }
            }
        }

        SettingsCard(
            title = "알람 소리 미리 듣기",
            detail = "다음 알람 볼륨으로 실제 알람 화면과 소리를 테스트해요.",
            onClick = onPreviewAlarm,
        )

        SettingsCard(
            title = "서버 연결 관리",
            detail = if (connected && serverAddress.isNotBlank()) "연결됨 · $serverAddress" else "서버 주소와 기기 토큰을 연결해 주세요.",
            onClick = onConnect,
        )

        SettingsCard(
            title = "폰 권한 · 배터리 최적화 점검",
            detail = "$checksDone / $checksTotal 항목 완료 · 알람 안정성 확인",
            onClick = onSetup,
        )

        SettingsCard(
            title = "방해 금지 예외 설정",
            detail = "방해 금지 모드에서 Alex 알림·알람을 허용하도록 설정해요.",
            onClick = onDndSettings,
        )

        Gap(8.dp)
        Text("Alex v0.4.6", style = Type.note, color = Tone.muted)
    }
}

@Composable
private fun SettingsCard(title: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .border(1.dp, Tone.lineStrong, RoundedCornerShape(8.dp))
            .background(Tone.surface, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), Arrangement.spacedBy(4.dp)) {
            Text(title, style = Type.strong, color = Tone.text)
            Text(detail, style = Type.note, color = Tone.secondary)
        }
        Text("열기", style = Type.note, color = Tone.text)
    }
}

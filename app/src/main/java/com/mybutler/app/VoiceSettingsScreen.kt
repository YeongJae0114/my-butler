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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val SAMPLE_SPEECH = "안녕하세요, 전담 비서 브리핑 음성 테스트입니다."

/** Lets the owner configure Google AI (Gemini TTS) or Google Cloud TTS directly from the bedside app. */
@Composable
fun VoiceSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speaker = remember(context) { Speaker(context, scope) }
    DisposableEffect(speaker) { onDispose { speaker.close() } }

    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("서버에서 음성 설정을 불러오고 있어요.") }

    var enabled by remember { mutableStateOf(true) }
    var provider by remember { mutableStateOf("GEMINI_TTS") }
    var voiceName by remember { mutableStateOf("Kore") }
    var stylePrompt by remember { mutableStateOf("") }
    var speakingRate by remember { mutableFloatStateOf(1.0f) }
    var keyConfigured by remember { mutableStateOf(false) }
    var monthlyUsed by remember { mutableStateOf(0) }
    var monthlyLimit by remember { mutableStateOf(900_000) }
    var voices by remember {
        mutableStateOf(
            listOf(
                VoiceOption("Kore", "Kore (차분한 여성)"),
                VoiceOption("Aoede", "Aoede (부드러운 여성)"),
                VoiceOption("Charon", "Charon (차분한 남성)"),
                VoiceOption("Fenrir", "Fenrir (묵직한 남성)"),
                VoiceOption("Puck", "Puck (밝은 톤)"),
            ),
        )
    }

    fun applyLoaded(settings: VoiceSettings) {
        enabled = settings.enabled
        provider = settings.provider
        voiceName = settings.voiceName
        stylePrompt = settings.stylePrompt
        speakingRate = settings.speakingRate.coerceIn(0.75f, 1.35f)
        keyConfigured = settings.keyConfigured
        monthlyUsed = settings.monthlyUsedChars
        monthlyLimit = settings.monthlyLimitChars
        if (settings.availableVoices.isNotEmpty()) voices = settings.availableVoices
    }

    LaunchedEffect(Unit) {
        val loaded = Server.voiceSettings()
        loading = false
        if (loaded != null) {
            applyLoaded(loaded)
            note = if (loaded.keyConfigured) {
                "Google TTS 키가 연결되어 있어요."
            } else {
                "서버에 ALEX_TTS_API_KEY가 없어 지금은 휴대폰 기본 음성을 써요."
            }
        } else {
            note = "서버에서 음성 설정을 불러오지 못했어요. 네트워크를 확인해 주세요."
        }
    }

    fun buildUpdate(): VoiceSettingsUpdate {
        val roundedRate = (speakingRate * 20f).roundToInt() / 20.0
        return VoiceSettingsUpdate(enabled, provider, voiceName, stylePrompt.trim(), roundedRate)
    }

    val save = {
        if (!saving && !testing) {
            saving = true
            note = "설정을 저장하고 있어요."
            scope.launch {
                val saved = Server.saveVoiceSettings(buildUpdate())
                saving = false
                if (saved != null) {
                    applyLoaded(saved)
                    note = "음성 설정을 저장했어요."
                } else {
                    note = "저장에 실패했어요. 서버 연결을 확인해 주세요."
                }
            }
        }
    }

    val testPlay = {
        if (!saving && !testing) {
            testing = true
            note = "설정을 반영하고 테스트 음성을 불러오고 있어요."
            scope.launch {
                val saved = Server.saveVoiceSettings(buildUpdate())
                if (saved != null) {
                    applyLoaded(saved)
                    speaker.clearCache()
                    val ok = speaker.speak(SAMPLE_SPEECH)
                    note = if (ok) "테스트 음성을 재생했어요." else "음성 재생에 실패했어요."
                } else {
                    note = "서버에 연결하지 못했어요."
                }
                testing = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = if (wide) 20.dp else 24.dp),
        Arrangement.spacedBy(20.dp),
    ) {
        BackHeader("음성 설정", onBack)

        // Status & Monthly Usage Card
        Column(
            Modifier.fillMaxWidth().border(1.dp, Tone.lineStrong, RoundedCornerShape(8.dp))
                .background(Tone.surface, RoundedCornerShape(8.dp)).padding(16.dp),
            Arrangement.spacedBy(6.dp),
        ) {
            Text(note, style = Type.body, color = Tone.text)
            if (!loading) {
                val usage = String.format(Locale.KOREA, "%,d / %,d자", monthlyUsed, monthlyLimit)
                Text("이번 달 사용량 · $usage", style = Type.note)
            }
        }

        // Enable Google TTS Toggle
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text("Google TTS 음성 사용", style = Type.strong)
                Text(if (enabled) "끄면 휴대폰 기본 음성을 사용해요." else "현재 휴대폰 기본 음성을 사용 중이에요.", style = Type.note)
            }
            Box(
                Modifier.height(48.dp).toggleable(enabled, role = Role.Switch, onValueChange = { enabled = it })
                    .semantics { contentDescription = "Google TTS 음성 사용" },
                Alignment.Center,
            ) {
                Image(painterResource(if (enabled) R.drawable.switch_on else R.drawable.switch_off), null)
            }
        }

        // Provider Selector
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            Text("음성 엔진", style = Type.note)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = "Gemini TTS (AI Studio)",
                    selected = provider == "GEMINI_TTS",
                    modifier = Modifier.weight(1f),
                    onClick = { provider = "GEMINI_TTS" },
                )
                ChoiceChip(
                    label = "Cloud TTS (Chirp3)",
                    selected = provider == "CLOUD_TTS",
                    modifier = Modifier.weight(1f),
                    onClick = { provider = "CLOUD_TTS" },
                )
            }
        }

        // Voice Picker
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            Text("비서 목소리", style = Type.note)
            voices.forEach { option ->
                ChoiceChip(
                    label = option.label,
                    selected = voiceName == option.name,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { voiceName = option.name },
                )
            }
        }

        // Style Prompt (Gemini TTS) or Speaking Rate Slider (Cloud TTS)
        if (provider == "GEMINI_TTS") {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Text("낭독 스타일 지시 (Gemini TTS)", style = Type.note)
                BasicTextField(
                    value = stylePrompt,
                    onValueChange = { if (it.length <= 200) stylePrompt = it },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "낭독 스타일 지시" },
                    textStyle = Type.body.copy(color = Tone.text),
                    cursorBrush = SolidColor(Tone.text),
                    decorationBox = { field ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            Alignment.CenterStart,
                        ) {
                            if (stylePrompt.isEmpty()) {
                                Text("예: 차분하고 정중한 전담 비서 톤으로 읽어 주세요.", style = Type.note)
                            }
                            field()
                        }
                    },
                )
            }
        } else {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                val formattedRate = String.format(Locale.US, "%.2fx", (speakingRate * 20f).roundToInt() / 20f)
                Text("말하기 속도 · $formattedRate", style = Type.note)
                Slider(
                    value = speakingRate,
                    onValueChange = { speakingRate = it },
                    valueRange = 0.75f..1.35f,
                    colors = SliderDefaults.colors(
                        thumbColor = Tone.text,
                        activeTrackColor = Tone.text,
                        inactiveTrackColor = Tone.lineStrong,
                    ),
                )
            }
        }

        // Action Buttons
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            PressButton(
                label = if (testing) "재생 중" else "테스트 듣기",
                modifier = Modifier.weight(1f),
                onClick = testPlay,
            )
            PressButton(
                label = if (saving) "저장 중" else "저장",
                modifier = Modifier.weight(1f),
                primary = true,
                onClick = save,
            )
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val borderColor = if (selected) Tone.text else Tone.lineStrong
    val bgColor = if (selected) Tone.elevated else Color.Transparent
    Box(
        modifier.heightIn(min = 48.dp)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .background(bgColor, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        Alignment.CenterStart,
    ) {
        Text(
            text = if (selected) "✓  $label" else label,
            style = if (selected) Type.strong else Type.body,
            color = if (selected) Tone.text else Tone.secondary,
        )
    }
}

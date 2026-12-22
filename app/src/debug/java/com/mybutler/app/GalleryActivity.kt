package com.mybutler.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.ZonedDateTime

/** Every screen of the design with made-up data, so screens without a working feature behind them can be seen too. Debug builds only. */
class GalleryActivity : ComponentActivity() {
    private var shown by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fillScreen()
        onNewIntent(intent)
        setContent {
            MaterialTheme(darkColorScheme(primary = Tone.text)) {
                val screen = shown
                if (screen == null) {
                    LazyColumn(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(horizontal = 24.dp)) {
                        item { Text("화면 모음 · 숫자와 뉴스는 모두 예시입니다", Modifier.padding(vertical = 24.dp), style = Type.body) }
                        itemsIndexed(SAMPLES) { index, (name, _) ->
                            Box(Modifier.fillMaxWidth().lineAbove().clickable { shown = index }.heightIn(min = 48.dp), Alignment.CenterStart) { Text(name, style = Type.strong) }
                        }
                    }
                } else {
                    key(screen) { SAMPLES[screen].second() }
                }
                BackHandler(shown != null) { shown = null }
            }
        }
    }

    /** `adb shell am start -n com.mybutler.app/.GalleryActivity --ei screen 3` */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shown = intent.getIntExtra("screen", -1).takeIf { it in SAMPLES.indices }
    }
}

private val TUESDAY = ZonedDateTime.parse("2026-12-22T16:42:00+09:00[Asia/Seoul]")
private val MORNING = ZonedDateTime.parse("2026-12-23T07:00:00+09:00[Asia/Seoul]")
private const val BASIS = "미국 장 마감 전 · 오늘 05:00 기준"
private val WATCHED = listOf(Quote("KOSPI", "4,120.35", 0.8f), Quote("NASDAQ", "23,840.12", 0.4f), Quote("USD/KRW", "1,452.30", -0.3f), Quote("NVDA", "\$184.20", 3.2f))
private val INDEXES = MarketFocus(BASIS, listOf(Quote("S&P 500", "6,892.10", 0.3f), Quote("NASDAQ", "23,840.12", 0.4f), Quote("DOW", "48,310.77", 0.2f), Quote("USD/KRW", "1,452.30", -0.3f)))
private val WEATHER = WeatherFocus(
    "서울 · 07:00 기준", listOf("지금" to "-2° · 체감 -7°", "최저 / 최고" to "-3° / 6°", "어제보다" to "+4°", "비" to "15–18시 · 70%", "미세먼지" to "나쁨"), "Open-Meteo · CAMS",
)
private val NVIDIA = StockFocus(
    "NVDA", "\$184.20", 3.2f,
    listOf(99.2f, 106.5f, 101f, 111.9f, 104.7f, 88.3f, 77.4f, 82.9f, 66.5f, 55.6f, 61f, 46.5f, 51.9f, 37.4f, 26.5f, 33.8f, 19.2f, 22.9f, 10.1f, 1f)
        .map { 184.2f - (it - 1f) * 0.25f }.zipWithNext { open, close -> Candle(open, maxOf(open, close) + 1.2f, minOf(open, close) - 1.4f, close) },
    "11.24", "12.22", "12월 22일 마감 기준",
)
private val CHIPS = NewsFocus("새 칩 주문, 예상보다 늘어", "주요 고객사가 내년 물량을 앞당겨 주문하고 있습니다.", "뉴스 출처", "2시간 전", WATCHED[3])
private val WEEKDAYS = DayOfWeek.entries.take(5).toSet()
private val ALARMS = listOf(Alarm(1, 7, 0, WEEKDAYS), Alarm(2, 8, 30, DayOfWeek.entries.drop(5).toSet()), Alarm(3, 6, 10, enabled = false))
private val ASKING = Talk(Core.Listening, "듣고 있어요", "엔비디아 왜", typing = true, seconds = 12)

@Composable
private fun Clock(now: ZonedDateTime = TUESDAY, next: ZonedDateTime? = MORNING, night: Boolean = false, market: Market = Market("Market closed", BASIS, WATCHED), problem: SetupCheck? = null) =
    IdleScreen(now, next, night, market, problem, {}, {}, {})

@Composable
private fun Say(talk: Talk) = TalkScreen(talk, MORNING, TUESDAY, {}) {}

@Composable
private fun List(alarms: List<Alarm>, next: ZonedDateTime? = MORNING) = AlarmsScreen(alarms, next, TUESDAY, {}, { _, _ -> }, {}, {})

private fun checks(vararg done: Boolean) = listOf("전체 화면 알림", "배터리 최적화 제외", "정확한 알람", "알림").mapIndexed { index, name -> SetupCheck(name, done[index], "알림이 꺼져 있어요", "이대로면 내일 아침에 깨워드리지 못해요.", Intent()) }

private val SAMPLES: List<Pair<String, @Composable () -> Unit>> = listOf(
    "시계, 낮" to { Clock() },
    "시계, 밤" to { Clock(MORNING.withHour(2).withMinute(10), night = true) },
    "시계, 알람 없음" to { Clock(next = null) },
    "시계, 시황을 가져오지 못함" to { Clock(market = Market("", "지금은 새로 가져오지 못해요 · 어제 05:00 기준", WATCHED.map { it.copy(change = null) })) },
    "시계, 휴장일" to { Clock(TUESDAY.withDayOfMonth(25).withHour(10).withMinute(8), market = Market("Market holiday", "성탄절 휴장 · 직전 마감 기준", WATCHED)) },
    "시계, 폰 설정 확인" to { Clock(problem = checks(false, false, false, false)[0]) },
    "알람 울림" to { RingingScreen(MORNING, false, {}, {}) },
    "브리핑, 날씨" to { BriefingScreen(1, 8, "07:01", "오늘 비 소식이\n있습니다", WEATHER, {}, {}, {}) },
    "브리핑, 시장" to { BriefingScreen(2, 8, "07:01", "간밤 미국 증시는\n소폭 오르고 있습니다.", INDEXES, {}, {}, {}) },
    "브리핑, 내 종목" to { BriefingScreen(4, 8, "07:02", "엔비디아는\n3.2%대 상승했습니다.", NVIDIA, {}, {}, {}) },
    "브리핑, 소식" to { BriefingScreen(5, 8, "07:03", "새 칩 주문이\n크게 늘었습니다.", CHIPS, {}, {}, {}) },
    "브리핑, 휴장일" to { BriefingScreen(2, 4, "07:01", "오늘은 성탄절이라\n시장이 모두 쉽니다.", NewsFocus("연휴 뒤에 볼 경제 소식", "다음 거래일은 월요일입니다.", "뉴스 출처", "어제"), {}, {}, {}) },
    "브리핑 뒤 질문 대기" to { Say(Talk(Core.Listening, "듣고 있어요", "더 궁금한 점이\n있으신가요?", "“엔비디아 왜 올랐어?”처럼 물어보세요.", seconds = 12, buttons = listOf("괜찮아요"))) },
    "듣는 중" to { Say(ASKING) },
    "생각하는 중" to { Say(Talk(Core.Thinking, "찾아보고 있어요", "엔비디아 왜 올랐어?")) },
    "답변, 종목 차트" to { AnswerScreen("엔비디아 어때?", "엔비디아는\n3.2%대 상승했습니다.", NVIDIA, {}, {}) },
    "답변, 뉴스" to { AnswerScreen("왜 올랐어?", "새 칩 주문이 늘었다는\n소식이 컸습니다.", CHIPS, {}, {}) },
    "답변, 시황" to { AnswerScreen("시장 어때?", "미국 증시는\n소폭 오르고 있습니다.", INDEXES, {}, {}) },
    "못 알아들었을 때" to { Say(Talk(Core.Listening, "듣고 있어요", "잘 못 들었어요.\n다시 말씀해 주시겠어요?", seconds = 12)) },
    "답이 늦을 때" to { Say(Talk(Core.Thinking, "찾아보고 있어요", "조금 더\n걸리고 있어요", "찾는 대로 말씀드릴게요.")) },
    "안내, 인터넷 끊김" to { Say(OFFLINE) },
    "안내, 하루 50회" to { Say(DAILY_LIMIT) },
    "안내, 월 3,000원 예산" to { Say(monthlyLimit(ZonedDateTime.now())) },
    "안내, 마이크 미허용" to { Say(NO_MICROPHONE) },
    "알람 목록" to { List(ALARMS) },
    "알람이 하나도 없음" to { List(emptyList(), null) },
    "알람이 모두 꺼짐" to { List(ALARMS.map { it.copy(enabled = false) }, null) },
    "알람 수정" to {
        var draft by remember { mutableStateOf(ALARMS[0]) }
        AlarmEditor(draft, { draft = it }, {}, {}, {})
    },
    "알람 삭제 확인" to { List(ALARMS); DeleteSheet(ALARMS[0], TUESDAY, {}, {}) },
    "첫 실행" to { WelcomeScreen(checks(false, false, false, false)) {} },
    "처음 준비, 항목 남음" to { SetupScreen(checks(false, false, true, true), {}, {}, {}) },
    "처음 준비, 모두 끝남" to { SetupScreen(checks(true, true, true, true), {}, {}, {}) },
)

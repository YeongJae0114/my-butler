package com.mybutler.app

import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerTest {
    private val now = ZonedDateTime.parse("2026-12-23T10:07:00+09:00[Asia/Seoul]")

    private fun answer(session: String, kospiAt: String, dollar: String = "null") = MarketAnswer.fromJson(
        """{"session":"$session","quotes":[
            {"name":"KOSPI","currency":null,"price":4120.35,"changePct":0.8,"asOf":"$kospiAt"},
            {"name":"NVDA","currency":"USD","price":184.2,"changePct":-3.2,"asOf":"2026-12-23T01:05:00Z"},
            {"name":"USD/KRW","currency":null,"price":$dollar,"changePct":null,"asOf":null}]}""",
    )

    @Test
    fun `shows real prices and a dash for what is not known`() {
        val market = answer("KR_OPEN", "2026-12-23T01:05:00Z").market(now)
        assertEquals(listOf(Quote("KOSPI", "4,120.35", 0.8f), Quote("NVDA", "$184.20", -3.2f), Quote("USD/KRW", "—", null)), market.quotes)
        assertEquals("KR market open", market.state)
        assertEquals("오늘 10:05 기준", market.basis)
    }

    @Test
    fun `an old price keeps no change and names its time`() {
        val partly = answer("KR_OPEN", "2026-12-23T00:30:00Z").market(now)
        assertEquals(Quote("KOSPI", "4,120.35", null), partly.quotes[0])
        val later = answer("CLOSED", "2026-12-23T01:05:00Z").market(now.plusDays(1))
        assertEquals("", later.state)
        assertEquals("지금은 새로 가져오지 못해요 · 어제 10:05 기준", later.basis)
        assertEquals(listOf(null, null, null), later.quotes.map { it.change })
    }

    @Test
    fun `reads the briefing the server sends`() {
        val briefing = Briefing.fromJson(
            """{"date":"2026-12-23","parts":[
                {"step":0,"caption":"날씨","speech":"안녕하세요.","focus":{"type":"weather","basis":"수원 · 06:30 기준","source":"Open-Meteo","rows":[{"label":"지금","value":"-2°"}]}},
                {"step":2,"caption":"현대차","speech":"현대차입니다.","focus":{"type":"stock","basis":"12월 22일 마감 기준",
                 "quotes":[{"name":"현대차","currency":"KRW","price":271500,"changePct":1.1,"asOf":"2026-12-22T21:15:00Z"}],
                 "candles":[{"date":"2026-12-21","open":268000,"high":270000,"low":266500,"close":268500},{"date":"2026-12-22","open":268500,"high":272000,"low":268000,"close":271500}],
                 "title":null,"body":null,"source":null,"publishedAt":null}},
                {"step":3,"caption":"소식","speech":"소식입니다.","focus":{"type":"news","basis":null,"quotes":null,"candles":null,
                 "title":"제목","body":"","source":"한경 증권","publishedAt":"2026-12-22T22:30:00Z"}},
                {"step":4,"caption":"끝","speech":"끝.","focus":{"type":"later"}}]}""",
            now,
        )
        assertEquals(now.toLocalDate(), briefing.date)
        assertEquals(WeatherFocus("수원 · 06:30 기준", listOf("지금" to "-2°"), "Open-Meteo"), briefing.parts[0].focus)
        assertEquals(
            StockFocus("현대차", "271,500원", 1.1f, listOf(Candle(268000f, 270000f, 266500f, 268500f), Candle(268500f, 272000f, 268000f, 271500f)), "12.21", "12.22", "12월 22일 마감 기준"),
            briefing.parts[1].focus,
        )
        assertEquals(NewsFocus("제목", "", "한경 증권", "2시간 전"), briefing.parts[2].focus)
        assertNull(briefing.parts[3].focus)
    }

    @Test
    fun `asks with what was said before and reads the reply`() {
        val sent = JSONObject(questionJson("왜 올랐어?", List(6) { Exchange("질문 $it", "답 $it") }))
        assertEquals("왜 올랐어?", sent.getString("question"))
        assertEquals(listOf("질문 2", "질문 3", "질문 4", "질문 5"), sent.getJSONArray("previous").objects().map { it.getString("question") })

        assertEquals(Reply("DAILY_LIMIT", null, null), Reply.fromJson("""{"state":"DAILY_LIMIT","answer":null,"focus":null}""", now))
        assertEquals(Reply("ANSWERED", "네.", null), Reply.fromJson("""{"state":"ANSWERED","answer":"네.","focus":null}""", now))
    }

    @Test
    fun `sends the token over https only`() {
        assertEquals("https://example.com", serverAddress(" example.com/ "))
        assertEquals("https://example.com:8443", serverAddress("https://example.com:8443"))
        assertNull(serverAddress("http://example.com"))
        assertNull(serverAddress("https://example.com/path"))
        assertNull(serverAddress(""))
    }

    @Test
    fun `reads weather summary and detects spoken briefing commands`() {
        val withWeather = MarketAnswer.fromJson(
            """{"session":"KR_OPEN","quotes":[],"weather":{"place":"서울 동작구","currentTemp":3,"lowTemp":-2,"highTemp":7,"summary":"서울 동작구 3° · -2° / 7°"}}""",
        ).market(now)
        assertEquals("서울 동작구 3° · -2° / 7°", withWeather.weather)
        org.junit.Assert.assertTrue(isBriefingCommand("오늘 브리핑 해줘"))
        org.junit.Assert.assertTrue(isBriefingCommand("오늘 브리핑"))
        org.junit.Assert.assertFalse(isBriefingCommand("엔비디아 어때"))
    }

    @Test
    fun `parses wav pcm header and trims leading silence`() {
        val sampleRate = 24_000
        val pcm = ByteArray(2000) // 1000 samples: first 600 silent, then audible
        pcm[1200] = 0xE8.toByte() // 1000 little-endian
        pcm[1201] = 0x03.toByte()
        val wav = java.nio.ByteBuffer.allocate(44 + pcm.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + pcm.size)
            .put("WAVE".toByteArray())
            .put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(pcm.size)
            .put(pcm)
            .array()

        val parsed = parseWavPcm(wav)
        org.junit.Assert.assertNotNull(parsed)
        assertEquals(24_000, parsed!!.sampleRate)
        assertEquals(1, parsed.channels)
        assertEquals(44, parsed.dataOffset)
        assertEquals(2000, parsed.dataLength)

        val trimmed = trimLeadingSilenceOffset(wav, parsed)
        org.junit.Assert.assertTrue(trimmed > 44)
        org.junit.Assert.assertTrue(trimmed < 44 + 1200)
        assertNull(parseWavPcm("not a wav".toByteArray()))
        assertEquals((sampleRate * 350 / 1000) * 2, buildWarmupDither(sampleRate, 1, 350).size)
    }
}

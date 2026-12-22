package com.mybutler.app

import java.time.ZonedDateTime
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
    fun `sends the token over https only`() {
        assertEquals("https://example.com", serverAddress(" example.com/ "))
        assertEquals("https://example.com:8443", serverAddress("https://example.com:8443"))
        assertNull(serverAddress("http://example.com"))
        assertNull(serverAddress("https://example.com/path"))
        assertNull(serverAddress(""))
    }
}

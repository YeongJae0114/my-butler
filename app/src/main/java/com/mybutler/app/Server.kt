package com.mybutler.app

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** The owner's own backend. Its address and token are typed in once and kept on the phone, never in the APK. */
object Server {
    private const val ADDRESS = "address"
    private const val TOKEN = "token"

    enum class Result { Ok, Refused, Unreachable }

    private lateinit var prefs: SharedPreferences
    private val answer = MutableStateFlow<MarketAnswer?>(null)
    val market: StateFlow<MarketAnswer?> = answer.asStateFlow()
    private val connection = MutableStateFlow(false)

    /** False until an address and token have worked, and again once the server refuses the token. */
    val connected: StateFlow<Boolean> = connection.asStateFlow()
    val address: String get() = prefs.getString(ADDRESS, "")!!

    fun init(app: Context) {
        // Like the alarms, readable before the first unlock: the app may be started that early.
        prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("server", Context.MODE_PRIVATE)
        connection.value = prefs.contains(TOKEN)
    }

    /** Keeps the address and token only when they work. */
    suspend fun connect(address: String, token: String): Result {
        val result = load(address, token)
        if (result == Result.Ok) prefs.edit().putString(ADDRESS, address).putString(TOKEN, token).apply()
        return result
    }

    suspend fun refresh() {
        val token = prefs.getString(TOKEN, null) ?: return
        load(address, token)
    }

    private suspend fun load(address: String, token: String): Result = try {
        val (code, body) = withContext(Dispatchers.IO) { get("$address/api/alex/market", token) }
        when (code) {
            200 -> { answer.value = MarketAnswer.fromJson(body); connection.value = true; Result.Ok }
            401 -> { connection.value = false; Result.Refused }
            else -> { Log.w("Server", "Market prices: HTTP $code"); Result.Unreachable }
        }
    } catch (exception: IOException) {
        Log.w("Server", "Market prices could not be loaded", exception)
        Result.Unreachable
    } catch (exception: JSONException) {
        // Some other website answered.
        Log.w("Server", "The answer is not from Alex's server", exception)
        Result.Unreachable
    }

    private fun get(url: String, token: String): Pair<Int, String> {
        val request = URL(url).openConnection() as HttpURLConnection
        try {
            request.connectTimeout = 10_000
            // The server may have to ask for four prices first, one after the other.
            request.readTimeout = 40_000
            // The token must not follow a redirect to another address.
            request.instanceFollowRedirects = false
            request.setRequestProperty("Authorization", "Bearer $token")
            val code = request.responseCode
            return code to if (code == 200) request.inputStream.bufferedReader().use { it.readText() } else ""
        } finally {
            request.disconnect()
        }
    }
}

/** "https://example.com" from what was typed, or null. Only https, because the token goes along. */
fun serverAddress(typed: String): String? {
    val text = typed.trim().trimEnd('/').let { if ("://" in it) it else "https://$it" }
    return text.takeIf { Regex("https://[A-Za-z0-9.-]+(:[0-9]{1,5})?", RegexOption.IGNORE_CASE).matches(it) }
}

data class ServerQuote(val name: String, val currency: String?, val price: Double?, val change: Float?, val asOf: Instant?)

/** The prices as the server sent them; [market] puts them into words for the moment they are looked at. */
data class MarketAnswer(val session: String, val quotes: List<ServerQuote>) {
    fun market(now: ZonedDateTime): Market {
        val known = quotes.mapNotNull { it.asOf }
        val newest = known.maxOrNull()?.atZone(now.zone)
        val fresh = newest != null && !newest.isOld(now)
        val basis = when {
            newest == null -> "시황을 가져오지 못했어요"
            !fresh -> "지금은 새로 가져오지 못해요 · ${momentText(newest, now)} 기준"
            session == "KR_OPEN" || session == "US_OPEN" -> "${momentText(newest, now)} 기준"
            session == "HOLIDAY" -> "한국 휴장 · 직전 마감 기준"
            else -> "직전 마감 기준"
        }
        val state = if (!fresh) "" else when (session) {
            "KR_OPEN" -> "KR market open"
            "US_OPEN" -> "US market open"
            "HOLIDAY" -> "Market holiday"
            else -> "Market closed"
        }
        return Market(state, basis, quotes.map { quote ->
            // A change belongs to its day: next to an old price it would be wrong.
            Quote(quote.name, priceText(quote.price, quote.currency), quote.change.takeIf { quote.asOf?.atZone(now.zone)?.isOld(now) == false })
        })
    }

    private fun ZonedDateTime.isOld(now: ZonedDateTime) = Duration.between(this, now) > Duration.ofMinutes(15)

    companion object {
        fun fromJson(text: String): MarketAnswer {
            val json = JSONObject(text)
            val quotes = json.getJSONArray("quotes")
            return MarketAnswer(json.getString("session"), (0 until quotes.length()).map { index ->
                val quote = quotes.getJSONObject(index)
                fun <T> read(key: String, get: (String) -> T): T? = if (quote.isNull(key)) null else get(key)
                ServerQuote(
                    quote.getString("name"), read("currency", quote::getString), read("price", quote::getDouble),
                    read("changePct", quote::getDouble)?.toFloat(), read("asOf", quote::getString)?.let(Instant::parse),
                )
            })
        }
    }
}

fun priceText(price: Double?, currency: String?): String =
    if (price == null) "—" else (if (currency == "USD") "$" else "") + "%,.2f".format(Locale.ROOT, price)

/** "오늘 05:00", "어제 05:00", or "12월 20일 05:00". */
fun momentText(moment: ZonedDateTime, now: ZonedDateTime): String {
    val day = when (moment.toLocalDate()) {
        now.toLocalDate() -> "오늘"
        now.toLocalDate().minusDays(1) -> "어제"
        else -> "${moment.monthValue}월 ${moment.dayOfMonth}일"
    }
    return "$day ${clockText(moment.hour, moment.minute)}"
}

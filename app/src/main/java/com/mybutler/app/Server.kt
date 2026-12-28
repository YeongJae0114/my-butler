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
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The owner's own backend. Its address and token are typed in once and kept on the phone, never in the APK. */
object Server {
    private const val ADDRESS = "address"
    private const val TOKEN = "token"
    private const val HEARD_ON = "heard_on"

    enum class Result { Ok, Refused, Unreachable }

    private lateinit var prefs: SharedPreferences
    private val answer = MutableStateFlow<MarketAnswer?>(null)
    val market: StateFlow<MarketAnswer?> = answer.asStateFlow()
    private val connection = MutableStateFlow(false)
    private val loading = Mutex()
    private val cachedBriefing = MutableStateFlow<Briefing?>(null)
    val lastBriefing: StateFlow<Briefing?> = cachedBriefing.asStateFlow()
    private val speechCache = ConcurrentHashMap<String, ByteArray>()
    private val speechLocks = ConcurrentHashMap<String, Mutex>()
    private var latest: Briefing? = null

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

    /** Today's briefing, or null when it cannot be had. A second caller waits for the first instead of asking again. */
    suspend fun briefing(forceRefresh: Boolean = false): Briefing? = loading.withLock {
        val token = prefs.getString(TOKEN, null) ?: return null
        val now = ZonedDateTime.now()
        if (!forceRefresh) {
            latest?.takeIf { it.date == now.toLocalDate() }?.let { return it }
        }
        // On the first call of a day the server may have to write it first.
        val path = if (forceRefresh) "briefing?refresh=true" else "briefing"
        val result = load(address, token, path, 90_000) {
            latest = Briefing.fromJson(it, now)
            cachedBriefing.value = latest
        }
        latest.takeIf { result == Result.Ok }
    }

    /** Null when the server cannot be reached. */
    suspend fun ask(question: String, previous: List<Exchange>, now: ZonedDateTime): Reply? {
        val token = prefs.getString(TOKEN, null) ?: return null
        var reply: Reply? = null
        load(address, token, "ask", 90_000, questionJson(question, previous)) { reply = Reply.fromJson(it, now) }
        return reply
    }

    /** The voice for [text] as WAV (Gemini TTS) or MP3 (Cloud TTS), or null when the phone has to speak itself. */
    suspend fun speech(text: String): ByteArray? {
        speechCache[text]?.let { return it }
        val token = prefs.getString(TOKEN, null) ?: return null
        val lock = speechLocks.computeIfAbsent(text) { Mutex() }
        return lock.withLock {
            speechCache[text]?.let { return@withLock it }
            try {
                val (code, audio) = withContext(Dispatchers.IO) {
                    request("$address/api/alex/speech", token, 25_000, JSONObject().put("text", text).toString())
                }
                audio.takeIf { code == 200 }?.also {
                    if (speechCache.size >= 32) speechCache.clear()
                    speechCache[text] = it
                }
            } catch (exception: IOException) {
                Log.w("Server", "No voice from the server", exception)
                null
            }
        }
    }

    fun clearSpeechCache() = speechCache.clear()

    /** Pre-fetches today's briefing text and its opening voice audio so playback starts immediately. */
    suspend fun prefetchBriefing(partsCount: Int = 1) {
        val loaded = briefing() ?: return
        loaded.parts.take(partsCount).forEach { part ->
            if (!speechCache.containsKey(part.speech)) {
                speech(part.speech)
            }
        }
    }

    /** Current server-side TTS settings for this bedside phone, or null if unreachable. */
    suspend fun voiceSettings(): VoiceSettings? {
        val token = prefs.getString(TOKEN, null) ?: return null
        var loaded: VoiceSettings? = null
        load(address, token, "voice-settings", 15_000) { loaded = VoiceSettings.fromJson(it) }
        return loaded
    }

    /** Saves updated TTS settings to the server and returns the persisted values, or null on failure. */
    suspend fun saveVoiceSettings(update: VoiceSettingsUpdate): VoiceSettings? {
        val token = prefs.getString(TOKEN, null) ?: return null
        var saved: VoiceSettings? = null
        load(address, token, "voice-settings", 15_000, update.toJson(), method = "PUT") { saved = VoiceSettings.fromJson(it) }
        if (saved != null) speechCache.clear()
        return saved
    }

    /** Only the first alarm of a morning is followed by the briefing. */
    fun briefingDue(now: ZonedDateTime) =
        connected.value && now.hour in 4..11 && prefs.getString(HEARD_ON, null) != now.toLocalDate().toString()

    fun briefingHeard(now: ZonedDateTime) = prefs.edit().putString(HEARD_ON, now.toLocalDate().toString()).apply()

    // The server may have to ask for four prices first, one after the other.
    private suspend fun load(address: String, token: String) =
        load(address, token, "market", 40_000) { answer.value = MarketAnswer.fromJson(it) }

    private suspend fun load(
        address: String, token: String, what: String, timeoutMs: Int, send: String? = null, method: String? = null, keep: (String) -> Unit,
    ): Result = try {
        val (code, body) = withContext(Dispatchers.IO) { request("$address/api/alex/$what", token, timeoutMs, send, method) }
        when (code) {
            200 -> { keep(body.decodeToString()); connection.value = true; Result.Ok }
            401 -> { connection.value = false; Result.Refused }
            else -> { Log.w("Server", "$what: HTTP $code"); Result.Unreachable }
        }
    } catch (exception: IOException) {
        Log.w("Server", "$what could not be loaded", exception)
        Result.Unreachable
    } catch (exception: JSONException) {
        // Some other website answered.
        Log.w("Server", "The answer is not from Alex's server", exception)
        Result.Unreachable
    }

    /** @param send JSON body to send; without it this only reads */
    private fun request(url: String, token: String, timeoutMs: Int, send: String?, method: String? = null): Pair<Int, ByteArray> {
        val request = URL(url).openConnection() as HttpURLConnection
        try {
            request.connectTimeout = 10_000
            request.readTimeout = timeoutMs
            // The token must not follow a redirect to another address.
            request.instanceFollowRedirects = false
            request.requestMethod = method ?: if (send != null) "POST" else "GET"
            request.setRequestProperty("Authorization", "Bearer $token")
            if (send != null) {
                request.doOutput = true
                request.setRequestProperty("Content-Type", "application/json")
                request.outputStream.use { it.write(send.encodeToByteArray()) }
            }
            val code = request.responseCode
            return code to if (code == 200) request.inputStream.use { it.readBytes() } else ByteArray(0)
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

data class ServerQuote(val name: String, val currency: String?, val price: Double?, val change: Float?, val asOf: Instant?) {
    fun shown(withChange: Boolean = true) = Quote(name, priceText(price, currency), change.takeIf { withChange })

    companion object {
        fun fromJson(quote: JSONObject): ServerQuote {
            fun <T> read(key: String, get: (String) -> T): T? = if (quote.isNull(key)) null else get(key)
            return ServerQuote(
                quote.getString("name"), read("currency", quote::getString), read("price", quote::getDouble),
                read("changePct", quote::getDouble)?.toFloat(), read("asOf", quote::getString)?.let(Instant::parse),
            )
        }
    }
}

fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)

/** The prices as the server sent them; [market] puts them into words for the moment they are looked at. */
data class MarketAnswer(val session: String, val quotes: List<ServerQuote>, val weatherSummary: String? = null) {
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
            quote.shown(withChange = quote.asOf?.atZone(now.zone)?.isOld(now) == false)
        }, weather = weatherSummary)
    }

    private fun ZonedDateTime.isOld(now: ZonedDateTime) = Duration.between(this, now) > Duration.ofMinutes(15)

    companion object {
        fun fromJson(text: String): MarketAnswer {
            val json = JSONObject(text)
            val weather = json.optJSONObject("weather")?.optString("summary")?.takeIf { it.isNotBlank() }
            return MarketAnswer(json.getString("session"), json.getJSONArray("quotes").objects().map(ServerQuote::fromJson), weather)
        }
    }
}

fun priceText(price: Double?, currency: String?): String = when {
    price == null -> "—"
    currency == "KRW" -> "%,.0f원".format(Locale.ROOT, price)
    else -> (if (currency == "USD") "$" else "") + "%,.2f".format(Locale.ROOT, price)
}

/** "오늘 05:00", "어제 05:00", or "12월 20일 05:00". */
fun momentText(moment: ZonedDateTime, now: ZonedDateTime): String {
    val day = when (moment.toLocalDate()) {
        now.toLocalDate() -> "오늘"
        now.toLocalDate().minusDays(1) -> "어제"
        else -> "${moment.monthValue}월 ${moment.dayOfMonth}일"
    }
    return "$day ${clockText(moment.hour, moment.minute)}"
}

data class VoiceOption(val name: String, val label: String)

data class VoiceSettings(
    val enabled: Boolean,
    val provider: String,
    val voiceName: String,
    val stylePrompt: String,
    val speakingRate: Float,
    val keyConfigured: Boolean,
    val monthlyUsedChars: Int,
    val monthlyLimitChars: Int,
    val availableVoices: List<VoiceOption>,
) {
    companion object {
        fun fromJson(text: String): VoiceSettings {
            val json = JSONObject(text)
            val voices = if (json.has("availableVoices") && !json.isNull("availableVoices")) {
                json.getJSONArray("availableVoices").objects().map {
                    VoiceOption(it.getString("name"), it.getString("label"))
                }
            } else {
                listOf(VoiceOption("Kore", "Kore (통일 비서 음성)"))
            }
            return VoiceSettings(
                enabled = json.optBoolean("enabled", true),
                provider = json.optString("provider", "GEMINI_TTS"),
                voiceName = json.optString("voiceName", "Kore"),
                stylePrompt = if (json.isNull("stylePrompt")) "" else json.optString("stylePrompt", ""),
                speakingRate = json.optDouble("speakingRate", 1.0).toFloat(),
                keyConfigured = json.optBoolean("keyConfigured", false),
                monthlyUsedChars = json.optInt("monthlyUsedChars", 0),
                monthlyLimitChars = json.optInt("monthlyLimitChars", 900_000),
                availableVoices = voices,
            )
        }
    }
}

data class VoiceSettingsUpdate(
    val enabled: Boolean,
    val provider: String,
    val voiceName: String,
    val stylePrompt: String?,
    val speakingRate: Double,
) {
    fun toJson(): String = JSONObject()
        .put("enabled", enabled)
        .put("provider", provider)
        .put("voiceName", voiceName)
        .put("stylePrompt", stylePrompt?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        .put("speakingRate", speakingRate)
        .toString()
}

package com.rabbitos3.launcher.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WebSnippet(
    val title: String,
    val body: String,
    val source: String
)

data class FreeWebSearchResult(
    val query: String,
    val snippets: List<WebSnippet>,
    val sources: List<String>
) {
    val hasResults: Boolean get() = snippets.isNotEmpty()

    fun toCompactPromptContext(maxChars: Int = 1_400): String {
        if (snippets.isEmpty()) return ""
        return buildString {
            appendLine("=== RESULTADOS DE INTERNET EN VIVO (Búsqueda: \"$query\") ===")
            for (s in snippets) {
                val line = "- [${s.source}] ${s.title}: ${s.body}"
                if (length + line.length + 2 > maxChars) break
                appendLine(line)
            }
            appendLine("Usa estos datos reales y actuales para responder con naturalidad. No inventes datos que contradigan esta información.")
        }.trim()
    }
}

/**
 * 100% free, zero-API-key live internet researcher for Justin's offline/local models
 * and autonomous background learning when Wi-Fi is available.
 * Sources:
 * - Open-Meteo (live weather & forecast)
 * - DuckDuckGo HTML Lite + Instant Answer API (general web search, news, prices, sports, tech)
 * - Wikipedia ES / EN REST & Search API (encyclopedic & factual summaries)
 * - Direct URL reader (clean text extraction when user pastes a link)
 */
class FreeWebResearcher {

    fun shouldSearchWeb(userText: String): Boolean {
        val text = userText.trim()
        if (text.length < 4) return false
        if (URL_REGEX.containsMatchIn(text)) return true
        val lower = text.lowercase()
        if (EXPLICIT_SEARCH_PATTERNS.any { it.containsMatchIn(lower) }) return true
        if (LIVE_INFO_PATTERNS.any { it.containsMatchIn(lower) }) return true
        return false
    }

    fun buildCleanQuery(userText: String): String {
        val stripped = userText.trim()
            .replace(Regex("^(?:justin[,\\s]+)?(?:por favor[,\\s]+)?(?:busca|búscame|buscame|investiga|averigua|consulta|checa|dime|qué sabes de|que sabes de)\\s+(?:en internet|en google|en la web|sobre|acerca de)?\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .trimEnd('?', '!', '.')
        return stripped.ifBlank { userText.trim() }.take(140)
    }

    suspend fun searchLiveWeb(rawQuery: String): FreeWebSearchResult = withContext(Dispatchers.IO) {
        val urlMatch = URL_REGEX.find(rawQuery)
        if (urlMatch != null) {
            val url = urlMatch.value.trimEnd('.', ',', ')', ']')
            val pageSnippet = fetchCleanUrlSummary(url)
            if (pageSnippet != null) {
                return@withContext FreeWebSearchResult(
                    query = url,
                    snippets = listOf(pageSnippet),
                    sources = listOf(pageSnippet.source)
                )
            }
        }

        val query = buildCleanQuery(rawQuery)
        val snippets = mutableListOf<WebSnippet>()
        val sources = LinkedHashSet<String>()

        // 1. Live weather via Open-Meteo (fast, exact, no key)
        if (WEATHER_REGEX.containsMatchIn(rawQuery.lowercase())) {
            fetchWeatherSnippet(query)?.let { w ->
                snippets.add(w)
                sources.add(w.source)
            }
        }

        // 2. DuckDuckGo HTML search (real live web snippets)
        val ddgWeb = fetchDuckDuckGoHtml(query, maxItems = 4)
        for (item in ddgWeb) {
            snippets.add(item)
            sources.add(item.source)
        }

        // 3. DuckDuckGo Instant Answer API (helpful for quick facts/entities)
        if (snippets.size < 3) {
            fetchDuckDuckGoInstant(query)?.let { instant ->
                snippets.add(instant)
                sources.add(instant.source)
            }
        }

        // 4. Wikipedia ES (and EN fallback) for solid encyclopedic context
        if (snippets.size < 4) {
            fetchWikipediaSummary(query, lang = "es")?.let { wiki ->
                snippets.add(wiki)
                sources.add(wiki.source)
            } ?: fetchWikipediaSummary(query, lang = "en")?.let { wikiEn ->
                snippets.add(wikiEn)
                sources.add(wikiEn.source)
            }
        }

        FreeWebSearchResult(
            query = query,
            snippets = snippets.distinctBy { it.body.take(60).lowercase() }.take(5),
            sources = sources.take(3).toList()
        )
    }

    /**
     * Researches a topic on the free web and returns compact (topic, summary) knowledge cards
     * ready to be stored in LocalMemoryDb for 100% offline recall later.
     */
    suspend fun researchTopicForOfflineCards(topic: String, maxCards: Int = 3): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val res = searchLiveWeb(topic)
            if (!res.hasResults) return@withContext emptyList()
            res.snippets.take(maxCards).map { s ->
                val cleanTopic = topic.trim().take(48)
                val summary = "${s.title}: ${s.body}".replace(Regex("\\s+"), " ").trim().take(210)
                cleanTopic to summary
            }
        }

    private fun fetchWeatherSnippet(query: String): WebSnippet? = runCatching {
        val city = query
            .replace(Regex("(?:cómo está el|como esta el|cuál es el|cual es el|clima|tiempo|temperatura|pronóstico|pronostico|lluvia|weather|forecast|hoy|ahora|en|de|para)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "Ciudad de Mexico" }

        val encodedCity = URLEncoder.encode(city, "UTF-8")
        val geoRaw = httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=es&format=json")
            ?: return null
        val first = JSONObject(geoRaw).optJSONArray("results")?.optJSONObject(0) ?: return null
        val lat = first.optDouble("latitude", Double.NaN)
        val lon = first.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        val placeName = listOfNotNull(
            first.optString("name").takeIf { it.isNotBlank() },
            first.optString("admin1").takeIf { it.isNotBlank() },
            first.optString("country").takeIf { it.isNotBlank() }
        ).joinToString(", ")

        val weatherRaw = httpGet(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,wind_speed_10m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2"
        ) ?: return null

        val obj = JSONObject(weatherRaw)
        val cur = obj.optJSONObject("current") ?: return null
        val temp = cur.optDouble("temperature_2m")
        val feels = cur.optDouble("apparent_temperature")
        val hum = cur.optInt("relative_humidity_2m")
        val wind = cur.optDouble("wind_speed_10m")
        val wCode = cur.optInt("weather_code", -1)
        val desc = describeWmoCode(wCode)

        val daily = obj.optJSONObject("daily")
        val maxT = daily?.optJSONArray("temperature_2m_max")?.optDouble(0)
        val minT = daily?.optJSONArray("temperature_2m_min")?.optDouble(0)
        val rainProb = daily?.optJSONArray("precipitation_probability_max")?.optInt(0)

        val body = buildString {
            append("$desc, ${temp.toInt()}°C (sensación ${feels.toInt()}°C), humedad $hum%, viento ${wind.toInt()} km/h.")
            if (maxT != null && minT != null && !maxT.isNaN() && !minT.isNaN()) {
                append(" Hoy: mín ${minT.toInt()}°C / máx ${maxT.toInt()}°C")
                if (rainProb != null) append(", prob. lluvia $rainProb%")
                append(".")
            }
        }
        WebSnippet(
            title = "Clima actual en $placeName",
            body = body,
            source = "open-meteo.com"
        )
    }.getOrNull()

    private fun fetchDuckDuckGoHtml(query: String, maxItems: Int): List<WebSnippet> = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = httpGet("https://html.duckduckgo.com/html/?q=$encoded&kl=mx-es") ?: return emptyList()
        val titles = Regex("""class="result__a"[^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(html).map { stripHtml(it.groupValues[1]) }.toList()
        val bodies = Regex("""class="result__snippet"[^>]*>(.*?)</(?:a|div|span)>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(html).map { stripHtml(it.groupValues[1]) }.toList()
        val urls = Regex("""class="result__url"[^>]*>(.*?)</(?:a|span)>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(html).map { stripHtml(it.groupValues[1]).substringBefore('/').removePrefix("www.") }.toList()

        val count = minOf(titles.size, bodies.size, maxItems)
        (0 until count).mapNotNull { i ->
            val t = titles[i]
            val b = bodies[i]
            val src = urls.getOrNull(i)?.ifBlank { "duckduckgo" } ?: "duckduckgo"
            if (t.length >= 3 && b.length >= 16) {
                WebSnippet(title = t.take(90), body = b.take(260), source = src.take(36))
            } else null
        }
    }.getOrDefault(emptyList())

    private fun fetchDuckDuckGoInstant(query: String): WebSnippet? = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val raw = httpGet("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
            ?: return null
        val obj = JSONObject(raw)
        val abstractText = obj.optString("AbstractText", "").trim()
        val heading = obj.optString("Heading", query).trim()
        val source = obj.optString("AbstractSource", "DuckDuckGo").trim().ifBlank { "DuckDuckGo" }
        if (abstractText.length >= 20) {
            return WebSnippet(title = heading.take(80), body = abstractText.take(320), source = source)
        }
        val related = obj.optJSONArray("RelatedTopics")
        if (related != null) {
            for (i in 0 until minOf(3, related.length())) {
                val item = related.optJSONObject(i) ?: continue
                val txt = item.optString("Text", "").trim()
                if (txt.length >= 20) {
                    return WebSnippet(title = query.take(80), body = txt.take(280), source = "duckduckgo")
                }
            }
        }
        null
    }.getOrNull()

    private fun fetchWikipediaSummary(query: String, lang: String): WebSnippet? = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val searchRaw = httpGet(
            "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json"
        ) ?: return null
        val arr = org.json.JSONArray(searchRaw)
        val titles = arr.optJSONArray(1) ?: return null
        if (titles.length() == 0) return null
        val pageTitle = titles.optString(0, "").trim()
        if (pageTitle.isBlank()) return null

        val slug = URLEncoder.encode(pageTitle.replace(' ', '_'), "UTF-8")
        val summaryRaw = httpGet("https://$lang.wikipedia.org/api/rest_v1/page/summary/$slug") ?: return null
        val obj = JSONObject(summaryRaw)
        val extract = obj.optString("extract", "").trim()
        if (extract.length < 25) return null
        WebSnippet(
            title = obj.optString("title", pageTitle),
            body = extract.take(320),
            source = "$lang.wikipedia.org"
        )
    }.getOrNull()

    private fun fetchCleanUrlSummary(urlStr: String): WebSnippet? = runCatching {
        val raw = httpGet(urlStr, maxBytes = 65_536) ?: return null
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(raw)?.groupValues?.getOrNull(1)?.let { stripHtml(it) }.orEmpty().ifBlank { urlStr }
        val noScripts = raw
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<nav[\\s\\S]*?</nav>", RegexOption.IGNORE_CASE), " ")
        val cleanText = stripHtml(noScripts).take(900)
        if (cleanText.length < 30) return null
        val host = runCatching { URL(urlStr).host.removePrefix("www.") }.getOrDefault("web")
        WebSnippet(title = title.take(90), body = cleanText, source = host)
    }.getOrNull()

    private fun httpGet(urlStr: String, maxBytes: Int = 128_000): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) JustinAssistant/2.5")
                setRequestProperty("Accept-Language", "es-MX,es;q=0.9,en;q=0.8")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (total < maxBytes) {
                    val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
                out.toString("UTF-8")
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun stripHtml(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Despejado"
        1, 2 -> "Parcialmente nublado"
        3 -> "Nublado"
        45, 48 -> "Con niebla"
        51, 53, 55 -> "Llovizna"
        61, 63, 65 -> "Lluvia"
        71, 73, 75 -> "Nieve"
        80, 81, 82 -> "Chubascos"
        95, 96, 99 -> "Tormenta eléctrica"
        else -> "Condiciones variables"
    }

    private companion object {
        val URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        val WEATHER_REGEX = Regex("\\b(clima|tiempo en|temperatura|lluvia|pronóstico|pronostico|weather|forecast)\\b", RegexOption.IGNORE_CASE)
        val EXPLICIT_SEARCH_PATTERNS = listOf(
            Regex("\\b(busca|búscame|buscame|investiga|averigua|consulta|googl|en internet|en la web|search|look up)\\b", RegexOption.IGNORE_CASE)
        )
        val LIVE_INFO_PATTERNS = listOf(
            Regex("\\b(hoy|actual|actualmente|reciente|últimas noticias|ultimas noticias|noticias|news|2025|2026|2027)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(clima|temperatura|lluvia|weather|dólar|dolar|bitcoin|precio|cotización|cotizacion|cuánto cuesta|cuanto cuesta)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(partido|marcador|ganó|gano|campeón|campeon|estreno|lanzamiento|versión más reciente|version mas reciente)\\b", RegexOption.IGNORE_CASE),
            Regex("^(?:quién es|quien es|qué pasó|que paso|qué es|que es|cuándo sale|cuando sale|dónde queda|donde queda)\\b", RegexOption.IGNORE_CASE)
        )
    }
}

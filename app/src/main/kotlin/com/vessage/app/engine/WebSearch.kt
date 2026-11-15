package com.vessage.app.engine

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

object WebSearch {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val link = Regex("""<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val snippet = Regex("""<a[^>]*class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val tags = Regex("<[^>]+>")
    private val hidden = Regex("""(?is)<(script|style|noscript|svg)[^>]*>.*?</\1>""")
    private val space = Regex("""\s+""")
    private const val AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"

    fun search(query: String): String {
        val request = Request.Builder()
            .url("https://html.duckduckgo.com/html/")
            .header("User-Agent", AGENT)
            .post(FormBody.Builder().add("q", query).build())
            .build()
        val html = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return "Search failed (${r.code})"
            r.body?.string().orEmpty()
        }
        val links = link.findAll(html).toList()
        val snippets = snippet.findAll(html).toList()
        if (links.isEmpty()) return "No results found."
        return links.take(6).mapIndexed { i, m ->
            val title = clean(m.groupValues[2])
            val url = target(m.groupValues[1])
            val text = snippets.getOrNull(i)?.let { clean(it.groupValues[1]) }.orEmpty()
            "${i + 1}. $title\n$url\n$text"
        }.joinToString("\n\n")
    }

    fun fetch(url: String): String {
        val target = url.toHttpUrlOrNull() ?: return "Invalid URL"
        if (target.host == "localhost" || target.host == "127.0.0.1" || target.host == "::1") return "Local addresses are not allowed"
        val request = Request.Builder()
            .url(target)
            .header("User-Agent", AGENT)
            .build()
        val body = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return "Fetch failed (${r.code})"
            r.body?.source()?.let { it.request(600_000); it.buffer.clone().readUtf8() }.orEmpty()
        }
        val stripped = body
            .replace(hidden, " ")
            .replace(tags, " ")
        return clean(stripped).take(4000)
    }

    private fun target(href: String): String {
        val raw = href.substringAfter("uddg=", href).substringBefore("&")
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        return if (decoded.startsWith("//")) "https:$decoded" else decoded
    }

    private fun clean(s: String): String = s
        .replace(tags, "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(space, " ")
        .trim()
}

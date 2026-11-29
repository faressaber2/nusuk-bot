package com.example.nusukbot

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/**
 * Looks the question up on Arabic Wikipedia (free, no account or key) and scores each option by how
 * much of it appears in the top articles. Runs on a background thread; never call from the UI thread.
 */
object WebSearch {

    /** One score per option (0..1), or null if the search failed or found nothing. */
    fun scoreOptions(question: String, options: List<String>): DoubleArray? {
        return try {
            val kw = Matcher.keywords(question)
            if (kw.size < 2) return null
            // Wikipedia search needs every word to appear, so retry with fewer, longer words.
            val attempts = listOf(kw.take(8), kw.sortedByDescending { it.length }.take(4), kw.sortedByDescending { it.length }.take(3))
            for (words in attempts) {
                val text = fetch(words.joinToString(" "))
                if (text.isNotBlank()) return scoreText(question, options, text)
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun fetch(query: String): String {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://ar.wikipedia.org/w/api.php?action=query&format=json&redirects=1" +
            "&generator=search&gsrlimit=6&gsrsearch=$q" +
            "&prop=extracts&exintro=1&explaintext=1&exchars=2500&exlimit=6"
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 5000
        c.setRequestProperty("User-Agent", "NusukBot/2.0 (personal study helper)")
        try {
            if (c.responseCode != 200) return ""
            val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return ""
            val sb = StringBuilder()
            for (k in pages.keys()) {
                val pg = pages.getJSONObject(k)
                sb.append(pg.optString("title")).append(' ').append(pg.optString("extract")).append(' ')
            }
            return sb.toString()
        } finally {
            c.disconnect()
        }
    }

    /** Pure scoring step (no network), so it can be tested on its own. */
    fun scoreText(question: String, options: List<String>, corpusRaw: String): DoubleArray {
        val corpus = Matcher.norm(corpusRaw)
        val cset = Matcher.content(corpus)
        val qset = Matcher.content(Matcher.norm(question))
        val optNorm = options.map { Matcher.norm(it) }
        val sets = optNorm.map { Matcher.content(it) }
        // Words every option shares, or that the question already contains, say nothing about which is right.
        var common: Set<String> = sets.firstOrNull() ?: emptySet()
        for (s in sets) common = common.intersect(s)
        return DoubleArray(options.size) { i ->
            var uniq = sets[i] - common - qset
            if (uniq.isEmpty()) uniq = sets[i] - common
            if (uniq.isEmpty()) return@DoubleArray 0.0
            val cov = uniq.count { it in cset }.toDouble() / uniq.size
            val phrase = if (optNorm[i].length >= 4 && corpus.contains(optNorm[i])) 1.0 else 0.0
            0.6 * cov + 0.4 * phrase
        }
    }
}

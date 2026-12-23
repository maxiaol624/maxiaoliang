package com.maxiaol624.wordtrail.lookup

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.Strictness
import java.io.IOException
import java.io.Reader
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal data class Definition(val term: String, val meaning: String)

internal object OnlineDictionary {
    private val english = Regex("[a-zA-Z]+(?:[ '’-][a-zA-Z]+)*")
    private val json = GsonBuilder().setStrictness(Strictness.STRICT).create()

    fun valid(term: String) = term.length in 1..80 && english.matches(term)

    fun lookup(term: String): List<Definition> {
        require(valid(term))
        val query = URLEncoder.encode(term, "UTF-8")
        val url = URL("https://dict.youdao.com/suggest?num=5&doctype=json&q=$query")
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw IOException("Dictionary HTTP error")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { parse(it) }
        } finally {
            connection.disconnect()
        }
    }

    // The service returns a JSON 404 inside an HTTP 200 response for unknown words.
    fun parse(reader: Reader): List<Definition> {
        val buffer = CharArray(65537)
        var total = 0
        while (total < buffer.size) {
            val count = reader.read(buffer, total, buffer.size - total)
            if (count < 0) break
            total += count
        }
        if (total == buffer.size) throw IOException("Oversized response")
        val root = json.fromJson(String(buffer, 0, total), JsonObject::class.java)
            ?: throw IOException("Empty response")
        when (root.getAsJsonObject("result")?.get("code")?.asInt) {
            404 -> return emptyList()
            200 -> Unit
            else -> throw IOException("Dictionary returned an error")
        }
        val entries = root.getAsJsonObject("data")?.getAsJsonArray("entries")
            ?: throw IOException("Missing entries")
        val words = entries.mapNotNull { row ->
            if (!row.isJsonObject) return@mapNotNull null
            val entry = row.asJsonObject
            fun text(field: String) = entry.get(field)
                ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim().orEmpty()
            val term = text("entry")
            val meaning = text("explain")
            if (term.length !in 1..80 || meaning.length !in 1..500 ||
                term.any { it.isISOControl() } || meaning.any { it.isISOControl() }
            ) return@mapNotNull null
            Definition(term, meaning)
        }.distinctBy { it.term.lowercase(Locale.ROOT) }.take(5)
        if (entries.size() > 0 && words.isEmpty()) throw IOException("Invalid entries")
        return words
    }
}

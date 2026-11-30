package com.example.nusukbot

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/**
 * Asks Google Gemini which option answers the question (plain model knowledge, which works on the free tier;
 * Google Search grounding is not free there, so it is not requested).
 * The API key is typed into the app by the user and stays on the phone. Background thread only.
 */
object GeminiSearch {

    /** Scores array with 1.0 on the chosen option, or null if the call failed or no clear answer. */
    fun ask(apiKey: String, model: String, question: String, options: List<String>): DoubleArray? {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt(question, options))))))
                .put("generationConfig", JSONObject().put("temperature", 0))
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 5000
            c.readTimeout = 11000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("x-goog-api-key", apiKey)
            try {
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                if (c.responseCode != 200) return null
                val resp = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parts = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                val sb = StringBuilder()
                for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                val idx = parseChoice(sb.toString(), options.size) ?: return null
                DoubleArray(options.size) { if (it == idx) 1.0 else 0.0 }
            } finally {
                c.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun prompt(question: String, options: List<String>): String {
        val sb = StringBuilder()
        sb.append("أنت مساعد في السيرة النبوية فقط. اعتمد على المصادر المعتمدة: القرآن الكريم، صحيح البخاري ومسلم، سيرة ابن هشام، الرحيق المختوم.\n")
        sb.append("قواعد صارمة: لا تخترع حديثًا ولا آية ولا تاريخًا ولا اسمًا. لا تفتِ في حكم شرعي. إن اختلف أهل العلم في المسألة أو لم تكن متأكدًا فاكتب 0.\n")
        sb.append("السؤال: ").append(question).append('\n')
        options.forEachIndexed { i, o -> sb.append(i + 1).append(") ").append(o).append('\n') }
        sb.append("الرد بالشكل التالي فقط بدون أي شرح: رقم الخيار ثم شرطة ثم نسبة ثقتك من 0 إلى 100. مثال: 2-90. وإن لم تكن متأكدًا اكتب 0-0.")
        return sb.toString()
    }

    /** Minimum self-reported confidence (percent) for a model answer to be used at all. */
    const val MIN_CONF = 85

    /** 0-based option index from the model's reply, or null if it gave no usable number or confidence is below the gate. */
    fun parseChoice(text: String, n: Int): Int? {
        val latin = text.map { ch -> if (ch in '\u0660'..'\u0669') ('0' + (ch - '\u0660')) else ch }.joinToString("")
        val m = Regex("(\\d+)\\s*[-:/،,]\\s*(\\d+)").find(latin) ?: return null
        val v = m.groupValues[1].toIntOrNull() ?: return null
        val conf = m.groupValues[2].toIntOrNull() ?: return null
        if (conf < MIN_CONF) return null
        return if (v in 1..n) v - 1 else null
    }
}

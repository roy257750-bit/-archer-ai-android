package com.archer.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Reply(val reply: String, val action: String, val target: String)

object Gemini {

    private const val SYSTEM = """তুমি "আর্চার", একটি বন্ধুত্বপূর্ণ বাংলা ভয়েস সহকারী। সংক্ষেপে বাংলায় উত্তর দাও।
সবসময় শুধু এই JSON ফরম্যাটে উত্তর দাও:
{"reply": "বাংলায় উত্তর", "action": "none | open_app | open_map", "target": "অ্যাপের নাম বা জায়গার নাম, না থাকলে খালি"}
- ফোনের কোনো অ্যাপ খুলতে বললে action = open_app, target = অ্যাপের নাম।
- ম্যাপে কোনো জায়গা দেখাতে বললে action = open_map, target = জায়গার নাম।
- অন্য সব ক্ষেত্রে action = none, target খালি।"""

    /** history: list of (role, text) where role is "user" or "model" */
    fun ask(key: String, model: String, history: List<Pair<String, String>>): Reply {
        val contents = JSONArray()
        for ((role, text) in history) {
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM)))
            )
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))

        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", key)
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 60_000
        }

        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val raw = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) throw RuntimeException("HTTP $code: ${raw.take(200)}")

        val text = JSONObject(raw)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text")

        val j = JSONObject(text)
        return Reply(
            reply = j.optString("reply"),
            action = j.optString("action", "none"),
            target = j.optString("target")
        )
    }
}

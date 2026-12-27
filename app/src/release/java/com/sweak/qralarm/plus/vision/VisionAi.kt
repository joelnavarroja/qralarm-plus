package com.sweak.qralarm.plus.vision

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * A cheap "decision" model that picks one of a few answers about a photo, to check exercises the
 * phone's sensors cannot see: TypeSafe's Jev or OpenAI's Decisions API.
 *
 * API keys are typed by the user on this phone and kept in their own private file
 * ("despertar_secret"): never in the code or the repository, never in a backup (Backup only copies
 * "despertar_plus"; Android's own backup is off), never in a log or a bug report.
 */
object VisionAi {
    enum class Provider(val key: String, val title: String, val model: String, val pricePerMillion: Double, val where: String) {
        JEV("jev", "Jev (TypeSafe)", "jev-latest", 0.042, "typesafe.ai"),
        OPENAI("openai", "OpenAI Decisions", "gpt-6-luna", 0.10, "platform.openai.com")
    }

    data class Answer(
        val choice: String,
        val confidence: Double,
        val inputTokens: Int,
        val millis: Long,
        val model: String
    )

    class AiError(val code: Int, message: String) : Exception(message)

    private fun sp(context: Context) =
        context.getSharedPreferences("despertar_secret", Context.MODE_PRIVATE)

    fun provider(context: Context): Provider =
        Provider.entries.firstOrNull { it.key == sp(context).getString("ai_provider", null) } ?: Provider.JEV

    fun setProvider(context: Context, p: Provider) = sp(context).edit().putString("ai_provider", p.key).apply()

    fun key(context: Context, p: Provider = provider(context)): String? =
        sp(context).getString("key_" + p.key, null)?.takeIf { it.isNotBlank() }

    fun setKey(context: Context, p: Provider, key: String?) {
        sp(context).edit().apply {
            if (key.isNullOrBlank()) remove("key_" + p.key) else putString("key_" + p.key, key.trim())
        }.apply()
    }

    fun masked(key: String) = "••••" + key.takeLast(4)

    fun cost(p: Provider, tokens: Long) = tokens * p.pricePerMillion / 1_000_000.0

    /**
     * Asks which of [criteria] (option → description) fits the photo. Blocking: call it off the
     * main thread.
     */
    fun choose(p: Provider, key: String, jpeg: ByteArray, instructions: String, criteria: Map<String, String>): Answer =
        when (p) {
            Provider.JEV -> jev(key, jpeg, instructions, criteria)
            Provider.OPENAI -> openAi(key, jpeg, instructions, criteria)
        }

    private fun jev(key: String, jpeg: ByteArray, instructions: String, criteria: Map<String, String>): Answer {
        val ref = "img-" + UUID.randomUUID()
        val options = JSONObject().apply { criteria.forEach { (k, v) -> put(k, v) } }
        val body = JSONObject()
            .put("model", Provider.JEV.model)
            .put("state", JSONObject().put("photo", ref))
            .put("assets", JSONObject().put(ref, JSONObject().put("type", "image").put("format", "jpeg").put("part", "photo")))
            .put(
                "questions",
                JSONObject().put("pose", JSONObject().put("type", "choice").put("instructions", instructions).put("criteria", options))
            )
        val boundary = "despertar" + UUID.randomUUID().toString().replace("-", "")
        val payload = ByteArrayOutputStream()
        fun w(s: String) = payload.write(s.toByteArray())
        w("--$boundary\r\nContent-Disposition: form-data; name=\"request\"\r\nContent-Type: application/json\r\n\r\n")
        w(body.toString())
        w("\r\n--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
        payload.write(jpeg)
        w("\r\n--$boundary--\r\n")
        val (json, ms) = post(
            "https://api.typesafe.ai/v1/systemone",
            mapOf(
                "Authorization" to "Bearer $key",
                "TypeSafe-Danger-Zone-Images" to "true",
                "Content-Type" to "multipart/form-data; boundary=$boundary"
            ),
            payload.toByteArray()
        )
        val a = json.getJSONObject("answers").getJSONObject("pose")
        return Answer(
            a.optString("choice"),
            a.optDouble("confidence", 0.0),
            json.optJSONObject("usage")?.optInt("input_tokens") ?: 0,
            ms,
            json.optString("model", Provider.JEV.model)
        )
    }

    private fun openAi(key: String, jpeg: ByteArray, instructions: String, criteria: Map<String, String>): Answer {
        val image = "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val choices = JSONArray().apply {
            criteria.forEach { (k, v) -> put(JSONObject().put("value", k).put("description", v)) }
        }
        val body = JSONObject()
            .put("model", Provider.OPENAI.model)
            .put(
                "input",
                JSONArray().put(
                    JSONObject().put("role", "user").put(
                        "content",
                        JSONArray()
                            .put(JSONObject().put("type", "input_text").put("text", "Camera photo for the visual check described in the question."))
                            .put(JSONObject().put("type", "input_image").put("image_url", image))
                    )
                )
            )
            .put(
                "questions",
                JSONArray().put(
                    JSONObject().put("type", "choice").put("name", "pose").put("instructions", instructions).put("choices", choices)
                )
            )
        val (json, ms) = post(
            "https://api.openai.com/v1/decisions",
            mapOf("Authorization" to "Bearer $key", "Content-Type" to "application/json"),
            body.toString().toByteArray()
        )
        val answers = json.getJSONArray("answers")
        val a = (0 until answers.length()).map { answers.getJSONObject(it) }.firstOrNull { it.optString("name") == "pose" }
            ?: answers.getJSONObject(0)
        if (a.optString("type") == "refusal") throw AiError(0, "La IA no ha querido responder a esta foto")
        return Answer(
            a.optString("choice"),
            a.optDouble("confidence", 0.0),
            json.optJSONObject("usage")?.optInt("input_tokens") ?: 0,
            ms,
            json.optString("model", Provider.OPENAI.model)
        )
    }

    private fun post(url: String, headers: Map<String, String>, payload: ByteArray): Pair<JSONObject, Long> {
        val started = System.currentTimeMillis()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 20_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            setFixedLengthStreamingMode(payload.size)
        }
        try {
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw AiError(code, explain(code, text))
            return JSONObject(text) to (System.currentTimeMillis() - started)
        } finally {
            conn.disconnect()
        }
    }

    private fun explain(code: Int, text: String): String = when (code) {
        401, 403 -> "La clave no vale: revisa que esté bien copiada"
        402 -> "No te queda saldo"
        429 -> "Demasiadas fotos seguidas o sin saldo: espera un poco"
        413 -> "La foto es demasiado grande"
        else -> {
            val json = runCatching { JSONObject(text) }.getOrNull()
            val detail = json?.optJSONObject("error")?.optString("message")
                ?: json?.opt("detail")?.toString()
                ?: text
            "Error $code" + if (detail.isNotBlank()) ": ${detail.take(160)}" else ""
        }
    }
}

package io.github.sevgjan.interpreter

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A failure worded for the screen. */
class ApiException(message: String) : Exception(message)

/**
 * One turn, three calls: speech to text, text to the other language, and (optionally) the translation as speech.
 * Pure request/response helpers are separate from the network so they can be tested.
 */
object OpenAi {
    private const val BASE = "https://api.openai.com/v1"
    const val TRANSCRIBE_MODEL = "gpt-4o-transcribe"
    const val TRANSLATE_MODEL = "gpt-4o-mini"
    const val SPEECH_MODEL = "gpt-4o-mini-tts"
    const val VOICE = "alloy"

    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 60_000; socketTimeoutMillis = 30_000 }
            expectSuccess = false
        }
    }

    fun systemPrompt(from: Language, to: Language) =
        "You are a live interpreter between two people talking face to face. Translate what the speaker said from " +
            "${from.name} into ${to.name}. Keep the tone, keep it natural and spoken, and keep names as they are. " +
            "Reply with the translation only: no quotes, notes, or explanations. If the text is empty or not speech, reply with nothing."

    fun translateBody(text: String, from: Language, to: Language): JsonObject = buildJsonObject {
        put("model", TRANSLATE_MODEL)
        put("temperature", 0.2)
        put("messages", buildJsonArray {
            add(buildJsonObject { put("role", "system"); put("content", systemPrompt(from, to)) })
            add(buildJsonObject { put("role", "user"); put("content", text) })
        })
    }

    fun speechBody(text: String): JsonObject = buildJsonObject {
        put("model", SPEECH_MODEL); put("voice", VOICE); put("input", text); put("response_format", "mp3")
    }

    fun parseTranscript(body: String): String =
        json.parseToJsonElement(body).jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()

    fun parseChat(body: String): String = json.parseToJsonElement(body).jsonObject["choices"]?.jsonArray
        ?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty().trim()

    fun errorMessage(status: Int, body: String): String {
        val error = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()
        val code = error?.get("code")?.jsonPrimitive?.contentOrNull
        return when {
            status == 401 || code == "invalid_api_key" -> "OpenAI rejected the key. Set a new one in settings."
            status == 429 && code == "insufficient_quota" -> "The OpenAI account is out of credit."
            status == 429 -> "OpenAI is busy. Try again in a moment."
            status >= 500 -> "OpenAI is having trouble. Try again."
            else -> error?.get("message")?.jsonPrimitive?.contentOrNull ?: "Request failed ($status)."
        }
    }

    suspend fun transcribe(key: String, wav: ByteArray, language: Language): String = call {
        client.submitFormWithBinaryData(
            url = "$BASE/audio/transcriptions",
            formData = formData {
                append("model", TRANSCRIBE_MODEL)
                append("language", language.code)
                append("response_format", "json")
                append("file", wav, Headers.build {
                    append(HttpHeaders.ContentType, "audio/wav")
                    append(HttpHeaders.ContentDisposition, "filename=\"turn.wav\"")
                })
            },
        ) { header("Authorization", "Bearer $key") }
    }.let { parseTranscript(it.bodyAsText()) }

    suspend fun translate(key: String, text: String, from: Language, to: Language): String =
        parseChat(postJson(key, "$BASE/chat/completions", translateBody(text, from, to)).bodyAsText())

    /** The translation as MP3 bytes. */
    suspend fun speak(key: String, text: String): ByteArray = postJson(key, "$BASE/audio/speech", speechBody(text)).readRawBytes()

    private suspend fun postJson(key: String, url: String, body: JsonObject) = call {
        client.post(url) {
            header("Authorization", "Bearer $key")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
    }

    private suspend fun call(request: suspend () -> HttpResponse): HttpResponse {
        val response = try {
            request()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("No connection. Check Wi-Fi or mobile data.")
        }
        if (response.status.value !in 200..299) throw ApiException(errorMessage(response.status.value, response.bodyAsText()))
        return response
    }
}

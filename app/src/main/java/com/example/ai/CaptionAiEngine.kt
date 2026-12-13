package com.example.ai

import android.util.Log
import com.example.audio.WavFileUtils
import com.example.data.CaptionLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "CaptionAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val LIVE_CHUNK_TIMEOUT_MS = 18_000L
private const val MAX_INLINE_FILE_BYTES = 18 * 1024 * 1024

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class GeneratedCaptionSegment(
    val startMs: Long,
    val endMs: Long,
    val speaker: String,
    val text: String,
    val translatedText: String
)

data class GeneratedTranscriptResult(
    val title: String,
    val languageDetected: String,
    val summary: String,
    val segments: List<GeneratedCaptionSegment>
)

class CaptionAiEngine {

    private val transcriptSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short descriptive title of the conversation (3 to 7 words)"),
            "languageDetected" to Schema.string(description = "Detected language(s), e.g., Bengali, English, Bengali + English"),
            "summary" to Schema.string(description = "Concise 1-2 sentence summary of the conversation"),
            "segments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "startSec" to Schema.integer(description = "Segment start time in whole seconds"),
                        "endSec" to Schema.integer(description = "Segment end time in whole seconds"),
                        "speaker" to Schema.string(description = "Speaker label such as Speaker 1 or Speaker 2"),
                        "caption" to Schema.string(description = "Accurate spoken caption text in the requested language"),
                        "translation" to Schema.string(description = "Translation if bilingual mode is requested, otherwise empty string")
                    )
                ),
                description = "Chronological timestamped caption segments"
            )
        )
    )

    private fun buildStructuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = transcriptSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStructuredModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildStructuredConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStructuredModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildStructuredConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val liveChunkModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun transcribeLiveChunk(
        wavBytes: ByteArray,
        language: CaptionLanguage
    ): String {
        if (wavBytes.size <= WavFileUtils.HEADER_SIZE) return ""
        val promptText = buildString {
            appendLine("Listen to this short call audio clip and transcribe ONLY the spoken words as concise live captions.")
            appendLine(language.aiDirective)
            appendLine("Do not add timestamps, labels, or commentary. If there is only silence or background noise, respond with: [silence]")
        }
        val prompt = content {
            inlineData(bytes = wavBytes, mimeType = "audio/wav")
            text(promptText)
        }
        return withTimeout(LIVE_CHUNK_TIMEOUT_MS) {
            val buffer = StringBuilder()
            liveChunkModel.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            val cleaned = buffer.toString().trim()
            if (cleaned.equals("[silence]", ignoreCase = true)) "" else cleaned
        }
    }

    suspend fun transcribeFullAudio(
        audioFile: File,
        mimeType: String,
        sourceLabel: String,
        language: CaptionLanguage
    ): GeneratedTranscriptResult {
        if (!audioFile.exists() || audioFile.length() <= 0L) {
            throw IllegalStateException("Audio file not found or empty.")
        }

        val chunks: List<Pair<Long, ByteArray>> = if (mimeType == "audio/wav") {
            WavFileUtils.splitWavIntoChunks(audioFile)
        } else {
            if (audioFile.length() > MAX_INLINE_FILE_BYTES) {
                throw IllegalStateException("Imported audio file exceeds 18 MB limit. Please select a shorter voice note or call recording.")
            }
            listOf(0L to audioFile.readBytes())
        }

        if (chunks.isEmpty()) {
            throw IllegalStateException("Recorded audio is too short to caption.")
        }

        var finalTitle = ""
        var finalLanguage = ""
        val summaries = mutableListOf<String>()
        val allSegments = mutableListOf<GeneratedCaptionSegment>()

        for ((index, chunkPair) in chunks.withIndex()) {
            val (offsetMs, bytes) = chunkPair
            val promptText = buildString {
                appendLine("You are captioning a recorded $sourceLabel voice/video call or voice note (part ${index + 1} of ${chunks.size}).")
                appendLine("Language & formatting rule: ${language.aiDirective}")
                appendLine("Identify speakers cleanly (e.g., Speaker 1, Speaker 2 or বক্তা ১, বক্তা ২ matching the caption language) when multiple voices are heard.")
                appendLine("Ensure startSec and endSec accurately match when each phrase is spoken inside this audio clip.")
                appendLine("If the audio contains no clear speech, return one segment explaining no clear speech was detected.")
            }

            val prompt = content {
                inlineData(bytes = bytes, mimeType = mimeType)
                text(promptText)
            }

            val jsonString = runWithFallback(
                primary = primaryStructuredModel,
                fallback = fallbackStructuredModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                throw IllegalStateException("AI model returned an empty transcript response.")
            }

            val parsed = parseTranscriptJson(jsonString, offsetMs)
            if (finalTitle.isBlank()) finalTitle = parsed.title
            if (finalLanguage.isBlank()) finalLanguage = parsed.languageDetected
            if (parsed.summary.isNotBlank()) summaries.add(parsed.summary)
            allSegments.addAll(parsed.segments)
        }

        return GeneratedTranscriptResult(
            title = finalTitle.ifBlank { "$sourceLabel Call Caption" },
            languageDetected = finalLanguage.ifBlank { language.displayLabel },
            summary = summaries.joinToString(" ").trim(),
            segments = allSegments
        )
    }

    private fun parseTranscriptJson(
        jsonString: String,
        offsetMs: Long
    ): GeneratedTranscriptResult {
        val json = JSONObject(jsonString)
        val title = json.optString("title", "").trim()
        val languageDetected = json.optString("languageDetected", "").trim()
        val summary = json.optString("summary", "").trim()
        val segmentsArray = json.optJSONArray("segments")
        val segments = mutableListOf<GeneratedCaptionSegment>()

        if (segmentsArray != null) {
            for (i in 0 until segmentsArray.length()) {
                val obj = segmentsArray.optJSONObject(i) ?: continue
                val startSec = obj.optLong("startSec", 0L).coerceAtLeast(0L)
                val endSec = obj.optLong("endSec", startSec + 2L).coerceAtLeast(startSec)
                val speaker = obj.optString("speaker", "Speaker 1").trim().ifBlank { "Speaker 1" }
                val caption = obj.optString("caption", "").trim()
                val translation = obj.optString("translation", "").trim()
                if (caption.isNotBlank()) {
                    segments.add(
                        GeneratedCaptionSegment(
                            startMs = offsetMs + startSec * 1000L,
                            endMs = offsetMs + endSec * 1000L,
                            speaker = speaker,
                            text = caption,
                            translatedText = translation
                        )
                    )
                }
            }
        }
        return GeneratedTranscriptResult(
            title = title,
            languageDetected = languageDetected,
            summary = summary,
            segments = segments
        )
    }
}

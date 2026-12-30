package com.example.data.ai

import android.util.Log
import com.example.branding.BrandConfig
import com.example.domain.StoreApp
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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

private const val TAG = "ZenqAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
)

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
)

class ZenqAiRepository {
    private val systemPrompt = content {
        text(
            "You are the optional AI discovery assistant inside ${BrandConfig.APP_NAME}, a native open-source Android app store. " +
                "Help users discover open-source Android apps from the provided catalogue, explain Shizuku/Dhizuku/Wireless ADB concepts safely, " +
                "and interpret APK permissions without falsely claiming malware. Be concise, accurate, and honest. " +
                "Never invent download URLs or claim apps exist in the catalogue unless listed in context."
        )
    }

    private fun createModel(name: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = name,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    suspend fun streamReply(
        history: List<Content>,
        userQuery: String,
        catalogSnapshot: List<StoreApp>,
        onChunk: (String) -> Unit,
    ): String {
        val compactCatalog = catalogSnapshot.take(60).joinToString("\n") {
            "- ${it.name} [${it.category}, ${it.primaryForge.label}${if (it.isShizuku) ", Shizuku" else ""}]: ${it.description.take(90)}"
        }
        val contextualPrompt = buildString {
            if (compactCatalog.isNotBlank()) {
                append("Loaded store catalogue (${catalogSnapshot.size} total, sample shown):\n")
                append(compactCatalog)
                append("\n\n")
            }
            append("User question: ")
            append(userQuery)
        }

        val runStream: suspend (GenerativeModel) -> String = { model ->
            val chat = model.startChat(history = history)
            val sb = StringBuilder()
            chat.sendMessageStream(contextualPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onChunk(sb.toString())
                }
            }
            sb.toString()
        }

        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) { runStream(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { runStream(fallbackModel) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            Log.w(TAG, "Primary AI model hit transient error; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { runStream(fallbackModel) }
        }
    }
}

package com.vessage.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class ChatTurn(val role: String, val content: String, val images: List<String> = emptyList())

sealed interface ChatEvent {
    data class Content(val text: String) : ChatEvent
    data class Thinking(val text: String) : ChatEvent
    data class Stats(val tokensPerSecond: Double, val tokens: Int) : ChatEvent
    data class Searching(val label: String) : ChatEvent
}

private class PendingCall(var id: String = "", var name: String = "", val args: StringBuilder = StringBuilder()) {
    fun arguments(): String = args.toString().ifBlank { "{}" }
}

object ChatClient {
    private val http = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_ROUNDS = 4

    private fun tool(name: String, description: String, param: String, paramDescription: String) = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", name)
            put("description", description)
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties") { putJsonObject(param) { put("type", "string"); put("description", paramDescription) } }
                putJsonArray("required") { add(JsonPrimitive(param)) }
            }
        }
    }

    private val tools = buildJsonArray {
        add(tool("web_search", "Search the web for current facts.", "query", "query"))
        add(tool("fetch_url", "Read a web page.", "url", "url"))
    }

    private fun message(turn: ChatTurn): JsonObject = buildJsonObject {
        put("role", turn.role)
        if (turn.images.isEmpty()) put("content", turn.content)
        else putJsonArray("content") {
            turn.images.forEach { b64 ->
                addJsonObject {
                    put("type", "image_url")
                    putJsonObject("image_url") { put("url", "data:image/jpeg;base64,$b64") }
                }
            }
            addJsonObject { put("type", "text"); put("text", turn.content) }
        }
    }

    private fun argument(call: PendingCall, key: String): String =
        runCatching { json.parseToJsonElement(call.arguments()).jsonObject[key]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()

    private fun label(call: PendingCall): String = when (call.name) {
        "web_search" -> "Searching the web: ${argument(call, "query")}"
        "fetch_url" -> "Reading ${argument(call, "url")}"
        else -> "Running ${call.name}"
    }

    private fun execute(call: PendingCall): String = runCatching {
        when (call.name) {
            "web_search" -> WebSearch.search(argument(call, "query"))
            "fetch_url" -> WebSearch.fetch(argument(call, "url"))
            else -> "Unknown tool"
        }
    }.getOrElse { "Tool failed: ${it.message}" }

    fun stream(port: Int, apiKey: String, turns: List<ChatTurn>, thinking: String, search: Boolean): Flow<ChatEvent> = flow {
        val messages = turns.map { message(it) }.toMutableList()
        var round = 0
        while (true) {
            val allowTools = search && round < MAX_ROUNDS
            val body = buildJsonObject {
                put("stream", true)
                put("timings_per_token", false)
                when (thinking) {
                    "off" -> { put("reasoning_effort", "none"); putJsonObject("chat_template_kwargs") { put("enable_thinking", false) } }
                    "low" -> { put("reasoning_effort", "low"); put("reasoning_budget_tokens", 512) }
                    "medium" -> { put("reasoning_effort", "medium"); put("reasoning_budget_tokens", 2048) }
                    "high" -> put("reasoning_effort", "high")
                }
                if (allowTools) put("tools", tools)
                put("messages", JsonArray(messages))
            }.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("http://127.0.0.1:$port/v1/chat/completions")
                .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
                .post(body)
                .build()
            val calls = sortedMapOf<Int, PendingCall>()
            val text = StringBuilder()
            val call = http.newCall(request)
            val cancel = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) error("Engine replied ${response.code}: ${response.body?.string().orEmpty().take(300)}")
                    val source = response.body!!.source()
                    while (!source.exhausted()) {
                        currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        val obj = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                        val delta = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta") as? JsonObject
                        delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { emit(ChatEvent.Thinking(it)) }
                        delta?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { text.append(it); emit(ChatEvent.Content(it)) }
                        (delta?.get("tool_calls") as? JsonArray)?.forEach { item ->
                            val t = item.jsonObject
                            val pending = calls.getOrPut(t["index"]?.jsonPrimitive?.intOrNull ?: calls.size) { PendingCall() }
                            t["id"]?.jsonPrimitive?.contentOrNull?.let { pending.id = it }
                            (t["function"] as? JsonObject)?.let { f ->
                                f["name"]?.jsonPrimitive?.contentOrNull?.let { pending.name = it }
                                f["arguments"]?.jsonPrimitive?.contentOrNull?.let { pending.args.append(it) }
                            }
                        }
                        (obj["timings"] as? JsonObject)?.let { t ->
                            val tps = t["predicted_per_second"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                            val n = t["predicted_n"]?.jsonPrimitive?.doubleOrNull?.toInt() ?: 0
                            emit(ChatEvent.Stats(tps, n))
                        }
                    }
                }
            } finally {
                cancel?.dispose()
            }
            if (calls.isEmpty() || !allowTools) break
            val list = calls.values.toList()
            list.forEachIndexed { i, c -> if (c.id.isBlank()) c.id = "call_${round}_$i" }
            messages += buildJsonObject {
                put("role", "assistant")
                put("content", text.toString())
                putJsonArray("tool_calls") {
                    list.forEach { c ->
                        addJsonObject {
                            put("id", c.id)
                            put("type", "function")
                            putJsonObject("function") { put("name", c.name); put("arguments", c.arguments()) }
                        }
                    }
                }
            }
            for (c in list) {
                emit(ChatEvent.Searching(label(c)))
                val result = execute(c)
                messages += buildJsonObject {
                    put("role", "tool")
                    put("tool_call_id", c.id)
                    put("content", result)
                }
            }
            round++
        }
    }.flowOn(Dispatchers.IO)
}

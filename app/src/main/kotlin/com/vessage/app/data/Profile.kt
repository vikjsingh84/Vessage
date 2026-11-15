package com.vessage.app.data

import kotlinx.serialization.Serializable

@Serializable
data class Profile(
    val model: String = "",
    val mmproj: String = "",
    val autoMmproj: Boolean = true,
    val mmprojDevice: String = "none",
    val ctxSize: Int? = 10240,
    val batch: Int? = 512,
    val ubatch: Int? = 512,
    val threads: Int? = null,
    val threadsBatch: Int? = null,
    val device: String = "Vulkan0",
    val split: String = "",
    val gpuLayers: Int? = null,
    val cpuMoe: Int? = null,
    val flashAttn: String = "on",
    val cacheK: String = "q8_0",
    val cacheV: String = "q8_0",
    val parallel: Int? = 1,
    val jinja: Boolean = true,
    val loadMode: String = "mmap",
    val temp: Float? = 0.7f,
    val topK: Int? = 20,
    val topP: Float? = 0.9f,
    val minP: Float? = null,
    val repeatPenalty: Float? = null,
    val specType: String = "draft-mtp",
    val draftModel: String = "",
    val draftMax: String = "2.55",
    val draftMin: String = "0.55",
    val reasoningFormat: String = "",
    val reasoningBudget: Int? = null,
    val noMmprojOffload: Boolean = true,
    val chatTemplate: String = "",
    val keep: Int? = null,
    val contextShift: Boolean = false,
    val cacheReuse: Int? = null,
    val cpuMoeAll: Boolean = false,
    val overrideTensor: String = "",
    val nPredict: Int? = null,
    val seed: Int? = null,
    val presencePenalty: Float? = null,
    val frequencyPenalty: Float? = null,
    val repeatLastN: Int? = null,
    val thinking: String = "auto",
    val extraArgs: String = "",
) {
    fun args(host: String, port: Int, apiKey: String, autoThreads: Int): List<String> = buildList {
        fun opt(flag: String, value: Any?) {
            val v = value?.toString()?.trim().orEmpty()
            if (v.isNotEmpty()) { add(flag); add(v) }
        }
        opt("-m", model)
        opt("--mmproj", mmproj)
        opt("--mmproj-device", mmprojDevice)
        opt("--host", host)
        opt("--port", port)
        opt("--api-key", apiKey)
        opt("-c", ctxSize)
        opt("-b", batch)
        opt("-ub", ubatch)
        val auto = autoThreads.takeIf { it > 0 }
        opt("-t", threads ?: auto)
        opt("-tb", threadsBatch ?: threads ?: auto)
        opt("-dev", device)
        if (split == "layers") opt("-ngl", gpuLayers)
        if (split == "tensor") opt("-ngl", gpuLayers ?: 999)
        if (split == "layers") opt("-ncmoe", cpuMoe)
        opt("-fa", flashAttn)
        opt("-ctk", cacheK)
        opt("-ctv", cacheV)
        opt("-np", parallel)
        if (jinja) add("--jinja")
        opt("--load-mode", loadMode)
        opt("--temp", temp)
        opt("--top-k", topK)
        opt("--top-p", topP)
        opt("--min-p", minP)
        opt("--repeat-penalty", repeatPenalty)
        opt("--spec-type", specType)
        opt("-md", draftModel)
        opt("--spec-draft-n-max", draftMax)
        opt("--spec-draft-n-min", draftMin)
        if (thinking == "off") opt("--reasoning", "off")
        opt("--reasoning-format", reasoningFormat)
        opt("--reasoning-budget", reasoningBudget)
        if (noMmprojOffload) add("--no-mmproj-offload")
        opt("--chat-template", chatTemplate)
        opt("--keep", keep)
        if (contextShift) add("--context-shift")
        opt("--cache-reuse", cacheReuse)
        if (split == "layers" && cpuMoeAll) add("--cpu-moe")
        if (split == "tensor") opt("-ot", overrideTensor)
        opt("-n", nPredict)
        opt("-s", seed)
        opt("--presence-penalty", presencePenalty)
        opt("--frequency-penalty", frequencyPenalty)
        opt("--repeat-last-n", repeatLastN)
        addAll(splitArgs(extraArgs))
    }
}

fun splitArgs(text: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    var has = false
    for (c in text) {
        when {
            quote != null && c == quote -> quote = null
            quote == null && (c == '"' || c == '\'') -> { quote = c; has = true }
            quote == null && c.isWhitespace() -> { if (has) out += cur.toString(); cur.clear(); has = false }
            else -> { cur.append(c); has = true }
        }
    }
    if (has) out += cur.toString()
    return out
}

fun Profile.command(): String =
    (listOf("llama-server") + args("0.0.0.0", 8080, "", 0).filter { it.isNotEmpty() }.let { a ->
        val skip = setOf("--host", "--port", "--api-key")
        buildList {
            var i = 0
            while (i < a.size) {
                if (a[i] in skip) { i += 2; continue }
                add(if (a[i].contains(' ')) "\"${a[i]}\"" else a[i])
                i++
            }
        }
    }).joinToString(" ")

private val continuation = Regex("""[\\^`]\r?\n""")

fun profileFromCommand(text: String, base: Profile): Profile? {
    val tokens = splitArgs(text.replace(continuation, " "))
    val first = tokens.indexOfFirst { it.startsWith("-") }
    if (first < 0) return null
    var p = base.copy(
        ctxSize = null, batch = null, ubatch = null, threads = null, threadsBatch = null, gpuLayers = null, cpuMoe = null,
        flashAttn = "", cacheK = "", cacheV = "", parallel = null, jinja = false, loadMode = "", temp = null, topK = null, topP = null,
        minP = null, repeatPenalty = null, specType = "", draftModel = "", draftMax = "", draftMin = "", reasoningFormat = "",
        reasoningBudget = null, noMmprojOffload = false, chatTemplate = "", keep = null, contextShift = false, cacheReuse = null,
        cpuMoeAll = false, overrideTensor = "", split = "", nPredict = null, seed = null, presencePenalty = null, frequencyPenalty = null,
        repeatLastN = null, mmprojDevice = "", device = "", extraArgs = "",
    )
    val extra = mutableListOf<String>()
    var i = first
    fun value(): String? = tokens.getOrNull(i + 1)?.takeIf { !(it.startsWith("-") && it.length > 1 && !it[1].isDigit()) }
    while (i < tokens.size) {
        val flag = tokens[i]
        val v = value()
        fun int() = v?.toDoubleOrNull()?.toInt()
        fun num() = v?.toFloatOrNull()
        var used = true
        when (flag) {
            "-m", "--model", "--mmproj", "--host", "--port", "--api-key" -> {}
            "--mmproj-device" -> p = p.copy(mmprojDevice = v.orEmpty())
            "-c", "--ctx-size" -> p = p.copy(ctxSize = int())
            "-b", "--batch-size" -> p = p.copy(batch = int())
            "-ub", "--ubatch-size" -> p = p.copy(ubatch = int())
            "-t", "--threads" -> p = p.copy(threads = int())
            "-tb", "--threads-batch" -> p = p.copy(threadsBatch = int())
            "-dev", "--device" -> p = p.copy(device = v.orEmpty())
            "-ngl", "--gpu-layers", "--n-gpu-layers" -> p = p.copy(gpuLayers = int(), split = p.split.ifEmpty { "layers" })
            "-ncmoe", "--n-cpu-moe" -> p = p.copy(cpuMoe = int(), split = p.split.ifEmpty { "layers" })
            "-fa", "--flash-attn" -> p = p.copy(flashAttn = v.orEmpty())
            "-ctk", "--cache-type-k" -> p = p.copy(cacheK = v.orEmpty())
            "-ctv", "--cache-type-v" -> p = p.copy(cacheV = v.orEmpty())
            "-np", "--parallel" -> p = p.copy(parallel = int())
            "--load-mode" -> p = p.copy(loadMode = v.orEmpty())
            "--temp", "--temperature" -> p = p.copy(temp = num())
            "--top-k" -> p = p.copy(topK = int())
            "--top-p" -> p = p.copy(topP = num())
            "--min-p" -> p = p.copy(minP = num())
            "--repeat-penalty" -> p = p.copy(repeatPenalty = num())
            "--spec-type" -> p = p.copy(specType = v.orEmpty())
            "-md", "--model-draft" -> p = p.copy(draftModel = v.orEmpty())
            "--spec-draft-n-max" -> p = p.copy(draftMax = v.orEmpty())
            "--spec-draft-n-min" -> p = p.copy(draftMin = v.orEmpty())
            "--reasoning" -> p = p.copy(thinking = if (v == "off") "off" else if (p.thinking == "off") "auto" else p.thinking)
            "--reasoning-format" -> p = p.copy(reasoningFormat = v.orEmpty())
            "--reasoning-budget" -> p = p.copy(reasoningBudget = int())
            "--chat-template" -> p = p.copy(chatTemplate = v.orEmpty())
            "--keep" -> p = p.copy(keep = int())
            "--cache-reuse" -> p = p.copy(cacheReuse = int())
            "-ot", "--override-tensor" -> p = p.copy(overrideTensor = v.orEmpty(), split = "tensor")
            "-n", "--predict", "--n-predict" -> p = p.copy(nPredict = int())
            "-s", "--seed" -> p = p.copy(seed = int())
            "--presence-penalty" -> p = p.copy(presencePenalty = num())
            "--frequency-penalty" -> p = p.copy(frequencyPenalty = num())
            "--repeat-last-n" -> p = p.copy(repeatLastN = int())
            "--jinja" -> { p = p.copy(jinja = true); used = false }
            "--no-jinja" -> { p = p.copy(jinja = false); used = false }
            "--no-mmproj-offload" -> { p = p.copy(noMmprojOffload = true); used = false }
            "--context-shift" -> { p = p.copy(contextShift = true); used = false }
            "--cpu-moe" -> { p = p.copy(cpuMoeAll = true, split = p.split.ifEmpty { "layers" }); used = false }
            else -> {
                extra += flag
                if (v != null) { extra += if (v.contains(' ')) "\"$v\"" else v } else used = false
            }
        }
        i += if (used && v != null) 2 else 1
    }
    return p.copy(extraArgs = extra.joinToString(" "))
}

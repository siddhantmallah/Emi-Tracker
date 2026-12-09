package com.loanly.app.ai

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.loanly.app.data.SettingsStore
import com.loanly.app.domain.SpendGroup
import com.loanly.app.domain.SpendIntel
import com.loanly.app.data.DetectedMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Which model does the learning on this phone. */
enum class AiEngine(val label: String) {
    ON_DEVICE("Gemini Nano, on this phone"),
    CLOUD("Gemini, in the cloud"),
    NONE("Not available on this phone yet"),
}

data class AiStatus(
    val engine: AiEngine = AiEngine.NONE,
    /** Gemini Nano is being downloaded by Android; until then the cloud (if any) stands in. */
    val downloading: Boolean = false,
    val busy: Boolean = false,
)

/**
 * Learns what the shops and payees in your bank messages are. The built-in rules in
 * [SpendIntel] know common names; anything they leave as "Other" is asked of an LLM once, and
 * the answer is remembered, so the app gets sharper the longer it's used.
 *
 * Gemini Nano runs on the phone where Android offers it, and then the names never leave the
 * phone. Elsewhere Gemini in the cloud (Firebase AI Logic) stands in, but only for names that
 * look like businesses: likely people's names, amounts, dates and account numbers are never
 * sent.
 */
class PatternLearner(
    private val context: Context,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val cloudReady: () -> Boolean,
) {
    private val _status = MutableStateFlow(AiStatus())
    val status: StateFlow<AiStatus> = _status.asStateFlow()

    private val mutex = Mutex()
    private var nano: GenerativeModel? = null

    /** Works out which engine to use, starting Gemini Nano's download when Android offers one. */
    suspend fun refreshEngine(): AiEngine {
        val nanoStatus = runCatching { nanoClient().checkStatus() }.getOrDefault(FeatureStatus.UNAVAILABLE)
        if (nanoStatus == FeatureStatus.DOWNLOADABLE) startDownload()
        val engine = when {
            nanoStatus == FeatureStatus.AVAILABLE -> AiEngine.ON_DEVICE
            cloudReady() -> AiEngine.CLOUD
            else -> AiEngine.NONE
        }
        _status.update { it.copy(engine = engine, downloading = nanoStatus == FeatureStatus.DOWNLOADING || it.downloading && nanoStatus != FeatureStatus.AVAILABLE) }
        return engine
    }

    /**
     * Asks about payees not seen before; returns how many it learned. Call it while the app is
     * on screen: Android blocks Gemini Nano in the background.
     */
    suspend fun learn(messages: List<DetectedMessage>): Int = mutex.withLock {
        val current = settings.settings.first()
        if (!current.smartCategories) return 0
        val engine = refreshEngine()
        if (engine == AiEngine.NONE) return 0
        val known = current.learnedGroups
        val unknown = SpendIntel.transactions(messages, learned = SpendIntel.parseLearned(known))
            .filter { it.group == SpendGroup.OTHER && it.payee != null }
            .map { it.payee!! }
            .distinct()
            .filter { it.lowercase() !in known && worthAsking(it) }
            .let { names -> if (engine == AiEngine.CLOUD) names.filterNot(SpendIntel::mayBePerson) else names }
            .take(MAX_PER_RUN)
        if (unknown.isEmpty()) return 0

        _status.update { it.copy(busy = true) }
        var learned = 0
        try {
            unknown.chunked(BATCH).forEach { batch ->
                val reply = runCatching { ask(engine, prompt(batch)) }.getOrNull() ?: return@forEach
                val answers = parse(reply, batch)
                // Names the model couldn't place are remembered as OTHER so they aren't asked again.
                settings.addLearnedGroups(batch.associate { it.lowercase() to (answers[it.lowercase()] ?: SpendGroup.OTHER).name })
                learned += answers.values.count { it != SpendGroup.OTHER }
            }
        } finally {
            _status.update { it.copy(busy = false) }
        }
        learned
    }

    private suspend fun ask(engine: AiEngine, prompt: String): String? = when (engine) {
        AiEngine.ON_DEVICE -> nanoClient().generateContent(prompt).candidates.firstOrNull()?.text
        AiEngine.CLOUD -> Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(CLOUD_MODEL, generationConfig = generationConfig { temperature = 0.1f; maxOutputTokens = 512 })
            .generateContent(prompt).text
        AiEngine.NONE -> null
    }

    private fun nanoClient(): GenerativeModel = nano ?: Generation.getClient().also { nano = it }

    private fun startDownload() {
        if (_status.value.downloading) return
        _status.update { it.copy(downloading = true) }
        scope.launch {
            runCatching {
                nanoClient().download().collect { s ->
                    if (s is DownloadStatus.DownloadCompleted || s is DownloadStatus.DownloadFailed) {
                        _status.update { it.copy(downloading = false) }
                    }
                }
            }.onFailure { _status.update { it.copy(downloading = false) } }
        }
    }

    companion object {
        /** Gemini Nano allows about 4K tokens in and out, so a dozen names a prompt is plenty. */
        private const val BATCH = 12
        private const val MAX_PER_RUN = 48
        const val CLOUD_MODEL = "gemini-3.8-flash"

        private val groups = SpendGroup.entries.filter { !it.isTransfer || it == SpendGroup.PEOPLE }

        fun prompt(names: List<String>): String = buildString {
            appendLine("You sort shop and payee names taken from Indian bank SMS into spending groups.")
            appendLine("Groups:")
            appendLine("FOOD: restaurants, tea stalls, cafes, snacks, sweets, food delivery")
            appendLine("PAAN: paan shops, cigarettes, tobacco")
            appendLine("GROCERY: groceries, kirana, supermarkets, general and provision stores, dairy")
            appendLine("HEALTH: chemists, medical stores, clinics, hospitals, labs")
            appendLine("TRANSPORT: fuel, cabs, autos, trains, buses, flights, parking, tolls")
            appendLine("SHOPPING: clothes, shoes, electronics, mobiles, online shopping")
            appendLine("BILLS: mobile recharge, electricity, internet, gas, water")
            appendLine("SUBSCRIPTIONS: apps, streaming, software, cloud services")
            appendLine("FUN: movies, events, salons, gyms, bars, games")
            appendLine("INVEST: investments, mutual funds, insurance")
            appendLine("PEOPLE: a person's name")
            appendLine("OTHER: you can't tell")
            appendLine("Only pick a group when the name itself makes it clear, for example a word like shop, medical, petrol, hotel, kirana, or a brand you know.")
            appendLine("If the name is a single unfamiliar word, a code or a number, or you would be guessing, answer OTHER.")
            appendLine("Examples:")
            appendLine("Shree Sai Medical|HEALTH")
            appendLine("Hotel Annapurna|FOOD")
            appendLine("Indian Oil Petrol Pump|TRANSPORT")
            appendLine("Ramesh Kumar|PEOPLE")
            appendLine("Gyuxa|OTHER")
            appendLine("Answer with exactly one line per name, in the form name|GROUP, and nothing else.")
            appendLine("Names:")
            names.forEach { appendLine(it) }
        }

        /** Phone numbers and codes say nothing about a shop, so they aren't asked about. */
        fun worthAsking(payee: String): Boolean = payee.count(Char::isLetter) >= 3

        /** Reads "name|GROUP" lines, keeping only names that were asked about. */
        fun parse(reply: String, asked: List<String>): Map<String, SpendGroup> {
            val wanted = asked.associateBy { it.lowercase().trim() }
            return reply.lines().mapNotNull { line ->
                val name = line.substringBeforeLast('|', "").trim().trimStart('-', '*', ' ').lowercase()
                val group = line.substringAfterLast('|', "").trim().uppercase().let { g -> groups.firstOrNull { it.name == g } }
                if (name in wanted && group != null) name to group else null
            }.toMap()
        }
    }
}

package com.loanly.app.data

import com.loanly.app.domain.GoldQuote
import com.loanly.app.domain.GoldWatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant

/**
 * Fetches the world gold price from gold-api.com, a free price feed that needs no key. Only the
 * currency code is sent: nothing about the user or their loans. Used only when a gold loan has its
 * weight entered, and at most every [GoldWatch.STALE_HOURS] hours.
 */
class GoldPrices(private val settings: SettingsStore) {
    /** The cached quote, fetched again when it's stale. Null when offline with nothing cached. */
    suspend fun quote(currency: String, now: Instant = Instant.now()): GoldQuote? {
        val cached = settings.goldQuote(currency)
        if (cached != null && Duration.between(cached.second, now).toHours() < GoldWatch.STALE_HOURS) return cached.first
        val fresh = runCatching { fetch(currency) }.getOrNull() ?: return cached?.first
        settings.setGoldQuote(fresh, now)
        return fresh
    }

    private suspend fun fetch(currency: String): GoldQuote? = withContext(Dispatchers.IO) {
        val conn = URL("$BASE/${currency.uppercase().filter(Char::isLetter).take(3)}").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != 200) return@withContext null
            parse(conn.inputStream.bufferedReader().use { it.readText().take(4_000) }, currency)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val BASE = "https://api.gold-api.com/price/XAU"
        private val PRICE = Regex(""""price"\s*:\s*([0-9]+(?:\.[0-9]+)?)""")
        private val CURRENCY = Regex(""""currency"\s*:\s*"([A-Z]{3})"""")
        private val UPDATED = Regex(""""updatedAt"\s*:\s*"([^"]+)"""")

        /** Reads `{"currency":"INR","price":345984.38,"updatedAt":"2026-12-11T09:30:54Z",...}`. */
        fun parse(json: String, currency: String): GoldQuote? {
            val price = PRICE.find(json)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 } ?: return null
            val got = CURRENCY.find(json)?.groupValues?.get(1) ?: return null
            if (!got.equals(currency, ignoreCase = true)) return null
            val at = UPDATED.find(json)?.groupValues?.get(1)?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.now()
            return GoldQuote(GoldWatch.perGram(price, got), got, at)
        }
    }
}

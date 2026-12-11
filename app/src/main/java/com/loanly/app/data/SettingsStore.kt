package com.loanly.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.loanly.app.domain.GoldQuote
import com.loanly.app.domain.TaxProfile
import com.loanly.app.domain.TaxRegime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Material You colours from the wallpaper (Android 12+). Off by default: the bento palette is the brand. */
    val dynamicColor: Boolean = false,
    /** Currency, number and date formats; defaults to the phone's country. */
    val region: Region = Region.fromDevice(),
    /** Usage analytics and crash reports. null = not asked yet (on by default outside the EU and UK). */
    val analyticsConsent: Boolean? = null,
    val appLock: Boolean = false,
    /** Last known Pro state, so ads don't flash before Play Billing answers. */
    val isPro: Boolean = false,
    /** The user agreed to the SMS / notification disclosure. */
    val trackingDisclosureAccepted: Boolean = false,
    val autoSync: Boolean = true,
    /** Epoch millis of the last successful cloud sync; 0 = never. */
    val lastSyncAt: Long = 0,
    /** Loan id → the bank account ("HSBC|4821") the user said its EMI is debited from. */
    val loanAccounts: Map<Long, String> = emptyMap(),
    /** Monthly budgets: "FOOD" (a spending group) or "ALL" → amount. */
    val budgets: Map<String, Double> = emptyMap(),
    /** Budget alerts already sent this month, e.g. "2026-12|FOOD|80". */
    val budgetAlertsSent: Set<String> = emptySet(),
    /** The first-run tour of the app was finished or skipped. */
    val tourDone: Boolean = false,
    /** Debug builds only: "Continue without an account" was chosen, so skip the welcome next time. */
    val signInSkipped: Boolean = false,
    /** Let an LLM work out shops the built-in rules don't know. */
    val smartCategories: Boolean = true,
    /** Lower-cased payee → SpendGroup name, as learned by the LLM ("OTHER" = asked, no answer). */
    val learnedGroups: Map<String, String> = emptyMap(),
    /** AlertType names the user switched off. */
    val mutedAlerts: Set<String> = emptySet(),
    /** Keys of notifications already sent, newest last, so each piece of news is sent once. */
    val alertsSent: Set<String> = emptySet(),
    /** Loan closure steps the user ticked, as "loanId|STEP". */
    val closureSteps: Set<String> = emptySet(),
    /** For tax-aware prepayment advice (India); null until the user picks. */
    val taxProfile: TaxProfile? = null,
    /** The last gold price fetched, for gold loan checks. */
    val goldQuote: GoldQuote? = null,
)

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** App preferences, stored with DataStore. */
class SettingsStore(private val context: Context) {
    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val appLock = booleanPreferencesKey("app_lock")
        val isPro = booleanPreferencesKey("is_pro")
        val disclosure = booleanPreferencesKey("tracking_disclosure")
        val autoSync = booleanPreferencesKey("auto_sync")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val deviceId = stringPreferencesKey("device_id")
        val region = stringPreferencesKey("region")
        val analyticsConsent = booleanPreferencesKey("analytics_consent")
        val loanAccounts = stringPreferencesKey("loan_accounts")
        val budgets = stringPreferencesKey("budgets")
        val budgetAlerts = stringPreferencesKey("budget_alerts_sent")
        val tourDone = booleanPreferencesKey("tour_done")
        val signInSkipped = booleanPreferencesKey("debug_signin_skipped")
        val smartCategories = booleanPreferencesKey("smart_categories")
        val learnedGroups = stringPreferencesKey("learned_groups_v2")
        val mutedAlerts = stringPreferencesKey("muted_alerts")
        val alertsSent = stringPreferencesKey("alerts_sent")
        val closureSteps = stringPreferencesKey("closure_steps")
        val taxProfile = stringPreferencesKey("tax_profile")
        val goldQuote = stringPreferencesKey("gold_quote")
    }

    /** "OLD|30". */
    private fun decodeTax(raw: String?): TaxProfile? {
        val (regime, slab) = raw?.split('|')?.takeIf { it.size == 2 } ?: return null
        val r = runCatching { TaxRegime.valueOf(regime) }.getOrNull() ?: return null
        return slab.toIntOrNull()?.takeIf { it in TaxProfile.SLABS }?.let { TaxProfile(r, it) }
    }

    /** "INR|11800.5|<price time, epoch seconds>|<fetched, epoch seconds>". */
    private fun decodeGold(raw: String?): Pair<GoldQuote, Instant>? {
        val parts = raw?.split('|')?.takeIf { it.size == 4 } ?: return null
        val price = parts[1].toDoubleOrNull() ?: return null
        val at = parts[2].toLongOrNull() ?: return null
        val fetched = parts[3].toLongOrNull() ?: return null
        return GoldQuote(price, parts[0], Instant.ofEpochSecond(at)) to Instant.ofEpochSecond(fetched)
    }

    private fun decodeBudgets(raw: String?): Map<String, Double> = raw.orEmpty().lines().mapNotNull { line ->
        val amount = line.substringAfter('=', "").toDoubleOrNull() ?: return@mapNotNull null
        line.substringBefore('=') to amount
    }.toMap()

    /** Tab-separated, since payee names can hold "=". */
    private fun decodeLearned(raw: String?): Map<String, String> = raw.orEmpty().lines().mapNotNull { line ->
        val k = line.substringBefore('\t', "")
        if (k.isBlank()) null else k to line.substringAfter('\t')
    }.toMap()

    private fun decodeIds(raw: String?): Set<String> = raw.orEmpty().lines().filter { it.isNotBlank() }.toSet()

    private fun decodeAccounts(raw: String?): Map<Long, String> = raw.orEmpty().lines().mapNotNull { line ->
        val id = line.substringBefore('=', "").toLongOrNull() ?: return@mapNotNull null
        id to line.substringAfter('=')
    }.toMap()

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            dynamicColor = p[Keys.dynamicColor] ?: false,
            region = p[Keys.region]?.let { runCatching { Region.valueOf(it) }.getOrNull() } ?: Region.fromDevice(),
            analyticsConsent = p[Keys.analyticsConsent],
            appLock = p[Keys.appLock] ?: false,
            isPro = p[Keys.isPro] ?: false,
            trackingDisclosureAccepted = p[Keys.disclosure] ?: false,
            autoSync = p[Keys.autoSync] ?: true,
            lastSyncAt = p[Keys.lastSyncAt] ?: 0,
            loanAccounts = decodeAccounts(p[Keys.loanAccounts]),
            budgets = decodeBudgets(p[Keys.budgets]),
            budgetAlertsSent = decodeIds(p[Keys.budgetAlerts]),
            tourDone = p[Keys.tourDone] ?: false,
            signInSkipped = p[Keys.signInSkipped] ?: false,
            smartCategories = p[Keys.smartCategories] ?: true,
            learnedGroups = decodeLearned(p[Keys.learnedGroups]),
            mutedAlerts = decodeIds(p[Keys.mutedAlerts]),
            alertsSent = decodeIds(p[Keys.alertsSent]),
            closureSteps = decodeIds(p[Keys.closureSteps]),
            taxProfile = decodeTax(p[Keys.taxProfile]),
            goldQuote = decodeGold(p[Keys.goldQuote])?.first,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = put(Keys.themeMode, mode.name)
    suspend fun setDynamicColor(on: Boolean) = put(Keys.dynamicColor, on)
    suspend fun setAppLock(on: Boolean) = put(Keys.appLock, on)
    suspend fun setRegion(region: Region) = put(Keys.region, region.name)
    suspend fun setAnalyticsConsent(on: Boolean) = put(Keys.analyticsConsent, on)
    suspend fun setPro(on: Boolean) = put(Keys.isPro, on)
    suspend fun acceptTrackingDisclosure() = put(Keys.disclosure, true)
    suspend fun setAutoSync(on: Boolean) = put(Keys.autoSync, on)
    suspend fun setLastSyncAt(millis: Long) = put(Keys.lastSyncAt, millis)
    suspend fun setTourDone(done: Boolean) = put(Keys.tourDone, done)
    suspend fun setSignInSkipped(skipped: Boolean) = put(Keys.signInSkipped, skipped)
    suspend fun setSmartCategories(on: Boolean) = put(Keys.smartCategories, on)

    suspend fun addLearnedGroups(learned: Map<String, String>) {
        context.settingsDataStore.edit { p ->
            val m = decodeLearned(p[Keys.learnedGroups]) + learned
            p[Keys.learnedGroups] = m.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        }
    }

    suspend fun setAlertMuted(type: String, muted: Boolean) {
        context.settingsDataStore.edit { p ->
            val m = decodeIds(p[Keys.mutedAlerts]).let { if (muted) it + type else it - type }
            p[Keys.mutedAlerts] = m.joinToString("\n")
        }
    }

    suspend fun setTaxProfile(tax: TaxProfile) = put(Keys.taxProfile, "${tax.regime.name}|${tax.slab}")

    /** The cached gold price for [currency], with when it was fetched. */
    suspend fun goldQuote(currency: String): Pair<GoldQuote, Instant>? =
        decodeGold(context.settingsDataStore.data.first()[Keys.goldQuote])?.takeIf { it.first.currency == currency }

    suspend fun setGoldQuote(q: GoldQuote, fetched: Instant = Instant.now()) =
        put(Keys.goldQuote, "${q.currency}|${q.perGram24k}|${q.at.epochSecond}|${fetched.epochSecond}")

    suspend fun setClosureStep(key: String, done: Boolean) {
        context.settingsDataStore.edit { p ->
            val s = decodeIds(p[Keys.closureSteps]).let { if (done) it + key else it - key }
            p[Keys.closureSteps] = s.joinToString("\n")
        }
    }

    /** Keeps the last 400 keys: enough for months of news, small enough to read every time. */
    suspend fun markAlertsSent(keys: List<String>) {
        context.settingsDataStore.edit { p ->
            val all = (p[Keys.alertsSent].orEmpty().lines().filter { it.isNotBlank() } + keys).distinct().takeLast(400)
            p[Keys.alertsSent] = all.joinToString("\n")
        }
    }

    suspend fun clearLearnedGroups() {
        context.settingsDataStore.edit { it.remove(Keys.learnedGroups) }
    }

    /** Sets the monthly budgets in [changes]; a null amount removes that budget. */
    suspend fun setBudgets(changes: Map<String, Double?>) {
        context.settingsDataStore.edit { p ->
            val m = decodeBudgets(p[Keys.budgets]).toMutableMap()
            changes.forEach { (k, v) -> if (v == null || v <= 0) m.remove(k) else m[k] = v }
            p[Keys.budgets] = m.entries.joinToString("\n") { "${it.key}=${it.value}" }
        }
    }

    /** Records budget alerts as sent, and forgets earlier months'. */
    suspend fun markBudgetAlerts(ids: List<String>, month: java.time.YearMonth) {
        context.settingsDataStore.edit { p ->
            val keep = (decodeIds(p[Keys.budgetAlerts]) + ids).filter { it.startsWith("$month|") }
            p[Keys.budgetAlerts] = keep.joinToString("\n")
        }
    }

    /** Remembers which account pays a loan; null forgets it, so the app works it out again. */
    suspend fun setLoanAccount(loanId: Long, accountKey: String?) {
        context.settingsDataStore.edit { p ->
            val m = decodeAccounts(p[Keys.loanAccounts]).toMutableMap()
            if (accountKey == null) m.remove(loanId) else m[loanId] = accountKey
            p[Keys.loanAccounts] = m.entries.joinToString("\n") { "${it.key}=${it.value}" }
        }
    }

    /** A random id for this install, so sync can tell its own uploads from another phone's. */
    suspend fun deviceId(): String {
        context.settingsDataStore.data.first()[Keys.deviceId]?.let { return it }
        val id = UUID.randomUUID().toString()
        put(Keys.deviceId, id)
        return id
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.settingsDataStore.edit { it[key] = value }
    }
}

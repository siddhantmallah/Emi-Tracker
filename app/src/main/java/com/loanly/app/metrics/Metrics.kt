package com.loanly.app.metrics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance
import com.loanly.app.BuildConfig
import com.loanly.app.data.AppSettings

/**
 * Product metrics: Firebase Analytics (usage), Crashlytics (crashes and non-fatal errors) and
 * Performance Monitoring (app start, screen rendering, network).
 *
 * Collection is off in the manifest and switched on here only after settings are read, so
 * nothing is sent before the user's choice is known. Only event names and coarse properties
 * are logged: never amounts, lender names, message text, emails or phone numbers.
 */
object Metrics {
    private const val TAG = "Metrics"
    private var analytics: FirebaseAnalytics? = null
    private var enabled = false

    /** True when this build has a Firebase config (app/google-services.json). */
    val available: Boolean get() = BuildConfig.FIREBASE_CONFIGURED

    fun init(context: Context) {
        if (!available) return
        analytics = runCatching { FirebaseAnalytics.getInstance(context) }.getOrNull()
    }

    /** Applies the user's choice. Outside the EU and UK, "not asked" counts as yes (it can be turned off in Settings). */
    fun apply(settings: AppSettings) {
        if (!available) return
        val on = settings.analyticsConsent ?: !settings.region.analyticsNeedsOptIn
        enabled = on
        runCatching {
            analytics?.setAnalyticsCollectionEnabled(on)
            analytics?.setUserProperty("region", settings.region.flagCode)
            analytics?.setUserProperty("theme", settings.themeMode.name.lowercase())
            FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = on
            FirebasePerformance.getInstance().isPerformanceCollectionEnabled = on
        }.onFailure { Log.w(TAG, "Couldn't apply metrics consent", it) }
    }

    fun screen(route: String) = event(FirebaseAnalytics.Event.SCREEN_VIEW) {
        // Routes carry ids ("loan/12"); keep only the screen's name.
        putString(FirebaseAnalytics.Param.SCREEN_NAME, route.substringBefore('/').substringBefore('?'))
    }

    fun event(name: String, params: Bundle.() -> Unit = {}) {
        if (!enabled) return
        runCatching { analytics?.logEvent(name, Bundle().apply(params)) }
    }

    /** A handled error worth knowing about (sync failure, bad message parse). */
    fun error(t: Throwable, where: String) {
        if (!enabled) return
        runCatching {
            FirebaseCrashlytics.getInstance().log(where)
            FirebaseCrashlytics.getInstance().recordException(t)
        }
    }

    // Event names, kept in one place so dashboards stay consistent.
    const val LOAN_SAVED = "loan_saved"
    const val EXPENSE_SAVED = "expense_saved"
    const val INCOME_SAVED = "income_saved"
    const val EMI_TICKED = "emi_ticked"
    const val SAMPLE_LOADED = "sample_loaded"
    const val REGION_CHANGED = "region_changed"
    const val SIGN_IN = FirebaseAnalytics.Event.LOGIN
    const val SYNC_FAILED = "sync_failed"
}

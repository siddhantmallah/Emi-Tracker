package com.loanly.app

import android.app.Application
import android.content.Context
import com.loanly.app.ads.AdsManager
import com.loanly.app.billing.BillingManager
import com.loanly.app.cloud.AccountManager
import com.loanly.app.cloud.CloudSync
import com.loanly.app.data.GoldPrices
import com.loanly.app.data.LoanlyDatabase
import com.loanly.app.data.LoanlyRepository
import com.loanly.app.data.SettingsStore
import com.loanly.app.metrics.Metrics
import com.loanly.app.reminders.Reminders
import com.loanly.app.scan.MessageScanner
import com.loanly.app.util.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class LoanlyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.FIREBASE_CONFIGURED) AppCheckSetup.install()
        container = AppContainer(this)
        Metrics.init(this)
        container.appScope.launch {
            container.settings.settings.distinctUntilChanged().collect {
                Fmt.region = it.region
                Metrics.apply(it)
            }
        }
        Reminders.createChannel(this)
        Reminders.schedule(this)
        container.billing.start()
        container.sync.startAutoSync()
    }
}

/** Manual dependency container; everything here lives as long as the process. */
class AppContainer(context: Context) {
    /** For work that must outlive any one screen (sync, billing callbacks). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database = LoanlyDatabase.build(context)
    val repository = LoanlyRepository(database)
    val settings = SettingsStore(context)
    val goldPrices = GoldPrices(settings)
    val scanner = MessageScanner(context, repository)
    val accounts = AccountManager(context, appScope)
    val sync = CloudSync(repository, settings, accounts, appScope, onRestored = { scanner.rescan() })
    val billing = BillingManager(context, settings, appScope)
    val ads = AdsManager(context, appScope)
    val learner = com.loanly.app.ai.PatternLearner(context, settings, appScope, cloudReady = { accounts.available })
}

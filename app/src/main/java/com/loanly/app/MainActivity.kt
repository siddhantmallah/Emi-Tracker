package com.loanly.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import com.loanly.app.util.Fmt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loanly.app.ads.LocalAdsEnabled
import com.loanly.app.data.AppSettings
import com.loanly.app.data.ThemeMode
import com.loanly.app.security.AppLock
import com.loanly.app.ui.AppGate
import com.loanly.app.ui.screens.LockScreen
import com.loanly.app.ui.theme.LoanlyTheme

/** A [FragmentActivity] because the biometric prompt needs one. */
class MainActivity : FragmentActivity() {
    /** Locked on every cold start and whenever the app goes to the background, if app lock is on. */
    private var locked by mutableStateOf(true)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeRoute(intent)
    }

    private fun takeRoute(intent: android.content.Intent?) {
        intent?.getStringExtra(com.loanly.app.reminders.Notifier.EXTRA_ROUTE)?.let { com.loanly.app.ui.DeepLink.route.value = it }
        intent?.removeExtra(com.loanly.app.reminders.Notifier.EXTRA_ROUTE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeRoute(intent)
        val container = (application as LoanlyApp).container
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                locked = true
            }
        })
        // A ComposeView set directly: activity-compose's setContent looks the content frame up first,
        // and that lookup crashed on one cold start on a Samsung phone.
        setContentView(ComposeView(this).apply { setContent {
            // null until DataStore answers, so a locked app never flashes its content first.
            val loaded by container.settings.settings.collectAsStateWithLifecycle(null)
            val settings = loaded ?: AppSettings()
            val pro by container.billing.state.collectAsStateWithLifecycle()
            val adsAllowed by container.ads.canShowAds.collectAsStateWithLifecycle()
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not the system's.
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            LoanlyTheme(settings.themeMode, settings.dynamicColor) {
                CompositionLocalProvider(LocalAdsEnabled provides (adsAllowed && !pro.isPro && !settings.isPro)) {
                    if (loaded == null) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                    } else if (settings.appLock && locked && AppLock.isAvailable(this@MainActivity)) {
                        LockScreen(onUnlock = { AppLock.prompt(this@MainActivity, onUnlocked = { locked = false }) })
                        LaunchedEffect(Unit) { AppLock.prompt(this@MainActivity, onUnlocked = { locked = false }) }
                    } else {
                        // Amounts follow the region; Fmt's region is snapshot state, so screens redraw on a change.
                        SideEffect { Fmt.region = settings.region }
                        AppGate(skippedBefore = settings.signInSkipped)
                    }
                }
            }
        } })
        // Ads consent starts once the window is up. The consent SDK works on a thread of its own,
        // and starting it before setContentView raced the window's setup: an occasional crash on
        // cold start ("Window couldn't find content container view").
        window.decorView.post { container.ads.gatherConsent(this) }
    }
}

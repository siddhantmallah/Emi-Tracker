package com.loanly.app.ads

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.loanly.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** True when banners may show: consent allows ads and the user doesn't own Pro. */
val LocalAdsEnabled = compositionLocalOf { false }

/**
 * AdMob with Google's consent form (UMP). The form appears where the law requires it
 * (EEA, UK, some US states); ads are only requested once consent allows it.
 */
class AdsManager(private val context: Context, private val scope: CoroutineScope) {
    private val consent: ConsentInformation = UserMessagingPlatform.getConsentInformation(context)
    private val started = AtomicBoolean(false)

    private val _canShowAds = MutableStateFlow(false)
    val canShowAds: StateFlow<Boolean> = _canShowAds.asStateFlow()

    /** Whether Settings must offer "Privacy choices" (required where the form was shown). */
    val privacyOptionsRequired: Boolean
        get() = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    /** Call from the activity on every start. */
    fun gatherConsent(activity: Activity) {
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { startIfAllowed() } },
            { startIfAllowed() },
        )
        // Consent from an earlier session is enough to start right away.
        startIfAllowed()
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { startIfAllowed() }
    }

    private fun startIfAllowed() {
        if (!consent.canRequestAds()) return
        if (started.compareAndSet(false, true)) {
            scope.launch(Dispatchers.IO) {
                MobileAds.initialize(context) {}
                _canShowAds.value = true
            }
        }
    }
}

/** An adaptive banner that fills the width it's given; renders nothing when ads are off. */
@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    if (!LocalAdsEnabled.current) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth.value.toInt()
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                AdView(ctx).apply {
                    adUnitId = BuildConfig.BANNER_AD_UNIT
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, width))
                    loadAd(AdRequest.Builder().build())
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

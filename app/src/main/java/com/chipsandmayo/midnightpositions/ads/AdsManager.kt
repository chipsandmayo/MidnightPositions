package com.chipsandmayo.midnightpositions.ads

import android.app.Activity
import android.content.Context
import com.chipsandmayo.midnightpositions.BuildConfig
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Google consent (UK/EEA) first, then the Mobile Ads SDK. Ads are only requested once Google's
 * User Messaging Platform says they may be (personalised or not, depending on the user's choice).
 */
object AdsManager {
    private val started = AtomicBoolean(false)
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    fun gatherConsent(activity: Activity) {
        if (!BuildConfig.ADS_ENABLED) return
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    if (info.canRequestAds()) start(activity.applicationContext)
                }
            },
            { if (info.canRequestAds()) start(activity.applicationContext) }
        )
        // consent already given in an earlier session
        if (info.canRequestAds()) start(activity.applicationContext)
    }

    private fun start(ctx: Context) {
        if (started.getAndSet(true)) return
        MobileAds.setRequestConfiguration(
            RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG)
                .build()
        )
        CoroutineScope(Dispatchers.IO).launch {
            MobileAds.initialize(ctx) { _ready.value = true }
        }
    }

    fun privacyOptionsRequired(ctx: Context): Boolean =
        BuildConfig.ADS_ENABLED &&
            UserMessagingPlatform.getConsentInformation(ctx).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
    }
}

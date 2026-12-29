package com.example.util

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline-safe Google Mobile Ads manager using OFFICIAL Google Test Ad Unit IDs.
 *
 * Strict Policy Rules enforced here:
 * - Replace test IDs with your real AdMob IDs before publishing to Google Play.
 * - NEVER load or show ads during active recording/monitoring.
 * - NEVER attempt ad requests when offline.
 * - Interstitial ad is throttled so it never disrupts users unnecessarily.
 */
object AdManager {
    private const val TAG = "AdManager"

    // Official Google AdMob Test Ad Unit IDs
    const val TEST_BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    private const val INTERSTITIAL_COOLDOWN_MS = 90_000L // At most once every 90 seconds

    private val initializing = AtomicBoolean(false)
    @Volatile
    private var isInitialized = false
    private val pendingReadyCallbacks = mutableListOf<() -> Unit>()
    private var interstitialAd: InterstitialAd? = null
    private var isLoadingInterstitial = false
    private var lastShownTimestamp = 0L

    fun initializeIfNeeded(context: Context, onReady: (() -> Unit)? = null) {
        if (isInitialized) {
            onReady?.invoke()
            return
        }
        synchronized(pendingReadyCallbacks) {
            onReady?.let { pendingReadyCallbacks.add(it) }
        }
        if (initializing.compareAndSet(false, true)) {
            runCatching {
                MobileAds.initialize(context.applicationContext) {
                    isInitialized = true
                    initializing.set(false)
                    Log.d(TAG, "Mobile Ads SDK initialized (test mode).")
                    val callbacks = synchronized(pendingReadyCallbacks) {
                        val copy = pendingReadyCallbacks.toList()
                        pendingReadyCallbacks.clear()
                        copy
                    }
                    callbacks.forEach { it.invoke() }
                }
            }.onFailure { err ->
                initializing.set(false)
                synchronized(pendingReadyCallbacks) { pendingReadyCallbacks.clear() }
                Log.w(TAG, "Mobile Ads init skipped: ${err.message}")
            }
        }
    }

    /** Preload an optional interstitial ONLY when online and NOT actively monitoring/recording. */
    fun preloadInterstitial(context: Context, isOnline: Boolean, isMonitoringOrRecording: Boolean) {
        if (!isOnline || isMonitoringOrRecording) return
        if (interstitialAd != null || isLoadingInterstitial) return

        val appContext = context.applicationContext
        initializeIfNeeded(appContext) {
            if (interstitialAd != null || isLoadingInterstitial) return@initializeIfNeeded
            isLoadingInterstitial = true
            val request = AdRequest.Builder().build()

            InterstitialAd.load(
                appContext,
                TEST_INTERSTITIAL_AD_UNIT_ID,
                request,
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                        isLoadingInterstitial = false
                        Log.d(TAG, "Interstitial ad ready.")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        isLoadingInterstitial = false
                        Log.d(TAG, "Interstitial failed to load (expected offline/no fill): ${error.message}")
                    }
                }
            )
        }
    }

    /**
     * Show the optional interstitial when exiting Gallery back to Home.
     * Immediately invokes [onDismissed] if offline, monitoring/recording, cooling down, or not loaded.
     */
    fun showGalleryExitInterstitialIfAllowed(
        activity: Activity?,
        isOnline: Boolean,
        isMonitoringOrRecording: Boolean,
        onDismissed: () -> Unit
    ) {
        val now = System.currentTimeMillis()
        val cooledDown = (now - lastShownTimestamp) >= INTERSTITIAL_COOLDOWN_MS
        val ad = interstitialAd

        if (activity == null || !isOnline || isMonitoringOrRecording || !cooledDown || ad == null) {
            onDismissed()
            return
        }

        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                lastShownTimestamp = System.currentTimeMillis()
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                onDismissed()
            }
        }
        ad.show(activity)
    }
}

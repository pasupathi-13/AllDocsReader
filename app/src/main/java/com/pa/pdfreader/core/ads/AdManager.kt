package com.pa.pdfreader.core.ads

import android.content.Context
import android.view.View
import android.widget.FrameLayout

/**
 * AdManager: Future-ready Ad management for Google AdMob or any banner ad network.
 *
 * When you are ready to display ads:
 * 1. Add Google Mobile Ads SDK dependency to app/build.gradle:
 *    implementation("com.google.android.gms:play-services-ads:23.0.0")
 * 2. Add your AdMob Application ID to AndroidManifest.xml:
 *    <meta-data
 *        android:name="com.google.android.gms.ads.APPLICATION_ID"
 *        android:value="ca-app-pub-XXXXXXXXXXXXXXXX~XXXXXXXXXX"/>
 * 3. Set [isAdsEnabled] = true below, and update [bannerAdUnitId].
 */
object AdManager {

    /**
     * Set to true when you want to show ads in the app.
     */
    var isAdsEnabled: Boolean = false

    /**
     * Google AdMob Test Banner ID: ca-app-pub-3940256099942544/6300978111
     * Replace with your production AdMob Banner Unit ID when launching.
     */
    var bannerAdUnitId: String = "ca-app-pub-3940256099942544/6300978111"

    /**
     * Initializes ad container space.
     * When ads are disabled (current state), container is set to GONE to keep the UI clean.
     * When ads are enabled in future, container is displayed without breaking screen layouts.
     */
    fun setupBannerAd(container: FrameLayout?, placeholderCard: View? = null) {
        if (container == null) return

        if (isAdsEnabled) {
            container.visibility = View.VISIBLE
            placeholderCard?.visibility = View.VISIBLE
        } else {
            container.visibility = View.GONE
            placeholderCard?.visibility = View.GONE
        }
    }

    /**
     * Convenience method to load or setup banner ads.
     */
    fun loadBanner(context: Context? = null, container: FrameLayout? = null) {
        setupBannerAd(container)
    }
}

package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.SlateSurface
import com.example.util.AdManager
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

/**
 * Small, non-intrusive Google AdMob banner slot.
 *
 * Strictly rendered ONLY when:
 * 1. The user is on Home (standby) or Gallery screen.
 * 2. Device has validated internet connectivity ([isOnline] == true).
 * 3. Camera monitoring / recording is NOT active ([isMonitoringOrRecording] == false).
 */
@Composable
fun ConditionalBannerAd(
    isOnline: Boolean,
    isMonitoringOrRecording: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isOnline || isMonitoringOrRecording) return

    val isPreview = LocalInspectionMode.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(SlateSurface)
            .border(width = 0.5.dp, color = BorderSubtle)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isPreview) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .height(50.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.ad_test_placeholder),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                factory = { context ->
                    AdView(context).apply {
                        setAdSize(AdSize.BANNER)
                        adUnitId = AdManager.TEST_BANNER_AD_UNIT_ID
                        AdManager.initializeIfNeeded(context) {
                            post {
                                runCatching { loadAd(AdRequest.Builder().build()) }
                            }
                        }
                    }
                },
                onRelease = { adView ->
                    runCatching { adView.destroy() }
                }
            )
        }
    }
}

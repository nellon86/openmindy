package com.katoaapps.openminilaunch.ui.settings

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.katoaapps.openminilaunch.R
import com.katoaapps.openminilaunch.features.apps.AppUsageRanking
import com.katoaapps.openminilaunch.ui.components.SettingsRow

/** Forget which apps are opened most, so search goes back to name order. */
@Composable
internal fun AppUsageRankingSettingsRow() {
    val context = LocalContext.current
    remember(context) { AppUsageRanking.ensureLoaded(context) }
    // Read so the row enables itself again after the next launch.
    AppUsageRanking.revision.intValue
    SettingsRow(
        title = stringResource(R.string.app_usage_clear),
        subtitle = stringResource(R.string.app_usage_clear_description),
        icon = Icons.Default.History,
        enabled = !AppUsageRanking.isEmpty,
        onClick = {
            AppUsageRanking.clear()
            Toast.makeText(context, R.string.app_usage_cleared, Toast.LENGTH_SHORT).show()
        },
    )
}

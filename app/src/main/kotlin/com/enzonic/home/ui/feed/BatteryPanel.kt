package com.enzonic.home.ui.feed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.enzonic.home.ui.Glyphs

private data class Battery(val percent: Int, val charging: Boolean, val full: Boolean)

private fun Intent.battery(): Battery? {
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    val status = getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    return Battery(level * 100 / scale, status == BatteryManager.BATTERY_STATUS_CHARGING, status == BatteryManager.BATTERY_STATUS_FULL)
}

@Composable
internal fun BatteryPanel(modifier: Modifier) {
    val context = LocalContext.current
    var battery by remember { mutableStateOf<Battery?>(null) }
    LifecycleStartEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                battery = intent.battery()
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        battery = ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)?.battery()
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    val now = battery
    BoxWithConstraints(modifier.fillMaxSize().semantics(mergeDescendants = true) {}, contentAlignment = Alignment.CenterStart) {
        val wide = maxWidth >= 120.dp
        val typography = MaterialTheme.typography
        val figure = atMost(typography.titleLarge.fontSize, min(maxWidth / 2.8f, maxHeight * 0.7f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (wide) Icon(if (now?.charging == true) Glyphs.Charge else Glyphs.Battery, null)
            Fit {
                Text(
                    now?.let { "${it.percent}%" } ?: "Battery",
                    style = typography.titleLarge.copy(fontSize = figure, lineHeight = figure * 1.2f).onPanel(),
                    maxLines = 1,
                    softWrap = false,
                )
                val detail = when {
                    now == null -> "Reading level"
                    now.full -> "Full"
                    now.charging -> "Charging"
                    else -> "On battery"
                }
                Text(detail, style = typography.bodySmall.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

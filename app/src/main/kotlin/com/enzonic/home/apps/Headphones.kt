package com.enzonic.home.apps

import android.content.pm.ApplicationInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.enzonic.home.Graph
import com.enzonic.home.notifications.ChosenApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** Off until someone turns it on. [apps] empty means Home picks music and podcast apps itself. */
@Serializable
data class HeadphonePrefs(val enabled: Boolean = false, val apps: Set<ChosenApp> = emptySet())

/**
 * The chosen apps, or else those Android calls audio apps, one per package and profile and never one in [excluded].
 * Generic so that it can be tested without Android's app classes.
 */
fun <T> headphoneOffers(
    apps: List<T>,
    key: (T) -> PackageKey,
    category: (T) -> Int,
    prefs: HeadphonePrefs,
    excluded: Set<PackageKey>,
): List<T> {
    if (!prefs.enabled) return emptyList()
    val chosen = prefs.apps.map { PackageKey(it.pkg, it.user) }.toSet()
    return apps.filter {
        val pkg = key(it)
        pkg !in excluded && if (chosen.isEmpty()) category(it) == ApplicationInfo.CATEGORY_AUDIO else pkg in chosen
    }.distinctBy(key)
}

/** Whether headphones are connected, and the apps to offer then. Reads the audio outputs, so needs no Bluetooth permission. */
class Headphones(private val graph: Graph) {
    private val prefs = graph.store("headphones", HeadphonePrefs.serializer(), HeadphonePrefs())
    val state: StateFlow<HeadphonePrefs> = prefs.state
    private val audio = graph.app.getSystemService(AudioManager::class.java)
    private val _connected = MutableStateFlow(plugged())

    /** Bluetooth speakers and cars count too: Android does not tell them apart from headphones. */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    init {
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    _connected.value = plugged()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    _connected.value = plugged()
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    fun update(change: (HeadphonePrefs) -> HeadphonePrefs) = prefs.update(change)

    /** Which of [apps] to offer while headphones are connected. Read [connected] to know when. */
    fun offers(apps: List<AppInfo>): List<AppInfo> {
        val hidden = graph.focus.config.value.hidden.map { PackageKey(it.pkg, it.user) }.toSet()
        return headphoneOffers(apps, { PackageKey(it.key.pkg, it.key.user) }, { it.category }, prefs.value, hidden + graph.focus.quiet.value)
    }

    private fun plugged(): Boolean = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        when (it.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            -> true
            else -> Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }
}

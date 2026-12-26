package com.enzonic.home.search

import android.provider.Settings
import com.enzonic.home.apps.Match

/** A settings page search can open. [target] is an Android action, or the key of one of Home's own pages. */
data class SettingHit(val title: String, val keywords: String, val target: String, val ofHome: Boolean = false)

/** A title match first, then a keyword that starts with what was typed. One letter finds nothing. */
fun matchSettings(all: List<SettingHit>, query: String, limit: Int = 5): List<SettingHit> {
    if (query.trim().length < 2) return emptyList()
    return all.map { hit ->
        val title = Match.score(hit.title, query)
        // Keywords count from the start of a word or as several words, never as initials, and below any title match.
        val keyword = Match.score(hit.keywords, query).takeIf { it >= 80 || it == 60 }?.let { 40 } ?: 0
        hit to maxOf(title, keyword)
    }.filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(limit)
        .map { it.first }
}

/**
 * [pages] without those nothing on the phone [opens]. If even the main settings page is not seen,
 * the check itself is blind, so all of them stay.
 */
fun openablePages(pages: List<SettingHit>, opens: (String) -> Boolean): List<SettingHit> =
    if (!opens(Settings.ACTION_SETTINGS)) pages else pages.filter { it.ofHome || opens(it.target) }

private fun page(title: String, action: String, keywords: String) = SettingHit(title, keywords, action)

val androidSettings: List<SettingHit> = listOf(
    page("All Android settings", Settings.ACTION_SETTINGS, "system preferences"),
    page("Wi-Fi", Settings.ACTION_WIFI_SETTINGS, "wifi wlan wireless internet network hotspot"),
    page("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, "pair headphones speaker devices"),
    page("Network and internet", Settings.ACTION_WIRELESS_SETTINGS, "hotspot tethering connections"),
    page("Mobile network", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, "sim carrier roaming cellular signal 5g"),
    page("Data usage", Settings.ACTION_DATA_USAGE_SETTINGS, "mobile data limit"),
    page("Aeroplane mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS, "airplane flight offline"),
    page("VPN", Settings.ACTION_VPN_SETTINGS, "virtual private network"),
    page("NFC", Settings.ACTION_NFC_SETTINGS, "contactless tap to pay"),
    page("Cast", Settings.ACTION_CAST_SETTINGS, "screen mirroring tv chromecast"),
    page("Display", Settings.ACTION_DISPLAY_SETTINGS, "brightness dark theme font size screen timeout rotate"),
    page("Night light", Settings.ACTION_NIGHT_DISPLAY_SETTINGS, "blue light eye comfort warm"),
    page("Screen saver", Settings.ACTION_DREAM_SETTINGS, "daydream idle"),
    page("Sound and vibration", Settings.ACTION_SOUND_SETTINGS, "volume ringtone silent mute do not disturb"),
    page("Battery saver", Settings.ACTION_BATTERY_SAVER_SETTINGS, "power saving charge"),
    page("Storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "space memory files full"),
    page("Apps", Settings.ACTION_APPLICATION_SETTINGS, "installed applications permissions uninstall"),
    page("Default apps", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "browser phone sms"),
    page("Home app", Settings.ACTION_HOME_SETTINGS, "launcher default home screen"),
    page("Notification access", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, "read notifications permission"),
    page("Usage access", Settings.ACTION_USAGE_ACCESS_SETTINGS, "screen time permission"),
    page("Location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, "gps maps position"),
    page("Security", Settings.ACTION_SECURITY_SETTINGS, "screen lock pin password fingerprint"),
    page("Privacy", Settings.ACTION_PRIVACY_SETTINGS, "permissions camera microphone"),
    page("Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, "talkback magnification captions"),
    page("Date and time", Settings.ACTION_DATE_SETTINGS, "clock timezone zone"),
    page("Language", Settings.ACTION_LOCALE_SETTINGS, "locale region"),
    page("Keyboard", Settings.ACTION_INPUT_METHOD_SETTINGS, "input typing autocorrect"),
    page("Accounts and sync", Settings.ACTION_SYNC_SETTINGS, "google email add account backup"),
    page("Printing", Settings.ACTION_PRINT_SETTINGS, "printer"),
    page("About phone", Settings.ACTION_DEVICE_INFO_SETTINGS, "android version model number software update"),
    page("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "usb debugging adb"),
)

package com.enzonic.home.feed

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** The name of a place found by location when the phone cannot look up what the area is called. */
const val HERE = "My location"

/** Places called [query], or null when the phone's address lookup fails. */
suspend fun searchPlaces(context: Context, query: String): List<Place>? = withContext(Dispatchers.IO) {
    runCatching {
        @Suppress("DEPRECATION")
        val found = Geocoder(context).getFromLocationName(query, 5).orEmpty()
        found.filter { it.hasLatitude() && it.hasLongitude() }.map {
            Place(it.label(query), roundCoordinate(it.latitude), roundCoordinate(it.longitude))
        }.distinct()
    }.getOrNull()
}

private fun Address.label(fallback: String): String {
    val town = locality ?: subAdminArea ?: featureName ?: fallback
    return listOfNotNull(town, adminArea?.takeIf { it != town }, countryName?.takeIf { it != town }).joinToString(", ")
}

/** Where the phone roughly is. Needs ACCESS_COARSE_LOCATION; null when Android can't say. */
suspend fun roughPlace(context: Context): Place? = withContext(Dispatchers.IO) {
    val location = locate(context) ?: return@withContext null
    val lat = roundCoordinate(location.latitude)
    val lon = roundCoordinate(location.longitude)
    val name = runCatching {
        @Suppress("DEPRECATION")
        Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()?.locality
    }.getOrNull()
    Place(name ?: HERE, lat, lon)
}

@SuppressLint("MissingPermission")
private suspend fun locate(context: Context): Location? {
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    val enabled = runCatching { manager.getProviders(true) }.getOrDefault(emptyList())
    val known = enabled.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    if (known != null && System.currentTimeMillis() - known.time < 6 * 3_600_000L) return known
    val provider = listOfNotNull("fused".takeIf { Build.VERSION.SDK_INT >= 31 }, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { it in enabled } ?: return known
    val fresh = withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine<Location?> { done ->
            val cancel = CancellationSignal()
            done.invokeOnCancellation { cancel.cancel() }
            runCatching {
                LocationManagerCompat.getCurrentLocation(manager, provider, cancel, context.mainExecutor) { if (done.isActive) done.resume(it) }
            }.onFailure { if (done.isActive) done.resume(null) }
        }
    }
    return fresh ?: known
}

package com.example.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

data class CreditLocationData(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val capturedAt: Long? = null,
    val label: String? = null,
    val status: String = CreditLocationHelper.STATUS_UNAVAILABLE
)

object CreditLocationHelper {

    const val STATUS_CAPTURED = "CAPTURED"
    const val STATUS_PERMISSION_DENIED = "PERMISSION_DENIED"
    const val STATUS_LOCATION_DISABLED = "LOCATION_DISABLED"
    const val STATUS_UNAVAILABLE = "UNAVAILABLE"

    private const val FRESH_CACHE_MAX_AGE_MS = 120_000L
    private const val FRESH_CACHE_MAX_ACCURACY_M = 120f
    private const val CURRENT_LOCATION_TIMEOUT_MS = 1_800L
    private const val GEOCODE_TIMEOUT_MS = 750L

    fun hasFineLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCoarseLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasAnyLocationPermission(context: Context): Boolean {
        return hasFineLocationPermission(context) || hasCoarseLocationPermission(context)
    }

    fun isLocationEnabled(context: Context): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return try {
            LocationManagerCompat.isLocationEnabled(locationManager)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun captureCurrentLocation(context: Context): CreditLocationData {
        val hasFine = hasFineLocationPermission(context)
        val hasCoarse = hasCoarseLocationPermission(context)
        if (!hasFine && !hasCoarse) {
            return CreditLocationData(status = STATUS_PERMISSION_DENIED)
        }

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return CreditLocationData(status = STATUS_UNAVAILABLE)

        val enabled = try {
            LocationManagerCompat.isLocationEnabled(locationManager)
        } catch (_: Exception) {
            false
        }
        if (!enabled) {
            return CreditLocationData(status = STATUS_LOCATION_DISABLED)
        }

        val providers = buildAllowedProviders(hasFine)
        val bestLastKnown = findBestLastKnownLocation(locationManager, providers)
        val now = System.currentTimeMillis()

        val chosenLocation = if (
            bestLastKnown != null &&
            (now - bestLastKnown.time) in 0..FRESH_CACHE_MAX_AGE_MS &&
            (!bestLastKnown.hasAccuracy() || bestLastKnown.accuracy <= FRESH_CACHE_MAX_ACCURACY_M)
        ) {
            bestLastKnown
        } else {
            val activeProvider = selectBestActiveProvider(locationManager, hasFine)
            val freshLocation = if (activeProvider != null) {
                withTimeoutOrNull(CURRENT_LOCATION_TIMEOUT_MS) {
                    requestSingleLocation(context, locationManager, activeProvider)
                }
            } else {
                null
            }
            freshLocation ?: bestLastKnown
        }

        if (chosenLocation == null) {
            return CreditLocationData(status = STATUS_UNAVAILABLE)
        }

        val capturedAt = System.currentTimeMillis()
        val label = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
            reverseGeocodeNonBlocking(context, chosenLocation.latitude, chosenLocation.longitude)
        }

        return CreditLocationData(
            latitude = chosenLocation.latitude,
            longitude = chosenLocation.longitude,
            accuracyMeters = if (chosenLocation.hasAccuracy()) chosenLocation.accuracy else null,
            capturedAt = capturedAt,
            label = label,
            status = STATUS_CAPTURED
        )
    }

    private fun buildAllowedProviders(hasFine: Boolean): List<String> {
        return buildList {
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.PASSIVE_PROVIDER)
        }
    }

    private fun findBestLastKnownLocation(
        locationManager: LocationManager,
        providers: List<String>
    ): Location? {
        var best: Location? = null
        for (provider in providers) {
            val candidate = try {
                @Suppress("MissingPermission")
                locationManager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: Exception) {
                null
            } ?: continue

            if (isBetterLocation(candidate, best)) {
                best = candidate
            }
        }
        return best
    }

    private fun selectBestActiveProvider(
        locationManager: LocationManager,
        hasFine: Boolean
    ): String? {
        val ordered = buildList {
            if (hasFine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
        }
        return ordered.firstOrNull { provider ->
            try {
                locationManager.isProviderEnabled(provider)
            } catch (_: Exception) {
                false
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocation(
        context: Context,
        locationManager: LocationManager,
        provider: String
    ): Location? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val cancellationSignal = CancellationSignal()
            continuation.invokeOnCancellation {
                try {
                    cancellationSignal.cancel()
                } catch (_: Exception) {
                }
            }
            try {
                LocationManagerCompat.getCurrentLocation(
                    locationManager,
                    provider,
                    cancellationSignal,
                    ContextCompat.getMainExecutor(context)
                ) { location ->
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                }
            } catch (_: SecurityException) {
                if (continuation.isActive) continuation.resume(null)
            } catch (_: Exception) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    private fun isBetterLocation(candidate: Location, currentBest: Location?): Boolean {
        if (currentBest == null) return true
        val timeDelta = candidate.time - currentBest.time
        val isSignificantlyNewer = timeDelta > 60_000L
        val isSignificantlyOlder = timeDelta < -60_000L

        if (isSignificantlyNewer) return true
        if (isSignificantlyOlder) return false

        val accuracyDelta = (candidate.accuracy - currentBest.accuracy).toInt()
        val isMoreAccurate = accuracyDelta < 0
        val isSlightlyLessAccurate = accuracyDelta <= 100
        return isMoreAccurate || (timeDelta >= 0 && isSlightlyLessAccurate)
    }

    internal suspend fun reverseGeocodeNonBlocking(
        context: Context,
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        val geocoder = try {
            Geocoder(context, Locale.getDefault())
        } catch (_: Exception) {
            return@withContext null
        }

        val addresses: List<Address>? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        geocoder.getFromLocation(
                            latitude,
                            longitude,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(results: MutableList<Address>) {
                                    if (continuation.isActive) continuation.resume(results)
                                }

                                override fun onError(errorMessage: String?) {
                                    if (continuation.isActive) continuation.resume(null)
                                }
                            }
                        )
                    } catch (_: Exception) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1)
            }
        } catch (_: Exception) {
            null
        }

        formatAddressLabel(addresses?.firstOrNull())
    }

    internal fun formatAddressLabel(address: Address?): String? {
        if (address == null) return null
        val country = address.countryName?.takeIf { it.isNotBlank() }
        val region = address.adminArea?.takeIf { it.isNotBlank() }
            ?: address.subAdminArea?.takeIf { it.isNotBlank() }
        val city = address.locality?.takeIf { it.isNotBlank() }
            ?: address.subLocality?.takeIf { it.isNotBlank() }
            ?: address.subAdminArea?.takeIf { it.isNotBlank() }
        val parts = listOfNotNull(country, region, city).distinct()
        return parts.joinToString(", ").ifBlank { null }
    }

    fun displayAddressOrFallback(locationLabel: String?): String {
        return locationLabel?.trim()?.takeIf { it.isNotBlank() }
            ?: "Adresse complète indisponible (position hors-ligne enregistrée)"
    }

    fun formatCoordinates(latitude: Double, longitude: Double): String {
        return String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
    }

    fun formatAccuracy(accuracyMeters: Float?): String? {
        val acc = accuracyMeters?.takeIf { it > 0f } ?: return null
        return "±${acc.toInt()} m"
    }

    fun formatCaptureTime(capturedAt: Long?): String? {
        val ts = capturedAt?.takeIf { it > 0L } ?: return null
        return SimpleDateFormat("dd/MM/yyyy • HH:mm", Locale.getDefault()).format(Date(ts))
    }

    fun statusDisplayText(status: String?): String {
        return when (status) {
            STATUS_CAPTURED -> "Position enregistrée"
            STATUS_PERMISSION_DENIED -> "Permission localisation refusée"
            STATUS_LOCATION_DISABLED -> "Localisation désactivée"
            STATUS_UNAVAILABLE -> "Localisation non disponible"
            null -> "Non enregistrée (ancien crédit)"
            else -> "Localisation non disponible"
        }
    }

    fun copyCoordinates(context: Context, latitude: Double, longitude: Double) {
        val coords = formatCoordinates(latitude, longitude)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Coordonnées Hitrosa", coords))
        Toast.makeText(context, "Coordonnées copiées", Toast.LENGTH_SHORT).show()
    }

    fun openInMaps(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String? = null
    ) {
        val labelSuffix = label?.takeIf { it.isNotBlank() } ?: "Crédit Hitrosa"
        val encodedLabel = Uri.encode(labelSuffix)
        val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Aucune application de carte installée", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, "Impossible d'ouvrir la carte", Toast.LENGTH_SHORT).show()
        }
    }
}

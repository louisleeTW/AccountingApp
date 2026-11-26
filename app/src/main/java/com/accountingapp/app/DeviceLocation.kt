package com.accountingapp.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor
import kotlin.coroutines.resume

private const val FUSED_PROVIDER_NAME = "fused"
private const val NETWORK_PROVIDER_NAME = "network"
private const val GPS_PROVIDER_NAME = "gps"

/** The permission is given with the exact or the approximate location (the system dialog lets the user choose). */
internal fun locationPermissionGranted(fine: Boolean, coarse: Boolean): Boolean = fine || coarse

/**
 * The provider that gives the current position once: the fused provider from Android 12, then the network provider (fast, and
 * allowed with the approximate location), then the satellite provider (only with the exact location). A provider that is
 * switched off is skipped. Null when no provider may be used, so the position is not available.
 */
internal fun chooseLocationProvider(sdk: Int, fine: Boolean, coarse: Boolean, enabled: (String) -> Boolean): String? {
    if (!locationPermissionGranted(fine, coarse)) return null
    val order = buildList {
        if (sdk >= Build.VERSION_CODES.S) add(FUSED_PROVIDER_NAME)
        add(NETWORK_PROVIDER_NAME)
        if (fine) add(GPS_PROVIDER_NAME)
    }
    return order.firstOrNull(enabled)
}

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * The device position for the store list and the store dialog (商店.md 位置). The position stays on the device: it goes to the
 * page logic only, no map is shown and nothing is sent.
 *
 * [askPermission] shows the system question and returns whether the location was allowed. It is asked only when the permission
 * is not given yet; the system decides whether a question shows or the earlier answer is used. The 10 second limit is applied
 * by `LocationRequest` of `:shared` from the answer on.
 */
class DeviceLocationSource(
    private val context: Context,
    private val askPermission: suspend () -> Boolean,
) : LocationSource {
    override suspend fun permissionGranted(): Boolean = granted() || askPermission()

    private fun granted(): Boolean = locationPermissionGranted(fine = has(Manifest.permission.ACCESS_FINE_LOCATION), coarse = has(Manifest.permission.ACCESS_COARSE_LOCATION))

    private fun has(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    override suspend fun positionOrNull(): GeoPoint? {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val provider = chooseLocationProvider(
            sdk = Build.VERSION.SDK_INT,
            fine = has(Manifest.permission.ACCESS_FINE_LOCATION),
            coarse = has(Manifest.permission.ACCESS_COARSE_LOCATION),
            enabled = { name -> runCatching { manager.isProviderEnabled(name) }.getOrDefault(false) },
        ) ?: return null
        val fix = try {
            currentFix(manager, provider)
        } catch (e: SecurityException) {
            null
        }
        return fix?.let { GeoPoint(it.latitude, it.longitude) }
    }

    @Suppress("MissingPermission")
    private suspend fun currentFix(manager: LocationManager, provider: String): Location? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) currentFixSince30(manager, provider) else legacyFix(manager, provider)

    @RequiresApi(Build.VERSION_CODES.R)
    @Suppress("MissingPermission")
    private suspend fun currentFixSince30(manager: LocationManager, provider: String): Location? {
        val handler = Handler(Looper.getMainLooper())
        val executor = Executor { handler.post(it) }
        return suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            manager.getCurrentLocation(provider, signal, executor) { location -> if (continuation.isActive) continuation.resume(location) }
        }
    }

    /** Before Android 11 there is no one-time request with a result: a listener is registered and removed when the wait ends. */
    @Suppress("MissingPermission", "DEPRECATION")
    private suspend fun legacyFix(manager: LocationManager, provider: String): Location? = awaitLegacyFix(
        request = { listener -> manager.requestSingleUpdate(provider, listener, Looper.getMainLooper()) },
        remove = { listener -> manager.removeUpdates(listener) },
    )
}

/**
 * The wait for one position of a [LocationListener] (before Android 11): [request] gives the new listener to the system, and
 * [remove] takes the same listener back when the wait ends for any reason (position, provider switched off, timeout, cancel).
 */
@Suppress("DEPRECATION")
internal suspend fun awaitLegacyFix(request: (LocationListener) -> Unit, remove: (LocationListener) -> Unit): Location? {
    var registered: LocationListener? = null
    return awaitOneDelivery<Location>(
        register = { deliver ->
            val listener = OneShotListener(deliver)
            registered = listener
            request(listener)
        },
        unregister = { registered?.let(remove) },
    )
}

/** The listener of the one-time request: a position, or a provider that is switched off (no position), ends the wait. */
@Suppress("DEPRECATION")
internal class OneShotListener(private val deliver: (Location?) -> Unit) : LocationListener {
    override fun onLocationChanged(location: Location) = deliver(location)

    override fun onProviderDisabled(provider: String) = deliver(null)

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
}

/**
 * Waits for the first delivery of a one-time request. [register] starts the request and gets the function that hands the
 * result over (null: no result). [unregister] runs when the wait ends for any reason (result, no result, cancel), so the
 * request never stays registered with the system. A second delivery changes nothing.
 */
internal suspend fun <T : Any> awaitOneDelivery(register: (deliver: (T?) -> Unit) -> Unit, unregister: () -> Unit): T? {
    val result = CompletableDeferred<T?>()
    register { result.complete(it) }
    try {
        return result.await()
    } finally {
        unregister()
    }
}

/**
 * The position source of the screens that ask for the location: the system permission question shows through the activity
 * result of the screen that calls this. One source per composition.
 */
@Composable
fun rememberDeviceLocationSource(): LocationSource {
    val context = LocalContext.current
    val answers = remember { Channel<Boolean>(Channel.CONFLATED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        answers.trySend(grants.values.any { it })
    }
    return remember(context) {
        DeviceLocationSource(context) {
            // An answer of an earlier question that nobody waited for must not answer this one.
            answers.tryReceive()
            withContext(Dispatchers.Main) { launcher.launch(LOCATION_PERMISSIONS) }
            answers.receive()
        }
    }
}

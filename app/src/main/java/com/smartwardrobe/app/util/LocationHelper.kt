package com.smartwardrobe.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 一次性定位（GPS / 网络），失败时回退到最近一次已知位置。
 */
object LocationHelper {

    fun hasPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun requestCurrent(context: Context, onResult: (Location) -> Unit, onError: (String) -> Unit) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            onError("当前设备不支持定位")
            return
        }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
        if (providers.isEmpty()) {
            onError("系统定位服务未开启，请先打开定位或手动搜索城市")
            return
        }

        val finished = AtomicBoolean(false)
        val mainHandler = Handler(Looper.getMainLooper())
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (finished.compareAndSet(false, true)) {
                    manager.removeUpdates(this)
                    onResult(location)
                }
            }

            override fun onProviderDisabled(provider: String) {}

            override fun onProviderEnabled(provider: String) {}

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }

        try {
            manager.requestLocationUpdates(providers.first(), 1000L, 0f, listener, Looper.getMainLooper())
        } catch (e: Exception) {
            finished.set(true)
            onError("定位请求失败：${e.message}")
            return
        }

        mainHandler.postDelayed({
            if (finished.compareAndSet(false, true)) {
                manager.removeUpdates(listener)
                val lastKnown = providers
                    .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                    .maxByOrNull { it.time }
                if (lastKnown != null) {
                    onResult(lastKnown)
                } else {
                    onError("定位超时，请到室外重试或手动搜索城市")
                }
            }
        }, 12_000L)
    }
}

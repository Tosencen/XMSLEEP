package org.xmsleep.app.ui

import kotlinx.coroutines.withContext
import org.xmsleep.app.utils.Logger
import org.xmsleep.app.weather.WeatherData
import org.xmsleep.app.weather.WeatherService
import org.xmsleep.app.weather.WeatherSoundMapper

/**
 * 获取位置信息（优先缓存位置，若无则主动请求一次定位）
 * @return Location 或 null
 */
@Suppress("MissingPermission")
private fun obtainLocation(context: android.content.Context): android.location.Location? {
    return try {
        val locationManager = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager

        // 优先使用缓存的位置
        val cached = locationManager.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
            ?: locationManager.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
        if (cached != null) return cached

        // 缓存为空时，尝试主动请求一次定位
        // 注意：requestSingleUpdate 是阻塞调用，不应在主线程执行
        var result: android.location.Location? = null
        if (locationManager.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) {
            try {
                locationManager.requestSingleUpdate(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    object : android.location.LocationListener {
                        override fun onLocationChanged(location: android.location.Location) { result = location }
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                    },
                    android.os.Looper.getMainLooper()
                )
                // 等待定位结果，最多3秒
                var waited = 0
                while (result == null && waited < 3000) {
                    Thread.sleep(100)
                    waited += 100
                }
            } catch (e: Exception) {
                Logger.w("WeatherHelper", "主动定位失败: ${e.message}")
            }
        }
        result
    } catch (e: Exception) {
        Logger.e("WeatherHelper", "获取位置失败: ${e.message}")
        null
    }
}

/**
 * 获取并刷新天气数据
 * @return 刷新成功返回 WeatherData，失败返回 null
 */
internal suspend fun fetchAndRefreshWeather(context: android.content.Context): WeatherData? {
    // 检查位置权限
    val hasLocationPermission = androidx.core.content.ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.ACCESS_COARSE_LOCATION
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    if (!hasLocationPermission) return null

    return try {
        withContext(kotlinx.coroutines.Dispatchers.IO) {
            val location = obtainLocation(context) ?: return@withContext null

            val weatherService = WeatherService()
            val result = weatherService.getWeather(location.latitude, location.longitude, context)
            result.onSuccess { data ->
                WeatherSoundMapper.saveLastWeather(
                    context, data.weatherCode,
                    location.latitude, location.longitude,
                    data.temperature, data.cityName,
                    data.humidity, data.feelsLike, data.isDay,
                    data.source
                )
            }.getOrNull()
        }
    } catch (e: Exception) {
        Logger.e("SoundsScreen", "获取天气失败: ${e.message}")
        null
    }
}

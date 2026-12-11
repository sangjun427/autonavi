package com.autonavi.app

import android.content.Context
import android.location.Geocoder
import java.util.Locale

/** 주소 → 좌표. 카카오 키가 있으면 카카오, 없으면 폰 내장 지오코더 사용 (백그라운드에서 호출) */
object Locator {
    fun locate(ctx: Context, address: String): KakaoGeocoder.Point? {
        val key = Prefs(ctx).kakaoRestKey
        if (key.isNotBlank()) KakaoGeocoder.geocode(key, address)?.let { return it }
        return try {
            @Suppress("DEPRECATION")
            Geocoder(ctx, Locale.KOREA).getFromLocationName(address, 1)
                ?.firstOrNull()
                ?.let { KakaoGeocoder.Point(it.latitude, it.longitude) }
        } catch (e: Exception) {
            null
        }
    }
}

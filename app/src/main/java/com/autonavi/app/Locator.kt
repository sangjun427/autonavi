package com.autonavi.app

import android.content.Context

/**
 * 주소 → 좌표. 정확도를 위해 카카오 주소검색만 사용.
 * (폰 내장 지오코더는 한국 주소에서 엉뚱한 위치가 나올 수 있어 사용하지 않음)
 * 키가 없거나 못 찾으면 null → 내비 '검색 화면'으로 열어 직접 확인하게 함
 */
object Locator {
    fun locate(ctx: Context, address: String): KakaoGeocoder.Point? {
        val key = Prefs(ctx).kakaoRestKey
        if (key.isBlank()) return null
        return KakaoGeocoder.geocode(key, address)
    }
}

package com.autonavi.app

import android.content.Context

/** 설정값 저장 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("autonavi", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    /** tmap / kakaonavi / kakaomap */
    var naviApp: String
        get() = sp.getString("navi", "tmap")!!
        set(v) = sp.edit().putString("navi", v).apply()

    /** true면 '수락/픽업완료' 안 눌러도 새 주소가 뜨면 바로 안내 */
    var autoOnNewAddress: Boolean
        get() = sp.getBoolean("autoNew", false)
        set(v) = sp.edit().putBoolean("autoNew", v).apply()

    /** 감지할 앱 패키지 이름에 포함된 글자 */
    var packageFilter: String
        get() = sp.getString("pkg", "coupang")!!
        set(v) = sp.edit().putString("pkg", v).apply()

    var kakaoRestKey: String
        get() = sp.getString("rest", "")!!
        set(v) = sp.edit().putString("rest", v).apply()

    var kakaoNativeKey: String
        get() = sp.getString("native", "")!!
        set(v) = sp.edit().putString("native", v).apply()

    /** 내비 도착 시 배달앱으로 자동 복귀 */
    var returnOnArrive: Boolean
        get() = sp.getBoolean("returnOnArrive", true)
        set(v) = sp.edit().putBoolean("returnOnArrive", v).apply()

    /** 주소를 감지한 배달앱 패키지 (복귀 대상) */
    var deliveryPackage: String
        get() = sp.getString("deliveryPkg", "")!!
        set(v) = sp.edit().putString("deliveryPkg", v).apply()

    /** 이 시각까지 내비 안내 중으로 간주 */
    var naviActiveUntil: Long
        get() = sp.getLong("naviUntil", 0L)
        set(v) = sp.edit().putLong("naviUntil", v).apply()

    var destLat: String
        get() = sp.getString("destLat", "")!!
        set(v) = sp.edit().putString("destLat", v).apply()

    var destLng: String
        get() = sp.getString("destLng", "")!!
        set(v) = sp.edit().putString("destLng", v).apply()

    /** 통화 중 내비 안내 대신 읽어주기 */
    var callGuide: Boolean
        get() = sp.getBoolean("callGuide", true)
        set(v) = sp.edit().putBoolean("callGuide", v).apply()

    /** false = 내비 읽어주기 전용 모드 (자동 길찾기 등 숨김) */
    var fullMode: Boolean
        get() = sp.getBoolean("fullMode", false)
        set(v) = sp.edit().putBoolean("fullMode", v).apply()

    /** 통화 아닐 때도 후면 카메라 경고음 */
    var rearAlways: Boolean
        get() = sp.getBoolean("rearAlways", true)
        set(v) = sp.edit().putBoolean("rearAlways", v).apply()

    /** 음량 0~100 */
    var voiceVolume: Int
        get() = sp.getInt("voiceVol", 100)
        set(v) = sp.edit().putInt("voiceVol", v).apply()

    var beepVolume: Int
        get() = sp.getInt("beepVol", 100)
        set(v) = sp.edit().putInt("beepVol", v).apply()

    // 디버그용: 마지막으로 읽은 화면
    var lastPackage: String
        get() = sp.getString("lastPkg", "")!!
        set(v) = sp.edit().putString("lastPkg", v).apply()

    var lastDump: String
        get() = sp.getString("lastDump", "")!!
        set(v) = sp.edit().putString("lastDump", v).apply()

    var lastAddress: String
        get() = sp.getString("lastAddr", "")!!
        set(v) = sp.edit().putString("lastAddr", v).apply()
}

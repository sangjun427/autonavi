package com.autonavi.app

import android.app.Application
import com.kakao.sdk.common.KakaoSdk

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        initKakao(this)
    }

    companion object {
        fun initKakao(app: Application) {
            val key = Prefs(app).kakaoNativeKey
            if (key.isNotBlank()) KakaoSdk.init(app, key)
        }
    }
}

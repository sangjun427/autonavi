package com.autonavi.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.kakao.sdk.navi.NaviClient
import com.kakao.sdk.navi.model.CoordType
import com.kakao.sdk.navi.model.Location
import com.kakao.sdk.navi.model.NaviOption
import java.net.URLEncoder

/** 선택한 내비 앱으로 길안내 시작 */
object NaviLauncher {

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** 좌표가 있을 때 (정확한 길안내) */
    fun launch(ctx: Context, app: String, name: String, lat: Double, lng: Double): Boolean =
        launchRoute(ctx, app, name, lat, lng).also { if (it) ArrivalService.start(ctx, lat, lng) }

    private fun launchRoute(ctx: Context, app: String, name: String, lat: Double, lng: Double): Boolean =
        when (app) {
            "kakaonavi" -> launchKakaoNavi(ctx, name, lat, lng)
                || open(ctx, "kakaomap://route?ep=$lat,$lng&by=CAR")
            "kakaomap" -> open(ctx, "kakaomap://route?ep=$lat,$lng&by=CAR")
            else -> open(ctx, "tmap://route?goalname=${enc(name)}&goalx=$lng&goaly=$lat")
        }.also { markActive(ctx, it); if (!it) toast(ctx, "내비 앱을 열 수 없어요. 설치 여부를 확인하세요.") }

    /** 카카오 REST 키가 없을 때: 주소 글자로 검색 화면 열기 */
    fun launchByText(ctx: Context, app: String, address: String): Boolean =
        when (app) {
            "tmap" -> open(ctx, "tmap://search?name=${enc(address)}")
            else -> open(ctx, "kakaomap://search?q=${enc(address)}")
        }.also { markActive(ctx, it); if (!it) toast(ctx, "내비 앱을 열 수 없어요.") }

    private fun markActive(ctx: Context, ok: Boolean) {
        if (ok) Prefs(ctx).naviActiveUntil = System.currentTimeMillis() + 3 * 60 * 60_000L
    }

    private fun launchKakaoNavi(ctx: Context, name: String, lat: Double, lng: Double): Boolean = try {
        if (Prefs(ctx).kakaoNativeKey.isBlank() || !NaviClient.instance.isKakaoNaviInstalled(ctx)) false
        else {
            val intent = NaviClient.instance.navigateIntent(
                Location(name, lng.toString(), lat.toString()),
                NaviOption(coordType = CoordType.WGS84)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            true
        }
    } catch (e: Exception) {
        false
    }

    private fun open(ctx: Context, uri: String): Boolean = try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (e: Exception) {
        false
    }

    private fun toast(ctx: Context, msg: String) =
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}

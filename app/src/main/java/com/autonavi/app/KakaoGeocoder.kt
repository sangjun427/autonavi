package com.autonavi.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 카카오 로컬 API로 주소 → 좌표 변환 (백그라운드 스레드에서 호출) */
object KakaoGeocoder {
    data class Point(val lat: Double, val lng: Double)

    fun geocode(restKey: String, query: String): Point? =
        search("address", restKey, query) ?: search("keyword", restKey, query)

    private fun search(type: String, restKey: String, query: String): Point? = try {
        val url = URL(
            "https://dapi.kakao.com/v2/local/search/$type.json?size=1&query=" +
                URLEncoder.encode(query, "UTF-8")
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "KakaoAK $restKey")
            connectTimeout = 4000
            readTimeout = 4000
        }
        if (conn.responseCode != 200) null else {
            val docs = JSONObject(conn.inputStream.bufferedReader().readText())
                .getJSONArray("documents")
            if (docs.length() == 0) null else {
                val d = docs.getJSONObject(0)
                Point(lat = d.getString("y").toDouble(), lng = d.getString("x").toDouble())
            }
        }
    } catch (e: Exception) {
        null
    }
}

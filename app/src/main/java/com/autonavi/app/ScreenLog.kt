package com.autonavi.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

/** 배달앱 화면 글자 기록 (최근 30개, 분석용) */
object ScreenLog {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("autonavi", Context.MODE_PRIVATE)

    fun add(ctx: Context, text: String) {
        val arr = try { JSONArray(sp(ctx).getString("screenLog", "[]")) } catch (e: Exception) { JSONArray() }
        if (arr.length() > 0 && arr.getJSONObject(0).getString("x") == text) return
        val out = JSONArray().put(JSONObject().put("t", System.currentTimeMillis()).put("x", text))
        for (i in 0 until minOf(arr.length(), 29)) out.put(arr.get(i))
        sp(ctx).edit().putString("screenLog", out.toString()).apply()
    }

    fun export(ctx: Context): String {
        val arr = try { JSONArray(sp(ctx).getString("screenLog", "[]")) } catch (e: Exception) { JSONArray() }
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.KOREA)
        val sb = StringBuilder()
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.getJSONObject(i)
            sb.append("===== ").append(fmt.format(Date(o.getLong("t")))).append(" =====\n")
            sb.append(o.getString("x").replace("\n", " | ")).append("\n\n")
        }
        return sb.toString()
    }

    fun count(ctx: Context) = try { JSONArray(sp(ctx).getString("screenLog", "[]")).length() } catch (e: Exception) { 0 }

    fun clear(ctx: Context) = sp(ctx).edit().remove("screenLog").apply()
}

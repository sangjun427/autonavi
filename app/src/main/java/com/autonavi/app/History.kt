package com.autonavi.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 감지한 주소 기록 (최근 200건) */
object History {
    data class Visit(val time: Long, val address: String)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("autonavi", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Visit> = try {
        val arr = JSONArray(sp(ctx).getString("history", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Visit(o.getLong("t"), o.getString("a"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun add(ctx: Context, address: String) {
        val list = listOf(Visit(System.currentTimeMillis(), address)) + all(ctx)
        val arr = JSONArray()
        list.take(200).forEach { arr.put(JSONObject().put("t", it.time).put("a", it.address)) }
        sp(ctx).edit().putString("history", arr.toString()).apply()
    }

    fun clear(ctx: Context) = sp(ctx).edit().remove("history").apply()
}

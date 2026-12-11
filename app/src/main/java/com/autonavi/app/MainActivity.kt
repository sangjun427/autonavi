package com.autonavi.app

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.*
import com.kakao.sdk.common.util.Utility
import java.util.concurrent.Executors

/** 설정 화면 (XML 없이 코드로 구성) */
class MainActivity : Activity() {

    private lateinit var p: Prefs
    private lateinit var status: TextView
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        fun label(t: String, size: Float = 15f) = TextView(this).apply {
            text = t; textSize = size; setPadding(0, 32, 0, 8)
        }.also { root.addView(it) }
        fun edit(hint: String, value: String) = EditText(this).apply {
            this.hint = hint; setText(value); inputType = InputType.TYPE_CLASS_TEXT
        }.also { root.addView(it) }
        fun button(t: String, onClick: () -> Unit) = Button(this).apply {
            text = t; setOnClickListener { onClick() }
        }.also { root.addView(it) }

        label("오토네비", 24f)
        status = label("")
        button("접근성 설정 열기 (오토네비 켜기)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val enabled = Switch(this).apply { text = "자동 길안내 사용"; isChecked = p.enabled }
        root.addView(enabled)

        label("내비 앱 선택")
        val group = RadioGroup(this)
        val options = listOf("tmap" to "티맵", "kakaonavi" to "카카오내비", "kakaomap" to "카카오맵")
        options.forEachIndexed { i, (key, name) ->
            group.addView(RadioButton(this).apply {
                id = 1000 + i; text = name; isChecked = p.naviApp == key
            })
        }
        root.addView(group)

        val autoNew = Switch(this).apply {
            text = "새 주소 뜨면 바로 안내 (끄면 수락/픽업완료 누를 때만)"
            isChecked = p.autoOnNewAddress
        }
        root.addView(autoNew)

        label("감지할 앱 (패키지 이름 일부)")
        val pkg = edit("coupang", p.packageFilter)
        label("카카오 REST API 키 (주소→좌표, 정확한 길안내용)")
        val rest = edit("없으면 주소 검색 화면으로 열림", p.kakaoRestKey)
        label("카카오 네이티브 앱 키 (카카오내비용)")
        val native = edit("카카오내비 안 쓰면 비워두기", p.kakaoNativeKey)

        button("저장") {
            p.enabled = enabled.isChecked
            p.naviApp = options[(group.checkedRadioButtonId - 1000).coerceIn(0, 2)].first
            p.autoOnNewAddress = autoNew.isChecked
            p.packageFilter = pkg.text.toString().trim().ifBlank { "coupang" }
            p.kakaoRestKey = rest.text.toString().trim()
            p.kakaoNativeKey = native.text.toString().trim()
            App.initKakao(application)
            Toast.makeText(this, "저장했어요", Toast.LENGTH_SHORT).show()
        }

        label("테스트")
        val testAddr = edit("예) 서울 강남구 테헤란로 152", "서울 강남구 테헤란로 152")
        button("이 주소로 길안내 테스트") {
            val addr = testAddr.text.toString()
            io.execute {
                val pt = if (p.kakaoRestKey.isNotBlank()) KakaoGeocoder.geocode(p.kakaoRestKey, addr) else null
                runOnUiThread {
                    if (pt != null) NaviLauncher.launch(this, p.naviApp, addr, pt.lat, pt.lng)
                    else {
                        if (p.kakaoRestKey.isNotBlank()) Toast.makeText(this, "좌표 변환 실패 → 검색으로 열어요", Toast.LENGTH_SHORT).show()
                        NaviLauncher.launchByText(this, p.naviApp, addr)
                    }
                }
            }
        }

        label("디버그: 마지막으로 읽은 배달 앱 화면")
        val dump = TextView(this).apply { textSize = 12f; setTextIsSelectable(true) }
        button("새로고침") {
            dump.text = "앱: ${p.lastPackage}\n인식한 주소: ${p.lastAddress}\n\n${p.lastDump}"
        }
        root.addView(dump)

        label("카카오 키 해시 (카카오 개발자 사이트에 등록)")
        root.addView(TextView(this).apply {
            text = try { Utility.getKeyHash(this@MainActivity) } catch (e: Exception) { "-" }
            setTextIsSelectable(true)
        })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        status.text = if (isServiceOn()) "✅ 접근성 서비스 켜짐" else "❌ 접근성 서비스 꺼짐 — 아래 버튼으로 켜주세요"
    }

    private fun isServiceOn(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, AutoNaviService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }
}

package com.autonavi.app

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import com.kakao.sdk.common.util.Utility
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

/** 메인 화면: 홈 / 기록 / 설정 (XML 없이 코드로 구성) */
class MainActivity : Activity() {

    private val TEAL = 0xFF14B8A6.toInt()
    private val TEAL_LIGHT = 0xFFE6F7F5.toInt()
    private val TEAL_TRACK = 0xFF99E2D9.toInt()
    private val BG = 0xFFF4F5F7.toInt()
    private val WHITE = 0xFFFFFFFF.toInt()
    private val TEXT = 0xFF111827.toInt()
    private val SUB = 0xFF6B7280.toInt()
    private val LINE = 0xFFE5E7EB.toInt()
    private val RED = 0xFFEF4444.toInt()

    private val NAVIS = listOf("tmap" to "티맵", "kakaonavi" to "카카오내비", "kakaomap" to "카카오맵")

    private lateinit var p: Prefs
    private lateinit var content: FrameLayout
    private lateinit var pill: TextView
    private val tabViews = mutableListOf<TextView>()
    private var tab = 0
    private var builders: List<(LinearLayout) -> Unit> = emptyList()
    private var tts: android.speech.tts.TextToSpeech? = null
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
        window.statusBarColor = BG
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = vbox().apply { setBackgroundColor(BG) }

        // 상단 헤더
        val header = hbox().apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        header.addView(tv("배달내비", 24f, TEXT, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        pill = tv("", 13f, TEAL, true).apply { setPadding(dp(12), dp(6), dp(12), dp(6)) }
        header.addView(pill)
        root.addView(header)

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // 하단 탭
        val nav = hbox().apply {
            setBackgroundColor(WHITE)
            setPadding(0, dp(8), 0, dp(10))
        }
        val labels = if (p.fullMode) listOf("⌂\n홈", "☰\n기록", "⚙\n설정") else listOf("⌂\n홈", "⚙\n설정")
        builders = if (p.fullMode) listOf(::buildHome, ::buildRecords, ::buildSettings)
                   else listOf(::buildSimpleHome, ::buildSimpleSettings)
        labels.forEachIndexed { i, label ->
            val t = tv(label, 13f, SUB, true).apply {
                gravity = Gravity.CENTER
                setOnClickListener { showTab(i) }
            }
            tabViews.add(t)
            nav.addView(t, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        root.addView(nav)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshPill()
        showTab(tab)
    }

    private fun refreshPill() {
        val on = isServiceOn()
        val active = if (p.fullMode) p.enabled else p.callGuide
        pill.text = if (!on) "● 꺼짐" else if (active) "● 대기중" else "● 일시정지"
        pill.setTextColor(if (on && active) TEAL else if (on) SUB else RED)
        pill.background = round(if (on && active) TEAL_LIGHT else 0xFFF3F4F6.toInt(), 50)
    }

    private fun showTab(i: Int) {
        tab = i
        tabViews.forEachIndexed { idx, t -> t.setTextColor(if (idx == i) TEAL else SUB) }
        content.removeAllViews()
        val page = vbox().apply { setPadding(0, dp(4), 0, dp(24)) }
        builders[i.coerceIn(0, builders.size - 1)](page)
        content.addView(ScrollView(this).apply { addView(page) })
    }

    // ───────────── 읽어주기 전용 모드 ─────────────
    private fun buildSimpleHome(page: LinearLayout) {
        if (!isServiceOn()) {
            val warn = card(page)
            warn.addView(tv("접근성 권한이 꺼져 있어요", 16f, TEXT, true))
            warn.addView(tv("내비 화면을 읽으려면 켜야 해요.\n설정 → 접근성 → 설치된 앱 → 배달내비", 13f, SUB).apply { setPadding(0, dp(6), 0, dp(14)) })
            warn.addView(primaryButton("접근성 설정 열기") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        }

        val main = card(page)
        val row = hbox()
        val texts = vbox()
        texts.addView(tv("통화 중 길안내", 17f, TEXT, true))
        texts.addView(tv("통화 중 내비가 조용해지면 대신 말해줘요", 13f, SUB).apply { setPadding(0, dp(4), 0, 0) })
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(switchView(p.callGuide) { p.callGuide = it; refreshPill() })
        main.addView(row)
        main.addView(settingRow("평소에도 후면 경고음", "통화가 아닐 때도 후면 카메라에서 경고음을 울려요 (카카오내비 음성은 그대로)", p.rearAlways) {
            p.rearAlways = it
        })

        val info = card(page)
        info.addView(tv("이렇게 알려줘요", 16f, TEXT, true))
        listOf(
            "🔄  회전 안내" to "500m · 300m · 100m 앞, 그리고 \"곧 좌회전\"",
            "📷  후면 단속카메라" to "800m 전 \"후면 단속카메라, 제한속도 50\" 미리 알림\n→ 400m·100m 전 경고음 \"삑삑삑\" (다른 카메라는 안내 안 함)",
            "⚠️  과속 경고" to "후면 카메라 근처에서 제한속도를 넘으면 빠른 경고음\n후면 경고 중에는 길안내 음성 없이 경고음만"
        ).forEach { (t, d) ->
            info.addView(tv(t, 15f, TEXT, true).apply { setPadding(0, dp(14), 0, 0) })
            info.addView(tv(d, 13f, SUB).apply { setPadding(0, dp(3), 0, 0) })
        }
        info.addView(tv("카카오내비를 켜고 통화하면 자동으로 동작해요. 통화가 아닐 땐 아무것도 안 해요.", 12f, SUB).apply {
            setPadding(0, dp(16), 0, dp(12))
        })
        val vol = card(page)
        vol.addView(tv("음량", 16f, TEXT, true))
        vol.addView(volumeRow("길안내 음성", p.voiceVolume) { p.voiceVolume = it })
        vol.addView(volumeRow("후면 경고음", p.beepVolume) { p.beepVolume = it })
        vol.addView(tv("전체 소리가 작으면 통화 중에 폰 볼륨 버튼(통화 음량)도 올려주세요.", 12f, SUB).apply {
            setPadding(0, dp(12), 0, dp(12))
        })
        vol.addView(secondaryButton("음성 미리 듣기") { testVoice() })
        vol.addView(space(8))
        vol.addView(secondaryButton("후면 알림 미리 듣기") { testBeep() })
    }

    private fun buildSimpleSettings(page: LinearLayout) {
        val etc = card(page)
        etc.addView(tv("권한", 16f, TEXT, true))
        etc.addView(space(10))
        etc.addView(secondaryButton("접근성 설정 열기") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })

        val log = card(page)
        log.addView(tv("문제 신고용 기록", 16f, TEXT, true))
        log.addView(tv("안내가 이상하면 복사해서 보내주세요", 13f, SUB).apply { setPadding(0, dp(4), 0, dp(10)) })
        log.addView(secondaryButton("화면 기록 복사 (${ScreenLog.count(this)}개)") {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("screens", ScreenLog.export(this)))
            Toast.makeText(this, "복사했어요. 채팅에 붙여넣기 하세요", Toast.LENGTH_SHORT).show()
        })
        log.addView(tv("기록 지우기", 13f, RED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
            setOnClickListener { ScreenLog.clear(this@MainActivity); showTab(1) }
        })

        page.addView(tv("자동 길찾기 기능 보이기", 12f, SUB).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(8))
            setOnClickListener { p.fullMode = true; recreate() }
        })
    }

    private fun volumeRow(title: String, value: Int, onChange: (Int) -> Unit): View {
        val col = vbox().apply { setPadding(0, dp(12), 0, 0) }
        val head = hbox()
        head.addView(tv(title, 14f, TEXT, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val pct = tv("$value%", 13f, TEAL, true)
        head.addView(pct)
        col.addView(head)
        col.addView(SeekBar(this).apply {
            max = 100; progress = value
            progressTintList = ColorStateList.valueOf(TEAL)
            thumbTintList = ColorStateList.valueOf(TEAL)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) { pct.text = "$v%"; onChange(v) }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        return col
    }

    private fun ttsVol() = Bundle().apply {
        putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME, p.voiceVolume / 100f)
    }

    private fun testVoice() {
        val say = { t: android.speech.tts.TextToSpeech -> t.speak("300미터 앞 좌회전", android.speech.tts.TextToSpeech.QUEUE_FLUSH, ttsVol(), "test") }
        val cur = tts
        if (cur != null) { say(cur); return }
        var created: android.speech.tts.TextToSpeech? = null
        created = android.speech.tts.TextToSpeech(this) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                created?.language = Locale.KOREAN
                created?.let { say(it) }
            }
        }
        tts = created
    }

    private fun testBeep() {
        val cur = tts
        if (cur != null) cur.speak("후면 단속카메라, 제한속도 50", android.speech.tts.TextToSpeech.QUEUE_FLUSH, ttsVol(), "rear")
        else testVoice()
        if (p.beepVolume == 0) return
        val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, p.beepVolume)
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        for (i in 0 until 3) h.postDelayed({ tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 240) }, 2600L + i * 300L)
        for (i in 0 until 2) h.postDelayed({ tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 120) }, 4000L + i * 180L)
        h.postDelayed({ tg.release() }, 5000)
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    // ───────────── 홈 ─────────────
    private fun buildHome(page: LinearLayout) {
        if (!isServiceOn()) {
            val warn = card(page)
            warn.addView(tv("접근성 권한이 꺼져 있어요", 16f, TEXT, true))
            warn.addView(tv("배달앱 화면의 주소를 읽으려면 켜야 해요.\n설정 → 접근성 → 설치된 앱 → 배달내비", 13f, SUB).apply { setPadding(0, dp(6), 0, dp(14)) })
            warn.addView(primaryButton("접근성 설정 열기") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        }

        val main = card(page)
        val row = hbox()
        val texts = vbox()
        texts.addView(tv("자동 길안내", 17f, TEXT, true))
        texts.addView(tv("주문 주소를 ${naviName()}(으)로 바로 안내해요", 13f, SUB).apply { setPadding(0, dp(4), 0, 0) })
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(switchView(p.enabled) { p.enabled = it; refreshPill() })
        main.addView(row)

        val recent = card(page)
        val head = hbox()
        head.addView(tv("최근 감지 주소", 17f, TEXT, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(tv("새로고침", 13f, TEAL, true).apply {
            setPadding(dp(8), dp(4), 0, dp(4)); setOnClickListener { showTab(0) }
        })
        recent.addView(head)

        val list = History.all(this).take(10)
        if (list.isEmpty()) {
            recent.addView(tv("아직 감지된 주소가 없어요.\n배달앱에서 주문을 수락하면 여기에 쌓여요.", 13f, SUB).apply {
                setPadding(0, dp(16), 0, dp(8))
            })
        } else {
            val fmt = SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA)
            list.forEachIndexed { idx, v ->
                if (idx > 0) recent.addView(divider())
                recent.addView(addressRow(fmt.format(Date(v.time)) + if (v.label.isNotBlank()) " · ${v.label}" else "", v.address))
            }
        }
    }

    private fun addressRow(top: String, address: String): View {
        val row = hbox().apply { setPadding(0, dp(14), 0, dp(14)) }
        val col = vbox()
        col.addView(tv(top, 12f, SUB))
        col.addView(tv(address, 15f, TEXT, true).apply { setPadding(0, dp(3), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val go = tv("안내", 13f, TEAL, true).apply {
            gravity = Gravity.CENTER
            background = round(TEAL_LIGHT, 50)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { navigate(address) }
        }
        row.addView(go)
        return row
    }

    // ───────────── 기록 ─────────────
    private fun buildRecords(page: LinearLayout) {
        val all = History.all(this)
        val todayKey = SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(Date())
        val dayKey = SimpleDateFormat("yyyyMMdd", Locale.KOREA)
        val today = all.count { dayKey.format(Date(it.time)) == todayKey }

        val stats = hbox().apply { setPadding(dp(16), dp(6), dp(8), dp(6)) }
        listOf("총 운행" to "${all.size}건", "목적지 수" to "${all.map { it.address }.toSet().size}곳", "오늘" to "${today}건")
            .forEach { (label, value) ->
                val tile = vbox().apply {
                    background = round(WHITE, 18)
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                }
                tile.addView(tv(label, 12f, SUB))
                tile.addView(tv(value, 20f, TEXT, true).apply { setPadding(0, dp(6), 0, 0) })
                stats.addView(tile, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { setMargins(0, 0, dp(8), 0) })
            }
        page.addView(stats)

        if (all.isEmpty()) {
            card(page).addView(tv("운행 기록이 없어요.", 14f, SUB))
            return
        }

        val counts = all.groupingBy { it.address }.eachCount()
        val dayFmt = SimpleDateFormat("M월 d일 (E)", Locale.KOREA)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.KOREA)
        all.groupBy { dayKey.format(Date(it.time)) }.forEach { (_, visits) ->
            page.addView(tv("${dayFmt.format(Date(visits[0].time))} · ${visits.size}건", 14f, SUB, true).apply {
                setPadding(dp(24), dp(16), dp(20), dp(2))
            })
            val c = card(page)
            visits.forEachIndexed { idx, v ->
                if (idx > 0) c.addView(divider())
                val n = counts[v.address] ?: 1
                c.addView(addressRow(timeFmt.format(Date(v.time)) + if (n > 1) " · ${n}회 방문" else " · 처음 방문", v.address))
            }
        }

        page.addView(tv("기록 전체 삭제", 14f, RED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(8))
            setOnClickListener { History.clear(this@MainActivity); showTab(1) }
        })
    }

    // ───────────── 설정 ─────────────
    private fun buildSettings(page: LinearLayout) {
        // 내비 선택
        val navi = card(page)
        navi.addView(tv("내비 앱", 16f, TEXT, true))
        val seg = hbox().apply { setPadding(0, dp(12), 0, 0) }
        NAVIS.forEach { (key, name) ->
            val selected = p.naviApp == key
            seg.addView(tv(name, 14f, if (selected) WHITE else TEXT, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
                background = round(if (selected) TEAL else BG, 12)
                setOnClickListener { p.naviApp = key; showTab(2) }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        navi.addView(seg)

        // 동작
        val act = card(page)
        act.addView(tv("동작", 16f, TEXT, true))
        act.addView(settingRow("도착하면 배달앱으로 복귀", "내비에 도착 안내가 뜨면 쿠팡 화면으로 돌아가요", p.returnOnArrive) {
            p.returnOnArrive = it
        })
        act.addView(settingRow("통화 중 길안내 읽어주기", "내비가 통화 중 무음이 되면 회전·단속카메라·과속 경고를 대신 말해줘요", p.callGuide) {
            p.callGuide = it
        })
        act.addView(space(10))
        act.addView(secondaryButton(locationLabel()) { requestLocation() })
        act.addView(tv("GPS 도착 감지는 카카오 REST 키가 있어야 동작해요", 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        act.addView(tv("감지할 앱", 13f, SUB).apply { setPadding(0, dp(12), 0, dp(6)) })
        val pkg = field("coupang", p.packageFilter)
        act.addView(pkg)

        // 카카오 키
        val keys = card(page)
        keys.addView(tv("카카오 키", 16f, TEXT, true))
        keys.addView(tv("REST 키: 정확한 위치로 바로 안내\n네이티브 키: 카카오내비 바로 출발", 13f, SUB).apply { setPadding(0, dp(4), 0, dp(10)) })
        val rest = field("REST API 키", p.kakaoRestKey)
        keys.addView(rest)
        val native = field("네이티브 앱 키", p.kakaoNativeKey).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        keys.addView(native)
        keys.addView(space(12))
        keys.addView(primaryButton("저장") {
            p.packageFilter = pkg.text.toString().trim().ifBlank { "coupang" }
            p.kakaoRestKey = rest.text.toString().trim()
            p.kakaoNativeKey = native.text.toString().trim()
            App.initKakao(application)
            Toast.makeText(this, "저장했어요", Toast.LENGTH_SHORT).show()
        })

        // 테스트
        val test = card(page)
        test.addView(tv("길안내 테스트", 16f, TEXT, true))
        test.addView(space(10))
        val addr = field("예) 서울 강남구 테헤란로 152", "서울 강남구 테헤란로 152")
        test.addView(addr)
        test.addView(space(10))
        test.addView(secondaryButton("이 주소로 안내해보기") { navigate(addr.text.toString()) })

        // 권한 / 디버그
        val etc = card(page)
        etc.addView(tv("기타", 16f, TEXT, true))
        etc.addView(space(10))
        etc.addView(secondaryButton("접근성 설정 열기") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        etc.addView(space(8))
        val dump = tv("", 12f, SUB).apply { setTextIsSelectable(true) }
        etc.addView(secondaryButton("마지막으로 읽은 배달앱 화면 보기") {
            dump.text = "앱: ${p.lastPackage}\n인식한 주소: ${p.lastAddress}\n\n${p.lastDump}"
        })
        etc.addView(dump.apply { setPadding(0, dp(10), 0, 0) })
        etc.addView(space(8))
        etc.addView(secondaryButton("배달앱 화면 기록 복사 (${ScreenLog.count(this)}개)") {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("screens", ScreenLog.export(this)))
            Toast.makeText(this, "복사했어요. 채팅에 붙여넣기 하세요", Toast.LENGTH_SHORT).show()
        })
        etc.addView(tv("화면 기록 지우기", 13f, RED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
            setOnClickListener { ScreenLog.clear(this@MainActivity); showTab(2) }
        })
        etc.addView(tv("읽어주기 전용 모드로 돌아가기", 13f, TEAL, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(4))
            setOnClickListener { p.fullMode = false; recreate() }
        })
        etc.addView(tv("키 해시 (카카오 개발자 사이트 등록용)", 12f, SUB).apply { setPadding(0, dp(12), 0, dp(4)) })
        etc.addView(tv(try { Utility.getKeyHash(this) } catch (e: Exception) { "-" }, 12f, TEXT).apply { setTextIsSelectable(true) })
    }

    private fun settingRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = hbox().apply { setPadding(0, dp(12), 0, 0) }
        val col = vbox()
        col.addView(tv(title, 15f, TEXT, true))
        col.addView(tv(desc, 12f, SUB).apply { setPadding(0, dp(3), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(switchView(checked, onChange))
        return row
    }

    // ───────────── 동작 ─────────────
    private fun navigate(address: String) {
        Toast.makeText(this, "길안내: $address", Toast.LENGTH_SHORT).show()
        io.execute {
            val pt = Locator.locate(this, address)
            runOnUiThread {
                if (pt != null) NaviLauncher.launch(this, p.naviApp, address, pt.lat, pt.lng)
                else NaviLauncher.launchByText(this, p.naviApp, address)
            }
        }
    }

    private fun has(perm: String) = checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun locationLabel() = when {
        !has(android.Manifest.permission.ACCESS_FINE_LOCATION) -> "위치 권한 허용하기 (GPS 도착 감지)"
        android.os.Build.VERSION.SDK_INT >= 29 && !has(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> "위치를 '항상 허용'으로 바꾸기"
        else -> "✓ 위치 권한 허용됨"
    }

    private fun requestLocation() {
        if (!has(android.Manifest.permission.ACCESS_FINE_LOCATION)) {
            val perms = mutableListOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
            if (android.os.Build.VERSION.SDK_INT >= 33) perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(perms.toTypedArray(), 1)
        } else if (android.os.Build.VERSION.SDK_INT >= 29 && !has(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            Toast.makeText(this, "위치 → '항상 허용'을 선택해 주세요", Toast.LENGTH_LONG).show()
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        showTab(tab)
    }

    private fun naviName() = NAVIS.firstOrNull { it.first == p.naviApp }?.second ?: "티맵"

    private fun isServiceOn(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, AutoNaviService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    // ───────────── UI 도우미 ─────────────
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp).toFloat()
    }

    private fun tv(text: String, size: Float, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun vbox() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun hbox() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    }

    private fun space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    private fun divider() = View(this).apply {
        setBackgroundColor(LINE)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1)
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val c = vbox().apply {
            background = round(WHITE, 20)
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        parent.addView(c, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(dp(16), dp(6), dp(16), dp(6))
        })
        return c
    }

    private fun primaryButton(text: String, onClick: () -> Unit) = tv(text, 15f, WHITE, true).apply {
        gravity = Gravity.CENTER
        background = round(TEAL, 14)
        setPadding(0, dp(14), 0, dp(14))
        setOnClickListener { onClick() }
    }

    private fun secondaryButton(text: String, onClick: () -> Unit) = tv(text, 14f, TEAL, true).apply {
        gravity = Gravity.CENTER
        background = round(TEAL_LIGHT, 14)
        setPadding(0, dp(13), 0, dp(13))
        setOnClickListener { onClick() }
    }

    private fun field(hint: String, value: String) = EditText(this).apply {
        this.hint = hint; setText(value)
        inputType = InputType.TYPE_CLASS_TEXT
        textSize = 14f
        setTextColor(TEXT)
        background = round(BG, 12)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    private fun switchView(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(TEAL, WHITE))
        trackTintList = ColorStateList(states, intArrayOf(TEAL_TRACK, 0xFFD1D5DB.toInt()))
        setOnCheckedChangeListener { _, b -> onChange(b) }
    }
}

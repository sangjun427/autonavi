package com.autonavi.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * 배달 앱 화면을 읽어서 주소가 나오면 내비를 실행하는 접근성 서비스.
 * - '수락', '픽업완료' 등을 누르면 30초 동안 "대기 상태"가 되고, 그 사이 새 주소가 보이면 안내 시작
 * - 설정에서 '새 주소 뜨면 바로 안내'를 켜면 버튼 없이도 새 주소마다 안내
 * - 같은 주소는 10분 안에 다시 안내하지 않음
 */
class AutoNaviService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var scanPending = false
    private var armedUntil = 0L
    private val recent = mutableMapOf<String, Long>()

    companion object {
        private val TRIGGERS = listOf("수락", "픽업완료", "배달시작", "배차", "출발")
        private const val ARM_MS = 30_000L
        private const val REPEAT_BLOCK_MS = 10 * 60_000L
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val p = Prefs(this)
        if (!p.enabled) return
        val pkg = e.packageName?.toString() ?: return
        if (!pkg.contains(p.packageFilter, ignoreCase = true)) return

        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val clicked = (e.text.joinToString(" ") + " " + (e.contentDescription ?: ""))
                .replace(" ", "")
            if (TRIGGERS.any { clicked.contains(it) }) {
                armedUntil = System.currentTimeMillis() + ARM_MS
            }
        }

        // 화면 변화가 몰려 오므로 0.5초 모아서 한 번만 검사
        if (!scanPending) {
            scanPending = true
            handler.postDelayed({ scanPending = false; scan(pkg) }, 500)
        }
    }

    private fun scan(pkg: String) {
        val p = Prefs(this)
        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        collect(root, texts)
        if (texts.isEmpty()) return

        p.lastPackage = pkg
        p.lastDump = texts.joinToString("\n").take(4000)

        val addr = AddressExtractor.extract(texts) ?: return
        val now = System.currentTimeMillis()
        recent.entries.removeAll { now - it.value > REPEAT_BLOCK_MS }
        if (recent.containsKey(addr)) return

        val armed = now < armedUntil
        if (!armed && !p.autoOnNewAddress) return

        recent[addr] = now
        armedUntil = 0
        p.lastAddress = addr
        startNavi(addr)
    }

    private fun startNavi(addr: String) {
        val p = Prefs(this)
        Toast.makeText(this, "길안내: $addr", Toast.LENGTH_SHORT).show()
        io.execute {
            val pt = if (p.kakaoRestKey.isNotBlank()) KakaoGeocoder.geocode(p.kakaoRestKey, addr) else null
            handler.post {
                if (pt != null) NaviLauncher.launch(this, p.naviApp, addr, pt.lat, pt.lng)
                else NaviLauncher.launchByText(this, p.naviApp, addr)
            }
        }
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        for (i in 0 until node.childCount) collect(node.getChild(i), out)
    }

    override fun onInterrupt() {}
}

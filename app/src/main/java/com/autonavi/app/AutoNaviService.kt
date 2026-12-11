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
    private var arrivePending = false
    private val blockUntil = mutableMapOf<String, Long>()
    private var stage = ""
    private var lastPickup: String? = null
    private var lastDelivery: String? = null

    /** "서울 강남구 X로 1"과 "강남구 X로 1"을 같은 주소로 봄 */
    private fun same(a: String, b: String): Boolean {
        val x = a.replace(" ", ""); val y = b.replace(" ", "")
        return x == y || x.endsWith(y) || y.endsWith(x)
    }

    companion object {
        @Volatile var instance: AutoNaviService? = null
        private val NAVI_PKGS = setOf("com.skt.tmap.ku", "com.locnall.KimGiSa", "net.daum.android.map")
        private val ARRIVE = listOf(
            "목적지에도착", "목적지부근", "목적지주변", "도착했습니다", "도착하였습니다",
            "경로안내를종료", "안내를종료", "길안내를종료"
        )
        private val TRIGGERS = listOf("수락", "픽업완료", "배달시작", "배차", "출발")
        private const val ARM_MS = 30_000L
        private const val REPEAT_BLOCK_MS = 10 * 60_000L
        private const val DONE_BLOCK_MS = 3 * 60 * 60_000L
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val p = Prefs(this)
        val pkg = e.packageName?.toString() ?: return

        // 내비 화면: 도착 문구가 보이면 배달앱으로 복귀
        if (pkg in NAVI_PKGS) {
            if (p.returnOnArrive && System.currentTimeMillis() < p.naviActiveUntil && !arrivePending) {
                arrivePending = true
                handler.postDelayed({ arrivePending = false; checkArrival() }, 1000)
            }
            return
        }

        if (!pkg.contains(p.packageFilter, ignoreCase = true)) return

        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val clicked = (e.text.joinToString(" ") + " " + (e.contentDescription ?: ""))
                .replace(" ", "")
            val now = System.currentTimeMillis()
            when {
                clicked.contains("픽업완료") -> {
                    // 픽업지는 끝났으니 잠시 제외 → 다음은 배달지
                    lastPickup?.let { blockUntil[it] = now + 30 * 60_000L }
                    stage = "pickup"; armedUntil = now + ARM_MS
                }
                clicked.contains("수락") || clicked.contains("배차") -> {
                    // 이전 배달지는 끝난 것으로 처리 → 다시 안내 안 함
                    lastDelivery?.let { blockUntil[it] = now + DONE_BLOCK_MS }
                    stage = "accept"; armedUntil = now + ARM_MS
                }
                clicked.contains("완료") -> {
                    // 배달완료/전달완료
                    lastDelivery?.let { blockUntil[it] = now + DONE_BLOCK_MS }
                    stage = "done"; armedUntil = now + ARM_MS
                }
                TRIGGERS.any { clicked.contains(it) } -> armedUntil = now + ARM_MS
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
        ScreenLog.add(this, p.lastDump)

        val now = System.currentTimeMillis()
        recent.entries.removeAll { now - it.value > REPEAT_BLOCK_MS }
        blockUntil.entries.removeAll { now > it.value }
        // 화면의 주소들 중 끝난 곳/방금 안내한 곳을 빼고 첫 번째
        val addr = AddressExtractor.extractAll(texts).firstOrNull { a ->
            !recent.containsKey(a) && blockUntil.keys.none { b -> same(a, b) }
        } ?: return

        val armed = now < armedUntil
        if (!armed && !p.autoOnNewAddress) return

        recent[addr] = now
        armedUntil = 0
        when (stage) {
            "pickup" -> lastDelivery = addr
            "accept" -> lastPickup = addr
        }
        p.lastAddress = addr
        p.deliveryPackage = pkg
        History.add(this, addr)
        if (p.enabled) startNavi(addr)
    }

    private fun startNavi(addr: String) {
        val p = Prefs(this)
        Toast.makeText(this, "길안내: $addr", Toast.LENGTH_SHORT).show()
        io.execute {
            val pt = Locator.locate(this, addr)
            handler.post {
                if (pt != null) NaviLauncher.launch(this, p.naviApp, addr, pt.lat, pt.lng)
                else NaviLauncher.launchByText(this, p.naviApp, addr)
            }
        }
    }

    private fun checkArrival() {
        val p = Prefs(this)
        if (System.currentTimeMillis() >= p.naviActiveUntil) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg !in NAVI_PKGS) return
        val texts = mutableListOf<String>()
        collect(root, texts)
        val joined = texts.joinToString(" ")
        if (joined.contains("도착")) ScreenLog.add(this, "[내비 $pkg] " + joined.take(2000))
        val compact = joined.replace(" ", "")
        if (ARRIVE.none { compact.contains(it) }) return

        returnToDelivery("도착 안내 감지")
    }

    /** 배달앱 화면으로 복귀 (GPS 또는 내비 문구로 도착 판단 시) */
    fun returnToDelivery(reason: String) {
        handler.post {
            val p = Prefs(this)
            if (p.naviActiveUntil == 0L) return@post   // 이미 복귀함
            p.naviActiveUntil = 0
            ArrivalService.stop(this)
            val target = p.deliveryPackage.ifBlank { p.lastPackage }
            val intent = packageManager.getLaunchIntentForPackage(target)
            if (intent == null) {
                Toast.makeText(this, "배달앱을 찾을 수 없어요", Toast.LENGTH_SHORT).show()
                return@post
            }
            Toast.makeText(this, "$reason! 배달앱으로 돌아갑니다", Toast.LENGTH_SHORT).show()
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            handler.postDelayed({ try { startActivity(intent) } catch (e: Exception) {} }, 1500)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        for (i in 0 until node.childCount) collect(node.getChild(i), out)
    }

    override fun onInterrupt() {}
}

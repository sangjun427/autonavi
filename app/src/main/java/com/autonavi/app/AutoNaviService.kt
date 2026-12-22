package com.autonavi.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * 쿠팡이츠 배달파트너 화면을 읽어 주문 단계별로 한 번씩 길안내.
 *  - 픽업 화면:   "픽업 | 주문번호 | 가게 | 주소"           → 가게로 안내
 *  - 배달 화면:   "고객님께 배달중 | 주문번호 | 주소"        → 고객 주소로 안내
 *  같은 주문번호+단계는 한 번만 안내 → 끝난 주소로 다시 가는 일이 없음.
 *  목록 화면(완료된 주문이 섞여 있음)은 무시.
 */
class AutoNaviService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var scanPending = false
    private var arrivePending = false
    private var callPending = false
    private var guide: CallGuide? = null
    private var lastCallLog = 0L
    private val handled = mutableMapOf<String, Long>()   // "주문번호-단계" → 시각

    companion object {
        @Volatile var instance: AutoNaviService? = null
        private val NAVI_PKGS = setOf("com.skt.tmap.ku", "com.locnall.KimGiSa", "net.daum.android.map")
        private val ARRIVE = listOf(
            "목적지에도착", "목적지부근", "목적지주변", "도착했습니다", "도착하였습니다",
            "경로안내를종료", "안내를종료", "길안내를종료"
        )
        private val ORDER_ID = Regex("^[0-9A-Z]{5,8}$")
        private val OFFER_WORDS = listOf("수락하기", "거절")   // 아직 수락 전 배차 제안 화면
        private const val HANDLED_KEEP_MS = 6 * 60 * 60_000L
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val p = Prefs(this)
        val pkg = e.packageName?.toString() ?: return

        // 내비 화면: 통화 중이면 안내를 대신 읽어줌
        if (pkg in NAVI_PKGS && !callPending) {
            val g = guide
            if (g != null && ((p.callGuide && g.inCall()) || p.rearAlways)) {
                callPending = true
                handler.postDelayed({ callPending = false; readNaviForCall() }, 700)
            }
        }

        // 내비 화면: 도착 문구가 보이면 배달앱으로 복귀 (GPS 감지의 보조)
        if (pkg in NAVI_PKGS) {
            if (p.returnOnArrive && System.currentTimeMillis() < p.naviActiveUntil && !arrivePending) {
                arrivePending = true
                handler.postDelayed({ arrivePending = false; checkArrival() }, 1000)
            }
            return
        }

        if (!p.fullMode) return   // 읽어주기 전용 모드: 배달앱 주소 감지/자동 길찾기 안 함
        if (!pkg.contains(p.packageFilter, ignoreCase = true)) return
        if (!scanPending) {
            scanPending = true
            handler.postDelayed({ scanPending = false; scan() }, 500)
        }
    }

    private fun scan() {
        val p = Prefs(this)
        val root = rootInActiveWindow ?: return
        // 0.5초 사이 다른 앱(홈 화면, 내비 등)으로 바뀌었으면 읽지 않음
        val pkg = root.packageName?.toString() ?: return
        if (!pkg.contains(p.packageFilter, ignoreCase = true)) return

        val texts = mutableListOf<String>()
        collect(root, texts)
        if (texts.isEmpty()) return
        val trimmed = texts.map { it.trim() }

        p.lastPackage = pkg
        p.deliveryPackage = pkg
        p.lastDump = texts.joinToString("\n").take(4000)
        ScreenLog.add(this, p.lastDump)

        if (trimmed.any { t -> OFFER_WORDS.any { t.contains(it) } }) return

        val target = findTarget(trimmed) ?: return
        val now = System.currentTimeMillis()
        handled.entries.removeAll { now - it.value > HANDLED_KEEP_MS }
        if (handled.containsKey(target.key)) return
        handled[target.key] = now

        p.lastAddress = target.address
        History.add(this, target.address, target.label)
        if (p.enabled) startNavi(target.address)
    }

    private data class Target(val key: String, val address: String, val label: String)

    /** 현재 진행 중인 주문의 목적지 찾기 */
    private fun findTarget(t: List<String>): Target? {
        // 1) 배달 단계
        val d = t.indexOfFirst { it.replace(" ", "").contains("고객님께배달중") }
        if (d >= 0) {
            val id = t.drop(d + 1).take(3).firstOrNull { ORDER_ID.matches(it) } ?: "?"
            val addr = AddressExtractor.extract(t.drop(d + 1)) ?: return null
            return Target("$id-D", addr, "배달")
        }
        // 2) 픽업 단계: "픽업" 바로 뒤에 주문번호가 오는 상세 화면만 (목록 화면 제외)
        for (i in t.indices) {
            if (t[i] != "픽업") continue
            val id = t.getOrNull(i + 1) ?: continue
            if (!ORDER_ID.matches(id)) continue
            val rest = t.drop(i + 2)
            val addr = AddressExtractor.extract(rest) ?: continue
            val store = rest.firstOrNull { it.isNotBlank() && it != "배달목록" && it != "신규 주문" && !it.contains(addr.take(4)) } ?: ""
            return Target("$id-P", addr, "픽업 · $store".trimEnd(' ', '·'))
        }
        return null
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

    /** 통화 중: 내비 창(앞에 없어도) 글자를 읽어 CallGuide로 전달 */
    private fun readNaviForCall() {
        val g = guide ?: return
        val p = Prefs(this)
        val inCall = p.callGuide && g.inCall()
        if (!inCall && !p.rearAlways) return
        val root = naviRoot() ?: return
        val texts = mutableListOf<String>()
        collect(root, texts)
        if (texts.isEmpty()) return
        g.onNaviScreen(texts.map { it.trim() }, inCall)
        val now = System.currentTimeMillis()
        if (inCall && now - lastCallLog > 15_000) {
            lastCallLog = now
            ScreenLog.add(this, "[통화중 내비 ${root.packageName}] " + texts.joinToString(" | ").take(1500))
        }
    }

    private fun naviRoot(): AccessibilityNodeInfo? {
        rootInActiveWindow?.let { if (it.packageName?.toString() in NAVI_PKGS) return it }
        return try {
            windows.mapNotNull { it.root }.firstOrNull { it.packageName?.toString() in NAVI_PKGS }
        } catch (e: Exception) { null }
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
        if (joined.contains("도착") && !joined.contains("도착지 입력")) ScreenLog.add(this, "[내비 $pkg] " + joined.take(2000))
        val compact = joined.replace(" ", "")
        if (ARRIVE.none { compact.contains(it) }) return
        returnToDelivery("도착 안내 감지")
    }

    /** 배달앱 화면으로 복귀 (GPS 또는 내비 문구로 도착 판단 시) */
    fun returnToDelivery(reason: String) {
        handler.post {
            val p = Prefs(this)
            if (p.naviActiveUntil == 0L) return@post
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

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        for (i in 0 until node.childCount) collect(node.getChild(i), out)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        guide = CallGuide(this)
    }

    override fun onDestroy() {
        guide?.shutdown(); guide = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}
}

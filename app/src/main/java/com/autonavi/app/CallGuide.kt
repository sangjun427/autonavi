package com.autonavi.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * 통화 중 길안내 대신 읽어주기.
 * 카카오내비/티맵이 통화 중 음소거되면, 내비 화면 글자를 읽어 통화 소리로 들려줌.
 *  - 회전 안내: 500/300/100m, 곧
 *  - 후면 단속카메라만: 800m 전 음성 미리 알림 → 400m·100m 전 경고음 3번, 과속 시 빠른 경고음
 *  - 후면 구간에서는 길안내 음성 멈춤
 */
class CallGuide(private val ctx: Context) : TextToSpeech.OnInitListener {

    private val tts = TextToSpeech(ctx, this)
    private var ready = false
    private val voiceAttr = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var turnKey = ""
    private var turnDist = Int.MAX_VALUE
    private val spoken = mutableSetOf<Int>()

    private var camKey = ""
    private var camDist = Int.MAX_VALUE
    private var camSpoken = false
    private var lastOverWarn = 0L
    private var cam100 = false
    private var announced = false
    private var announcedAt = 0L
    private var rearUntil = 0L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())


    companion object {
        private val DIST = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*(km|m)(?![a-zA-Z])")
        private val TURN = Regex("좌회전|우회전|유턴|U턴|좌측|우측|진입|진출|출구|회전교차로|분기|고가차도|지하차도")
        private val LIMIT = Regex("제한속도\\s*([0-9]+)")
        private val REMAIN = Regex("잔여거리\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*(km|m)")
        private val SPEED = Regex("시속\\s*([0-9]+)\\s*km")
        private val STEPS = listOf(30, 100, 300, 500)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.KOREAN
            tts.setAudioAttributes(voiceAttr)
            ready = true
        }
    }

    fun inCall(): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return false
        return am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun meters(v: String, unit: String): Int {
        val d = v.toDoubleOrNull() ?: return Int.MAX_VALUE
        return if (unit == "km") (d * 1000).toInt() else d.toInt()
    }

    private var calling = false

    /** inCall=false 면 후면 경고음만 (카카오내비가 직접 말하고 있으니 음성은 안 냄) */
    fun onNaviScreen(texts: List<String>, inCall: Boolean = true) {
        calling = inCall
        // 1) 회전 안내 (통화 중에만): 화면에서 처음 나오는 회전 문구 = 다음 회전
        if (inCall) texts.firstOrNull {
            TURN.containsMatchIn(it) && DIST.containsMatchIn(it) && !it.contains("카메라") && !it.contains("잔여")
        }?.let { handleTurn(it) }

        // 2) 단속카메라 + 과속
        val speed = texts.firstNotNullOfOrNull { SPEED.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        texts.firstOrNull { it.contains("카메라") && REMAIN.containsMatchIn(it) }?.let { handleCamera(it, speed) }
    }

    private fun handleTurn(t: String) {
        val m = DIST.find(t) ?: return
        val d = meters(m.groupValues[1], m.groupValues[2])
        val action = t.replace(DIST, "").replace(Regex("\\s+"), " ").trim()
        if (action != turnKey || d > turnDist + 80) {   // 새 회전 지점
            turnKey = action; spoken.clear()
        }
        turnDist = d
        val step = STEPS.firstOrNull { d <= it } ?: return
        if (step in spoken) return
        spoken.addAll(STEPS.filter { it >= step })
        if (System.currentTimeMillis() < rearUntil) return   // 후면 경고 중엔 길안내 말 안 함
        speak(if (step == 30) "곧 $action" else "${step}미터 앞 $action")
    }

    /** 후면 단속카메라만 경고 (경고음만, 말 안 함) */
    private fun handleCamera(t: String, speed: Int?) {
        val r = REMAIN.find(t) ?: return
        val d = meters(r.groupValues[1], r.groupValues[2])
        val limit = LIMIT.find(t)?.groupValues?.get(1)?.toIntOrNull()
        val type = t.substringBefore(",").trim()
        val key = "$type/$limit"
        if (key != camKey || d > camDist + 100) {
            camKey = key; camSpoken = false; cam100 = false; announced = false; announcedAt = 0
            ScreenLog.add(ctx, "[카메라] $t")   // 후면 표기 확인용
        }
        camDist = d
        if (!t.contains("후면")) return
        // 이미 지나감 (잔여거리 -87m 등) → 경고 끝, 길안내 다시
        if (d < 0) { rearUntil = 0; camSpoken = true; cam100 = true; return }

        val now = System.currentTimeMillis()
        // 1) 미리 알림 (음성): 800m 이내에서 처음 보이면 한 번
        if (!announced && d <= 800) {
            announced = true
            rearUntil = now + 6000
            if (calling) {   // 통화 중에만 음성 알림 (평소엔 카카오내비 음성과 겹치지 않게 경고음만)
                announcedAt = now
                tts.stop()
                speakNow(if (limit != null) "후면 단속카메라, 제한속도 $limit" else "후면 단속카메라")
            }
        }
        if (d <= 400) rearUntil = now + 6000   // 후면 구간: 길안내 음성 멈춤
        // 2) 경고음: 알림 말이 끝난 뒤 울리도록 살짝 늦춤
        val wait = (2500 - (now - announcedAt)).coerceAtLeast(0)
        if (!camSpoken && d <= 400) { camSpoken = true; beeps(3, delay = wait) }
        if (!cam100 && d <= 100) { cam100 = true; beeps(3, delay = wait) }
        if (d <= 400 && limit != null && speed != null && speed > limit && now - lastOverWarn > 1500) {
            lastOverWarn = now
            beeps(2, fast = true)
        }
    }

    private fun beeps(n: Int, fast: Boolean = false, delay: Long = 0) {
        val gap = if (fast) 180L else 300L
        val vol = Prefs(ctx).beepVolume.coerceIn(0, 100)
        if (vol == 0) return
        // 통화 중엔 통화 소리로, 평소엔 미디어 소리로 (블루투스 헬멧/이어폰으로 나옴)
        val stream = if (calling) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
        val tone = try { ToneGenerator(stream, vol) } catch (e: Exception) { return }
        for (i in 0 until n) handler.postDelayed({
            try { tone.startTone(if (fast) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP, (gap - 60).toInt()) } catch (e: Exception) {}
        }, delay + i * gap)
        handler.postDelayed({ try { tone.release() } catch (e: Exception) {} }, delay + n * gap + 500)
    }

    private fun volParams() = android.os.Bundle().apply {
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, Prefs(ctx).voiceVolume.coerceIn(0, 100) / 100f)
    }

    private fun speakNow(text: String) {
        if (ready && Prefs(ctx).voiceVolume > 0) tts.speak(text, TextToSpeech.QUEUE_FLUSH, volParams(), System.nanoTime().toString())
    }

    private fun speak(text: String) {
        if (ready && Prefs(ctx).voiceVolume > 0) tts.speak(text, TextToSpeech.QUEUE_ADD, volParams(), System.nanoTime().toString())
    }

    fun shutdown() = try { tts.shutdown() } catch (e: Exception) {}
}

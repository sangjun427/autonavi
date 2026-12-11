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
 *  - 단속카메라: 400m 이내 진입 시 종류 + 제한속도
 *  - 카메라 근처 과속: 경고음 + "속도를 줄이세요"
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

    companion object {
        private val DIST = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*(km|m)(?![a-zA-Z])")
        private val TURN = Regex("좌회전|우회전|유턴|U턴|좌측|우측|진입|진출|출구|회전교차로|분기|고가차도|지하차도")
        private val LIMIT = Regex("제한속도\\s*([0-9]+)")
        private val REMAIN = Regex("잔여거리\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(km|m)")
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

    fun onNaviScreen(texts: List<String>) {
        // 1) 회전 안내: 화면에서 처음 나오는 회전 문구 = 다음 회전
        texts.firstOrNull {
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
        speak(if (step == 30) "곧 $action" else "${step}미터 앞 $action")
    }

    private fun handleCamera(t: String, speed: Int?) {
        val r = REMAIN.find(t) ?: return
        val d = meters(r.groupValues[1], r.groupValues[2])
        val limit = LIMIT.find(t)?.groupValues?.get(1)?.toIntOrNull()
        val type = t.substringBefore(",").trim().ifBlank { "단속카메라" }
        val key = "$type/$limit"
        if (key != camKey || d > camDist + 100) {
            camKey = key; camSpoken = false
        }
        camDist = d
        if (!camSpoken && d <= 400) {
            camSpoken = true
            beep()
            speak(if (limit != null) "$type, 제한속도 $limit" else type)
        }
        val now = System.currentTimeMillis()
        if (limit != null && speed != null && speed > limit && now - lastOverWarn > 4000) {
            lastOverWarn = now
            beep(); beep()
            speak("과속, 속도를 줄이세요")
        }
    }

    private fun beep() = try {
        ToneGenerator(AudioManager.STREAM_VOICE_CALL, 90).startTone(ToneGenerator.TONE_PROP_BEEP2, 250)
    } catch (e: Exception) { false }

    private fun speak(text: String) {
        if (ready) tts.speak(text, TextToSpeech.QUEUE_ADD, null, System.nanoTime().toString())
    }

    fun shutdown() = try { tts.shutdown() } catch (e: Exception) {}
}

package com.autonavi.app

/** 화면 글자들 중에서 한국 주소처럼 생긴 것을 찾아냄 */
object AddressExtractor {

    private const val REGION =
        "(서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주|충청북도|충청남도|전라북도|전라남도|경상북도|경상남도)[가-힣]*"

    // 예) 서울 강남구 테헤란로 123 / 경기 성남시 분당구 정자동 1-2
    private val full = Regex(
        "$REGION\\s*[가-힣]+(시|군|구)(\\s+[가-힣]+(구|읍|면)){0,2}(\\s+[가-힣]+(동|리))?\\s+[가-힣0-9·.]+(로|길|동|리|가)\\s*[0-9]+(-[0-9]+)?"
    )

    // 예) 강남구 테헤란로 123 (시/도 생략된 경우)
    private val short = Regex(
        "[가-힣]+(구|군|시)\\s+[가-힣0-9·.]+(로|길|동)\\s*[0-9]+(-[0-9]+)?"
    )

    /** 화면 위에서부터 발견된 주소 전부 (중복 제거, 시/도 포함된 것 우선) */
    fun extractAll(texts: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (t in texts) full.findAll(t).forEach { out.add(it.value.trim()) }
        for (t in texts) short.findAll(t).forEach { m ->
            val v = m.value.trim()
            if (out.none { it.endsWith(v) }) out.add(v)
        }
        return out.toList()
    }

    /** 화면 위에서부터 처음 발견된 주소 반환 */
    fun extract(texts: List<String>): String? {
        for (t in texts) full.find(t)?.let { return it.value.trim() }
        for (t in texts) short.find(t)?.let { return it.value.trim() }
        return null
    }
}

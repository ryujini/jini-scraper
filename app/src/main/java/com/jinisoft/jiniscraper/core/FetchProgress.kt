package com.jinisoft.jiniscraper.core

/**
 * 동적(WebView) 엔진이 페이지를 열고 결과를 읽는 동안의 진행 단계.
 *
 * 검색 결과 화면은 로딩·결과 확인·더보기 클릭이 겹쳐 실제로는 수십 초가 걸리는데,
 * 예전에는 그동안 화면 문구가 "대상 페이지를 불러오는 중입니다"와 0개에 멈춰 있어
 * 앱이 멈춘 것처럼 보였습니다. 이제 단계와 지금까지 찾은 링크 수를 함께 알려 줍니다.
 */
enum class FetchStage {
    /** 페이지를 여는 중. */
    LOADING,

    /** 검색 결과 화면에서 결과가 그려지길 기다리는 중. */
    RENDERING,

    /** 검색 결과 '더보기'로 결과를 늘리는 중. */
    EXPANDING,

    /** 일반 페이지의 내용·지연 로딩이 안정되길 기다리는 중. */
    SETTLING,
}

/**
 * 동적 엔진의 진행 상황 — 화면에 그대로 보여 줄 문구([message])와 찾은 링크 수([foundLinks]).
 */
data class FetchProgress(
    val stage: FetchStage,
    val foundLinks: Int = 0,
    val round: Int = 0,
    val maxRounds: Int = 0,
) {
    fun message(): String = when (stage) {
        FetchStage.LOADING -> "대상 페이지를 불러오는 중입니다"
        FetchStage.RENDERING -> "검색 결과를 확인하는 중 · 찾은 링크 ${foundLinks}개"
        FetchStage.EXPANDING -> "더보기 ${round}/${maxRounds} · 찾은 링크 ${foundLinks}개"
        FetchStage.SETTLING -> "페이지 내용을 읽는 중 · 찾은 링크 ${foundLinks}개"
    }
}

package com.jinisoft.jiniscraper.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * '외부 인터넷 연결 허용' 설정을 앱 전체가 함께 보는 곳.
 *
 * 끄면 스크랩·검색·업데이트 확인·내부 뷰어 등 모든 바깥 연결을 막고,
 * 저장된 결과 보기·테마 변경·주소 목록 관리처럼 기기 안에서 도는 기능만 남깁니다.
 */
object ExternalNetwork {

    const val BLOCKED_MESSAGE = "외부 인터넷 연결이 차단되어 있습니다"

    private val _allowed = MutableStateFlow(true)
    val allowed: StateFlow<Boolean> = _allowed.asStateFlow()

    /** 앱이 켜질 때 저장된 설정을 읽어 옵니다. */
    fun install(context: Context) {
        _allowed.value = SettingsStore(context.applicationContext).externalNetworkAllowed()
    }

    fun isAllowed(): Boolean = _allowed.value

    fun setAllowed(context: Context, value: Boolean) {
        val app = context.applicationContext
        SettingsStore(app).setExternalNetworkAllowed(value)
        _allowed.value = value
    }
}

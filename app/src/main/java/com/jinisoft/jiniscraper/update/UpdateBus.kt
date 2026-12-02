package com.jinisoft.jiniscraper.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 새 버전 확인·미리 받기 한 번의 상태. 포그라운드 서비스가 채우고 화면이 지켜봅니다.
 * 서비스와 화면이 같은 앱 프로세스 안에서 도므로 이 객체 하나로 진행률과 결과를 나눠 봅니다.
 */
data class AppUpdateState(
    val downloading: Boolean = false,
    /** 알림·화면에 보여 줄 한 줄(예: `새 버전 내려받는 중 42%`). */
    val label: String = "",
    val percent: Float? = null,
    /** 다 받아서 기다림 없이 바로 설치할 수 있는 버전. */
    val readyVersion: String? = null,
    val readyNotes: String = "",
    /** 끝난 뒤 화면에 한 번 보여 줄 안내. */
    val message: String? = null,
) {
    /** 앱 화면에 "지금 바로 업데이트할까요?" 를 띄울 때. */
    val showReadyDialog: Boolean get() = readyVersion != null
}

object UpdateBus {

    private val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    @Synchronized
    fun start(label: String = "새 버전 확인 중…") {
        _state.value = AppUpdateState(downloading = true, label = label)
    }

    @Synchronized
    fun progress(percent: Float?, label: String) {
        _state.value = _state.value.copy(downloading = true, percent = percent, label = label)
    }

    @Synchronized
    fun ready(version: String, notes: String) {
        _state.value = AppUpdateState(
            readyVersion = version,
            readyNotes = notes,
            label = "새 버전 v$version 준비됨",
        )
    }

    @Synchronized
    fun fail(message: String) {
        _state.value = AppUpdateState(message = message)
    }

    @Synchronized
    fun idle() {
        _state.value = AppUpdateState()
    }

    /** 안내나 설치 창을 화면이 읽어 갔으면 지웁니다(같은 창이 다시 뜨지 않게). */
    @Synchronized
    fun consume() {
        _state.value = AppUpdateState()
    }

    /** 확인·내려받기가 도는 중인지(중복 시작을 막을 때). */
    fun isRunning(): Boolean = _state.value.downloading
}

package com.jinisoft.jiniscraper.data

import android.content.Context
import com.jinisoft.jiniscraper.core.ResultCodec
import com.jinisoft.jiniscraper.core.ScrapeResult
import java.io.File

/**
 * 마지막 검색 결과를 기기 안 파일에 저장합니다.
 *
 * 앱을 껐다 켜거나 홈 화면으로 돌아와도 직전 결과를 그대로 보여 주기 위한 것으로,
 * 서버나 바깥으로는 아무것도 보내지 않습니다.
 */
class ResultStore(context: Context) {

    private val file = File(context.filesDir, "last_result.json")

    fun save(result: ScrapeResult) {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(ResultCodec.encode(result))
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }

    fun load(): ScrapeResult? = runCatching {
        if (!file.isFile) return null
        ResultCodec.decode(file.readText())
    }.getOrNull()

    fun clear() {
        runCatching { file.delete() }
    }
}

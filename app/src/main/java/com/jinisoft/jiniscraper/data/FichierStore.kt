package com.jinisoft.jiniscraper.data

import android.content.Context
import com.jinisoft.jiniscraper.fichier.FichierItem
import com.jinisoft.jiniscraper.fichier.FichierLink
import com.jinisoft.jiniscraper.fichier.FichierPhase
import com.jinisoft.jiniscraper.fichier.FichierRequest
import com.jinisoft.jiniscraper.fichier.FichierState
import com.jinisoft.jiniscraper.fichier.ItemStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 마지막 추출 결과를 기기 안 파일(`filesDir/fichier_last.json`)에만 저장합니다.
 * 앱을 다시 열어도 지난 결과가 그대로 보입니다. 서버로는 아무것도 보내지 않습니다.
 */
class FichierStore(context: Context) {

    private val file = File(context.filesDir, FILE_NAME)

    fun save(state: FichierState) {
        runCatching {
            val json = JSONObject()
                .put("phase", state.phase.name)
                .put("message", state.message ?: JSONObject.NULL)
                .put("searchUrl", state.searchUrl)
                .put("startedAt", state.startedAt)
                .put("finishedAt", state.finishedAt)
            state.request?.let { request ->
                json.put(
                    "request",
                    JSONObject()
                        .put("address", request.address)
                        .put("keyword", request.keyword)
                        .put("maxItems", request.maxItems ?: JSONObject.NULL),
                )
            }
            val items = JSONArray()
            state.items.forEach { item ->
                val links = JSONArray()
                item.links.forEach { link ->
                    links.put(
                        JSONObject()
                            .put("url", link.url)
                            .put("label", link.label)
                            .put("via", link.via)
                            .put("group", link.group)
                            .put("languages", link.languages),
                    )
                }
                items.put(
                    JSONObject()
                        .put("title", item.title)
                        .put("detailUrl", item.detailUrl)
                        .put("status", item.status.name)
                        .put("note", item.note ?: JSONObject.NULL)
                        .put("manualUrl", item.manualUrl ?: JSONObject.NULL)
                        .put("languages", item.languages)
                        .put("checkedAt", item.checkedAt)
                        .put("links", links),
                )
            }
            json.put("items", items)
            file.writeText(json.toString())
        }
    }

    fun load(): FichierState? = runCatching {
        if (!file.isFile) return null
        val json = JSONObject(file.readText())
        val phase = runCatching { FichierPhase.valueOf(json.optString("phase")) }
            .getOrDefault(FichierPhase.IDLE)
        if (phase == FichierPhase.RUNNING || phase == FichierPhase.IDLE) return null

        val request = json.optJSONObject("request")?.let {
            FichierRequest(
                address = it.optString("address", FichierRequest.DEFAULT_ADDRESS),
                keyword = it.optString("keyword", FichierRequest.DEFAULT_KEYWORD),
                maxItems = if (it.isNull("maxItems")) null else it.optInt("maxItems", 0).takeIf { value -> value > 0 },
            )
        }
        val items = ArrayList<FichierItem>()
        val array = json.optJSONArray("items") ?: JSONArray()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val links = ArrayList<FichierLink>()
            val linkArray = obj.optJSONArray("links") ?: JSONArray()
            for (linkIndex in 0 until linkArray.length()) {
                val link = linkArray.optJSONObject(linkIndex) ?: continue
                links += FichierLink(
                    url = link.optString("url"),
                    label = link.optString("label"),
                    via = link.optString("via"),
                    group = link.optString("group"),
                    languages = link.optString("languages"),
                )
            }
            items += FichierItem(
                title = obj.optString("title"),
                detailUrl = obj.optString("detailUrl"),
                status = runCatching { ItemStatus.valueOf(obj.optString("status")) }
                    .getOrDefault(ItemStatus.PENDING),
                links = links,
                note = obj.text("note"),
                manualUrl = obj.text("manualUrl"),
                languages = obj.optString("languages"),
                checkedAt = obj.optLong("checkedAt"),
            )
        }
        FichierState(
            phase = phase,
            request = request,
            searchUrl = json.optString("searchUrl"),
            items = items,
            message = json.text("message"),
            startedAt = json.optLong("startedAt"),
            finishedAt = json.optLong("finishedAt"),
        )
    }.getOrNull()

    fun clear() {
        runCatching { file.delete() }
    }

    companion object {
        private const val FILE_NAME = "fichier_last.json"
    }
}

/** JSON null 과 빈 문자열을 모두 '값 없음'으로 봅니다. */
private fun JSONObject.text(key: String): String? {
    if (isNull(key)) return null
    return optString(key).takeIf { it.isNotBlank() }
}

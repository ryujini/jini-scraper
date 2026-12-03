package com.jinisoft.jiniscraper.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jinisoft.jiniscraper.core.PageRecord
import com.jinisoft.jiniscraper.core.PageRecordMerger
import org.json.JSONArray
import java.time.Instant

/**
 * 페이지 단위 수집 결과를 SQLite 에 남깁니다.
 *
 * 기존 화면은 지금처럼 `last_result.json`([ResultStore])을 그대로 보므로 UI 호환은 유지되고,
 * 이 DB 는 '어떤 페이지에서 무엇을 모았는지'를 URL 별로 중복 없이 쌓아 두는 두 번째 저장소입니다.
 * 기기는 앱 안에만 두고 서버로 보내지 않습니다.
 */
class PageDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
              $COL_URL TEXT PRIMARY KEY,
              $COL_TITLE TEXT NOT NULL DEFAULT '',
              $COL_DESCRIPTION TEXT NOT NULL DEFAULT '',
              $COL_CONTENT TEXT NOT NULL DEFAULT '',
              $COL_IMAGES TEXT NOT NULL DEFAULT '[]',
              $COL_VIDEOS TEXT NOT NULL DEFAULT '[]',
              $COL_FILES TEXT NOT NULL DEFAULT '[]',
              $COL_LINKS TEXT NOT NULL DEFAULT '[]',
              $COL_PARENT TEXT NOT NULL DEFAULT '',
              $COL_DEPTH INTEGER NOT NULL DEFAULT 0,
              $COL_DOMAIN TEXT NOT NULL DEFAULT '',
              $COL_STATUS TEXT NOT NULL DEFAULT 'ok',
              $COL_COLLECTED TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_pages_domain ON $TABLE($COL_DOMAIN)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 수집 기록은 다시 만들 수 있으므로 구조가 바뀌면 새로 만듭니다.
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        onCreate(db)
    }

    /** 같은 URL 이면 새 행을 만들지 않고 사진·파일·링크만 병합해 갱신합니다. */
    fun upsert(record: PageRecord): PageRecord {
        if (record.url.isBlank()) return record
        val stamped = if (record.collectedAt.isBlank()) {
            record.copy(collectedAt = Instant.now().toString())
        } else {
            record
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existing = load(stamped.url, db)
            val merged = PageRecordMerger.merge(existing, stamped)
            val values = ContentValues().apply {
                put(COL_URL, merged.url)
                put(COL_TITLE, merged.title)
                put(COL_DESCRIPTION, merged.description)
                put(COL_CONTENT, merged.content)
                put(COL_IMAGES, toJson(merged.images))
                put(COL_VIDEOS, toJson(merged.videos))
                put(COL_FILES, toJson(merged.files))
                put(COL_LINKS, toJson(merged.links))
                put(COL_PARENT, merged.parentUrl)
                put(COL_DEPTH, merged.depth)
                put(COL_DOMAIN, merged.domain)
                put(COL_STATUS, merged.status)
                put(COL_COLLECTED, merged.collectedAt)
            }
            db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
            return merged
        } finally {
            db.endTransaction()
        }
    }

    fun load(url: String): PageRecord? = load(url, readableDatabase)

    private fun load(url: String, db: SQLiteDatabase): PageRecord? {
        db.query(
            TABLE, null, "$COL_URL = ?", arrayOf(url), null, null, null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            fun text(column: String): String = cursor.getString(cursor.getColumnIndexOrThrow(column)).orEmpty()
            return PageRecord(
                url = text(COL_URL),
                title = text(COL_TITLE),
                description = text(COL_DESCRIPTION),
                content = text(COL_CONTENT),
                images = fromJson(text(COL_IMAGES)),
                videos = fromJson(text(COL_VIDEOS)),
                files = fromJson(text(COL_FILES)),
                links = fromJson(text(COL_LINKS)),
                parentUrl = text(COL_PARENT),
                depth = cursor.getInt(cursor.getColumnIndexOrThrow(COL_DEPTH)),
                domain = text(COL_DOMAIN),
                status = text(COL_STATUS),
                collectedAt = text(COL_COLLECTED),
            )
        }
    }

    /** 저장된 페이지 수(설정·로그 표시용). */
    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE", null).use { cursor ->
        if (cursor.moveToFirst()) cursor.getInt(0) else 0
    }

    /** 최근에 수집한 페이지부터. */
    fun recent(limit: Int = 50): List<PageRecord> {
        val out = ArrayList<PageRecord>()
        readableDatabase.query(
            TABLE, null, null, null, null, null,
            "$COL_COLLECTED DESC", limit.toString(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                fun text(column: String): String = cursor.getString(cursor.getColumnIndexOrThrow(column)).orEmpty()
                out += PageRecord(
                    url = text(COL_URL),
                    title = text(COL_TITLE),
                    description = text(COL_DESCRIPTION),
                    content = text(COL_CONTENT),
                    images = fromJson(text(COL_IMAGES)),
                    videos = fromJson(text(COL_VIDEOS)),
                    files = fromJson(text(COL_FILES)),
                    links = fromJson(text(COL_LINKS)),
                    parentUrl = text(COL_PARENT),
                    depth = cursor.getInt(cursor.getColumnIndexOrThrow(COL_DEPTH)),
                    domain = text(COL_DOMAIN),
                    status = text(COL_STATUS),
                    collectedAt = text(COL_COLLECTED),
                )
            }
        }
        return out
    }

    fun clear() {
        writableDatabase.delete(TABLE, null, null)
    }

    private fun toJson(values: List<String>): String {
        val array = JSONArray()
        values.forEach { array.put(it) }
        return array.toString()
    }

    private fun fromJson(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until array.length()) {
            val value = array.optString(i, "")
            if (value.isNotBlank()) out += value
        }
        return out
    }

    companion object {
        const val DB_NAME = "jini_scraper_pages.db"
        const val DB_VERSION = 1
        private const val TABLE = "pages"
        private const val COL_URL = "url"
        private const val COL_TITLE = "title"
        private const val COL_DESCRIPTION = "description"
        private const val COL_CONTENT = "content"
        private const val COL_IMAGES = "images"
        private const val COL_VIDEOS = "videos"
        private const val COL_FILES = "files"
        private const val COL_LINKS = "links"
        private const val COL_PARENT = "parentUrl"
        private const val COL_DEPTH = "depth"
        private const val COL_DOMAIN = "domain"
        private const val COL_STATUS = "status"
        private const val COL_COLLECTED = "collectedAt"
    }
}

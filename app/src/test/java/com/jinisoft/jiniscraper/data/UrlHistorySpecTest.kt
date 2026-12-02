package com.jinisoft.jiniscraper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlHistorySpecTest {

    @Test
    fun `새 주소가 맨 앞에 오고 중복은 하나만 남는다`() {
        var list = emptyList<String>()
        list = UrlHistorySpec.add(list, "https://a.com/board")
        list = UrlHistorySpec.add(list, "https://b.com/list")
        list = UrlHistorySpec.add(list, " https://a.com/board ")
        assertEquals(listOf("https://a.com/board", "https://b.com/list"), list)
    }

    @Test
    fun `http 로 시작하지 않는 값은 넣지 않는다`() {
        val list = UrlHistorySpec.add(emptyList(), "example.com")
        assertTrue(list.isEmpty())
    }

    @Test
    fun `삭제하면 그 주소만 빠진다`() {
        val list = listOf("https://a.com", "https://b.com")
        assertEquals(listOf("https://b.com"), UrlHistorySpec.remove(list, "https://a.com"))
    }

    @Test
    fun `최대 개수를 넘으면 오래된 것부터 버린다`() {
        var list = emptyList<String>()
        repeat(UrlHistorySpec.MAX + 5) { index ->
            list = UrlHistorySpec.add(list, "https://example.com/$index")
        }
        assertEquals(UrlHistorySpec.MAX, list.size)
        assertEquals("https://example.com/${UrlHistorySpec.MAX + 4}", list.first())
    }
}

package com.jinisoft.jiniscraper.fichier

/** 1fichier 주소인지, 1fichier 로 이어지는 경유 페이지인지, 광고·안내 링크인지 가릅니다. */
object FichierLinks {

    const val FICHIER_HOST = "1fichier.com"

    private val FICHIER_ID = Regex("^[A-Za-z0-9]{4,64}$")

    private val INTERMEDIATE_ARCHIVE_HOSTS = listOf(
        "downloadgameps3.net",
        "downloadgameps3.com",
        "dlpsgame.com",
    )
    private val ARCHIVE_PATH = Regex("^/archives?/\\d+", RegexOption.IGNORE_CASE)
    private val FILECRYPT_HOSTS = listOf("filecrypt.cc", "filecrypt.co", "filecrypt.to")

    /** 광고·트래킹·사람을 다른 곳으로 보내는 링크 — 따라가지 않습니다. */
    private val AD_HOSTS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "ad.a-ads.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "adnxs.com",
        "popads.net",
        "propellerads.com",
        "clk.sh",
        "adf.ly",
        "shorte.st",
        "linkvertise.com",
    )

    /** 안내(가이드)·도구·SNS 링크 — 주소 추출 대상이 아닙니다. */
    private val IGNORED_HOSTS = listOf(
        "x.com",
        "twitter.com",
        "facebook.com",
        "fb.com",
        "instagram.com",
        "t.me",
        "telegram.me",
        "discord.gg",
        "discord.com",
        "youtube.com",
        "youtu.be",
        "tiktok.com",
        "pinterest.com",
        "reddit.com",
        "patreon.com",
        "paypal.com",
        "blogger.com",
        "blogspot.com",
        "googleusercontent.com",
        "xrel.to",
        "prosperopatches.com",
        "akirabox.com",
        "akirabox.to",
        "vikingfile.com",
        "send.cm",
        "mediafire.com",
        "gofile.io",
        "1cloudfile.com",
        "ranoz.gg",
        "rootz.so",
        "mega.nz",
        "drive.google.com",
    )

    private val IGNORED_PATH_WORDS = listOf(
        "guide-download",
        "use-jdownload",
        "all-guide",
        "/guide",
        "install-guide",
        "how-to-download",
        "tutorial",
        "donate",
        "privacy-policy",
        "dmca",
        "contact",
        "about-us",
    )

    private val IMAGE_OR_MEDIA = Regex(
        "\\.(jpe?g|png|gif|webp|bmp|svg|ico|mp4|webm|mp3|css|js)(\\?|$)",
        RegexOption.IGNORE_CASE,
    )

    fun hostOf(url: String): String {
        val match = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]+)").find(url.trim()) ?: return ""
        return match.groupValues[1].lowercase().removePrefix("www.")
    }

    fun isFichier(url: String): Boolean {
        val host = hostOf(url)
        return host == FICHIER_HOST || host.endsWith(".$FICHIER_HOST")
    }

    /**
     * 1fichier 주소를 표준형(`https://1fichier.com/?<id>`)으로 다듬습니다.
     *
     * 제휴 파라미터(`&af=...`)·추적 값은 떼고 파일 id 만 남깁니다. id 가 없으면 null.
     */
    fun normalizeFichier(url: String): String? {
        if (!isFichier(url)) return null
        val index = url.lowercase().indexOf(FICHIER_HOST)
        if (index < 0) return null
        val tail = url.substring(index + FICHIER_HOST.length)
            .substringBefore('#')
            .trimStart('/')
        val parts = tail.split('&', '?', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val id = parts
            .firstOrNull { !it.lowercase().startsWith("af=") }
            ?.substringBefore('=')
            ?.trim()
            ?: return null
        if (!FICHIER_ID.matches(id)) return null
        return "https://$FICHIER_HOST/?$id"
    }

    /** 1fichier 로 이어지는 경유 페이지(다운로드 아카이브·컨테이너)인지. */
    fun isIntermediate(url: String): Boolean {
        if (!url.startsWith("http", ignoreCase = true)) return false
        if (isFichier(url) || isIgnored(url)) return false
        val host = hostOf(url)
        val path = pathOf(url)
        if (INTERMEDIATE_ARCHIVE_HOSTS.any { host == it || host.endsWith(".$it") }) {
            return ARCHIVE_PATH.containsMatchIn(path)
        }
        if (FILECRYPT_HOSTS.any { host == it || host.endsWith(".$it") }) {
            return path.contains("/Container/", ignoreCase = true)
        }
        return false
    }

    /** 광고·가이드·SNS·이미지처럼 따라가지 않을 링크인지. */
    fun isIgnored(url: String): Boolean {
        if (!url.startsWith("http", ignoreCase = true)) return true
        val host = hostOf(url)
        if (AD_HOSTS.any { host == it || host.endsWith(".$it") }) return true
        if (IGNORED_HOSTS.any { host == it || host.endsWith(".$it") }) return true
        val path = pathOf(url).lowercase()
        if (IGNORED_PATH_WORDS.any { path.contains(it) }) return true
        if (IMAGE_OR_MEDIA.containsMatchIn(path)) return true
        return false
    }

    /** 목록 페이지에서 글 링크가 아닌 것(분류·태그·페이지 넘김·검색 등). */
    fun isListNoise(url: String): Boolean {
        val path = pathOf(url).lowercase()
        if (path.contains("/category/") || path.contains("/tag/") || path.contains("/author/")) return true
        if (path.contains("/page/") || path.contains("/feed") || path.contains("/wp-json/")) return true
        if (path.contains("/search") || path.contains("/list-") || path.contains("/list_")) return true
        if (path.contains("/all-guide") || path.contains("/daily-update")) return true
        if (path.contains("/wp-content/") || path.contains("/wp-admin/")) return true
        val lower = url.lowercase()
        if (lower.contains("?s=") || lower.contains("&s=")) return true
        if (lower.contains("replytocom") || lower.contains("/cdn-cgi/")) return true
        return false
    }

    /** 주소에서 경로만(`/archives/1?...` → `/archives/1`). */
    fun pathOf(url: String): String {
        val noScheme = url.trim().replaceFirst(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://"), "")
        val slash = noScheme.indexOf('/')
        if (slash < 0) return "/"
        return noScheme.substring(slash).substringBefore('#')
    }
}

package com.clover.photopopup

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object InstaFetcher {
    const val UA = "Mozilla/5.0 (Linux; Android 13; SM-S911N) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val POST = Regex("""instagram\.com/(?:[A-Za-z0-9_.]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""")
    private val REEL = Regex("""instagram\.com/(?:[A-Za-z0-9_.]+/)?(?:reel|reels|tv)/""")
    private val IMG_EXT = setOf("jpg", "jpeg", "png", "webp", "gif")
    private val VID_EXT = setOf("mp4", "mov", "webm", "m4v")

    /** 글자 속에서 인스타 "게시물(사진)" 링크를 찾아 깔끔한 주소로 돌려준다. */
    fun extractLink(text: String?): String? {
        if (text == null) return null
        val m = POST.find(text) ?: return null
        return "https://www.instagram.com/p/" + m.groupValues[1] + "/"
    }

    fun isReel(text: String?): Boolean {
        if (text == null) return false
        return REEL.containsMatchIn(text)
    }

    fun shortLink(link: String): String = link.removePrefix("https://").removePrefix("www.")

    private fun clean(s: String): String {
        return s.replace("\\\\/", "/").replace("\\/", "/")
            .replace("\\\\u0026", "&").replace("\\u0026", "&")
            .replace("&amp;", "&")
    }

    private fun httpGet(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
        try {
            if (c.responseCode != 200) throw IOException("http " + c.responseCode)
            val bytes = c.inputStream.use { it.readBytes() }
            return String(bytes, Charsets.UTF_8)
        } finally {
            c.disconnect()
        }
    }

    /** 앱이 직접 받아 보는 1차 시도. 막히면 빈 목록을 돌려준다. */
    fun fetchImageUrls(link: String): List<String> {
        val code = POST.find(link)?.groupValues?.get(1) ?: return emptyList()
        val out = LinkedHashMap<String, String>()
        fun add(raw: String) {
            val u = clean(raw)
            if (!u.startsWith("http")) return
            val key = u.substringBefore('?').substringAfterLast('/')
            if (key.isNotEmpty() && !out.containsKey(key)) out[key] = u
        }
        try {
            val html = httpGet("https://www.instagram.com/p/" + code + "/embed/captioned/")
            val vids = Regex("\"video_url\"\\s*:\\s*\"([^\"]+)\"").findAll(html).toList()
            if (vids.isNotEmpty()) {
                for (m in vids) add(m.groupValues[1])
            } else {
                for (m in Regex("\"display_url\"\\s*:\\s*\"([^\"]+)\"").findAll(html)) add(m.groupValues[1])
            }
            if (out.isEmpty()) {
                for (m in Regex("<img[^>]*EmbeddedMediaImage[^>]*>").findAll(html)) {
                    val s = Regex("src=\"([^\"]+)\"").find(m.value)
                    if (s != null) add(s.groupValues[1])
                }
            }
        } catch (e: Exception) {
        }
        if (out.isEmpty()) {
            try {
                val html = httpGet(link)
                val a = Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\"").find(html)
                val b = Regex("<meta[^>]+content=\"([^\"]+)\"[^>]+property=\"og:image\"").find(html)
                val g = a ?: b
                if (g != null) add(g.groupValues[1])
            } catch (e: Exception) {
            }
        }
        return out.values.toList()
    }

    private fun extOf(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#')
        val e = path.substringAfterLast('.', "").lowercase()
        return if (e in IMG_EXT || e in VID_EXT) e else null
    }

    fun isImageUrl(url: String): Boolean = extOf(url) != null

    /** 주소의 사진을 폴더에 저장한다. 사진이 아니거나 실패하면 null. */
    fun downloadTo(
        c: Context, url: String, folder: String,
        ua: String = UA, referer: String? = null, cookie: String? = null
    ): File? {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", ua)
            if (referer != null) conn.setRequestProperty("Referer", referer)
            if (cookie != null) conn.setRequestProperty("Cookie", cookie)
            if (conn.responseCode != 200) return null
            val type = (conn.contentType ?: "").lowercase()
            var ext: String? = when {
                type.contains("png") -> "png"
                type.contains("webp") -> "webp"
                type.contains("gif") -> "gif"
                type.contains("jpeg") || type.contains("jpg") -> "jpg"
                type.contains("mp4") -> "mp4"
                type.contains("quicktime") -> "mov"
                type.contains("webm") -> "webm"
                else -> null
            }
            if (ext == null) {
                ext = extOf(url)
                if (ext == null && type.startsWith("image/")) ext = "jpg"
                if (ext == null && type.startsWith("video/")) ext = "mp4"
            }
            if (ext == null) return null
            if (!type.startsWith("image/") && !type.startsWith("video/") && !type.contains("octet-stream")) return null
            val f = Store.newFile(c, folder, ext)
            conn.inputStream.use { ins ->
                f.outputStream().use { outs -> ins.copyTo(outs) }
            }
            if (f.length() < 2048) {
                f.delete()
                return null
            }
            return f
        } catch (e: Exception) {
            return null
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }
}

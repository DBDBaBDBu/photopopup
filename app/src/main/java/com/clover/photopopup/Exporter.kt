package com.clover.photopopup

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.Locale

/** 비밀 폴더의 사진·영상을 폰 갤러리(포토팝 앨범)로 내보낸다. 안드로이드 10 이상. */
object Exporter {

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 29

    private fun mimeOf(ext: String): String = when (ext) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        else -> "application/octet-stream"
    }

    /** 성공하면 true. 실패하면 갤러리에 만들던 파일을 지우고 false. */
    fun toGallery(c: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val video = Store.isVideo(f)
        val ext = f.extension.lowercase(Locale.ROOT)
        val cr = c.contentResolver
        val cv = ContentValues()
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
        cv.put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(ext))
        val folder = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/포토팝")
        cv.put(MediaStore.MediaColumns.DATE_TAKEN, f.lastModified())
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = try {
            cr.insert(base, cv)
        } catch (e: Exception) {
            null
        }
        if (uri == null) return false
        try {
            val out = cr.openOutputStream(uri)
            if (out == null) {
                cr.delete(uri, null, null)
                return false
            }
            out.use { o ->
                f.inputStream().use { i -> i.copyTo(o) }
            }
            val done = ContentValues()
            done.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, done, null, null)
            return true
        } catch (e: Exception) {
            try {
                cr.delete(uri, null, null)
            } catch (e2: Exception) {
            }
            return false
        }
    }
}

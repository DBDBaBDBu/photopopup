package com.clover.photopopup

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Photo(val file: File) {
    val key: String get() = file.absolutePath
    val isVideo: Boolean get() = Store.isVideo(file)
}

/** 앱 안에 폴더별로 사진을 보관한다. (앱 전용 저장 공간, 별도 권한 불필요) */
object Store {
    private val VIDEO_EXT = setOf("mp4", "mov", "webm", "m4v", "3gp")
    private val EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic") + VIDEO_EXT

    fun isVideo(f: File): Boolean = f.extension.lowercase(Locale.ROOT) in VIDEO_EXT

    fun root(c: Context): File {
        val base = c.getExternalFilesDir(null) ?: c.filesDir
        val r = File(base, "folders")
        if (!r.exists()) r.mkdirs()
        return r
    }

    fun dir(c: Context, name: String): File = File(root(c), name)

    fun safeName(s: String): String {
        var t = s.trim()
        t = t.replace(Regex("[\\\\/:*?\"<>|]"), "")
        t = t.replace(Regex("^\\.+"), "")
        if (t.length > 30) t = t.substring(0, 30)
        return t.trim()
    }

    fun folders(c: Context): List<String> {
        val list = root(c).listFiles() ?: return emptyList()
        val names = ArrayList<String>()
        for (f in list) {
            if (f.isDirectory) names.add(f.name)
        }
        names.sortWith(Comparator { a, b -> a.compareTo(b, ignoreCase = true) })
        return names
    }

    fun ensureDefault(c: Context) {
        if (folders(c).isEmpty()) dir(c, "기본").mkdirs()
    }

    fun exists(c: Context, name: String): Boolean = dir(c, name).isDirectory

    fun create(c: Context, raw: String): String? {
        val n = safeName(raw)
        if (n.isEmpty()) return null
        val d = dir(c, n)
        if (d.exists()) return n
        return if (d.mkdirs()) n else null
    }

    fun rename(c: Context, old: String, raw: String): String? {
        val n = safeName(raw)
        if (n.isEmpty()) return null
        if (n == old) return n
        val to = dir(c, n)
        if (to.exists()) return null
        val ok = dir(c, old).renameTo(to)
        if (!ok) return null
        Prefs.renameFolder(c, old, n)
        return n
    }

    fun delete(c: Context, name: String) {
        val d = dir(c, name)
        val fs = d.listFiles()
        if (fs != null) {
            for (f in fs) f.delete()
        }
        d.delete()
        Prefs.clearFolder(c, name)
    }

    fun photos(c: Context, name: String): List<Photo> {
        val fs = dir(c, name).listFiles() ?: return emptyList()
        val out = ArrayList<File>()
        for (f in fs) {
            if (!f.isFile || f.name.startsWith(".")) continue
            val ext = f.extension.lowercase(Locale.ROOT)
            if (ext in EXT) out.add(f)
        }
        out.sortWith(Comparator { a, b ->
            val d = b.lastModified().compareTo(a.lastModified())
            if (d != 0) d else b.name.compareTo(a.name)
        })
        val res = ArrayList<Photo>()
        for (f in out) res.add(Photo(f))
        return res
    }

    /** 사진을 받아 온 인스타 게시물 주소를 사진 옆 파일(.src)에 적어 둔다. */
    fun setSource(f: File, link: String) {
        try {
            File(f.path + ".src").writeText(link)
        } catch (e: Exception) {
        }
    }

    fun source(f: File): String? {
        val s = File(f.path + ".src")
        if (!s.isFile) return null
        return try {
            val t = s.readText().trim()
            if (t.isEmpty()) null else t
        } catch (e: Exception) {
            null
        }
    }

    fun deletePhoto(f: File) {
        f.delete()
        File(f.path + ".src").delete()
    }

    fun count(c: Context, name: String): Int = photos(c, name).size

    fun totalCount(c: Context): Int {
        var n = 0
        for (f in folders(c)) n += count(c, f)
        return n
    }

    fun newFile(c: Context, folder: String, ext: String): File {
        val d = dir(c, folder)
        if (!d.exists()) d.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        var i = 1
        while (true) {
            val f = File(d, stamp + "_" + i + "." + ext)
            if (!f.exists()) return f
            i += 1
        }
    }

    fun move(c: Context, files: List<File>, toFolder: String): Int {
        var n = 0
        val d = dir(c, toFolder)
        if (!d.exists()) d.mkdirs()
        for (f in files) {
            var target = File(d, f.name)
            var i = 1
            while (target.exists()) {
                target = File(d, f.nameWithoutExtension + "_" + i + "." + f.extension)
                i += 1
            }
            val srcFile = File(f.path + ".src")
            if (f.renameTo(target)) {
                n += 1
                if (srcFile.isFile) srcFile.renameTo(File(target.path + ".src"))
            } else {
                try {
                    f.copyTo(target)
                    if (srcFile.isFile) srcFile.copyTo(File(target.path + ".src"), true)
                    deletePhoto(f)
                    n += 1
                } catch (e: Exception) {
                }
            }
        }
        return n
    }
}

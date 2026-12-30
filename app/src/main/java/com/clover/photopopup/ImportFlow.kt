package com.clover.photopopup

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File
import java.util.concurrent.Executors

/**
 * 갤러리의 사진·영상을 폴더로 가져온다.
 * 1) 폴더에 복사 → 2) 복사된 것만 갤러리 휴지통으로 이동(폰이 허락 창을 띄움)
 */
class ImportFlow(private val act: Activity, private val onDone: () -> Unit) {

    companion object {
        const val REQ_PICK = 7310
        const val REQ_TRASH = 7311
    }

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var folder = ""
    private var copied = 0
    private var trashable = 0

    /** 폰의 사진 선택 화면을 연다. */
    fun pick(toFolder: String) {
        folder = toFolder
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        Vault.hold(90_000L)
        try {
            act.startActivityForResult(i, REQ_PICK)
        } catch (e: Exception) {
            Toast.makeText(act, "사진 선택 화면을 열 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    /** Activity의 onActivityResult에서 불러 준다. 처리했으면 true. */
    fun handleResult(req: Int, res: Int, data: Intent?): Boolean {
        if (req == REQ_PICK) {
            if (res == Activity.RESULT_OK && data != null) {
                val uris = ArrayList<Uri>()
                val cd = data.clipData
                if (cd != null) {
                    for (k in 0 until cd.itemCount) uris.add(cd.getItemAt(k).uri)
                } else {
                    val d = data.data
                    if (d != null) uris.add(d)
                }
                start(uris, folder)
            }
            return true
        }
        if (req == REQ_TRASH) {
            val ok = res == Activity.RESULT_OK
            val msg = if (ok) {
                if (trashable >= copied) {
                    copied.toString() + "장을 옮겼어요. 갤러리 휴지통에서 30일간 되살릴 수 있어요"
                } else {
                    trashable.toString() + "장을 옮기고 " + (copied - trashable) +
                            "장은 복사만 했어요(갤러리 원본은 그대로예요)"
                }
            } else {
                copied.toString() + "장을 복사했어요(갤러리 원본은 그대로예요)"
            }
            Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
            onDone()
            return true
        }
        return false
    }

    /** 고른 사진·영상을 폴더에 복사하고, 갤러리 원본은 휴지통으로 보낸다. */
    fun start(uris: List<Uri>, toFolder: String) {
        if (uris.isEmpty()) return
        folder = toFolder
        Toast.makeText(act, uris.size.toString() + "장 가져오는 중…", Toast.LENGTH_SHORT).show()
        io.execute {
            val now = System.currentTimeMillis()
            val okUris = ArrayList<Uri>()
            for ((k, u) in uris.withIndex()) {
                val f = copyOne(u, toFolder, k, now)
                if (f != null) okUris.add(u)
            }
            val targets = ArrayList<Uri>()
            for (u in okUris) {
                val m = mediaUri(u)
                if (m != null) targets.add(m)
            }
            ui.post {
                if (act.isFinishing) return@post
                copied = okUris.size
                trashable = targets.size
                OverlayService.refresh(act, toFolder)
                if (copied == 0) {
                    Toast.makeText(act, "가져오지 못했어요(사진·영상 파일이 아니에요)", Toast.LENGTH_LONG).show()
                    onDone()
                } else if (Build.VERSION.SDK_INT >= 30 && targets.isNotEmpty()) {
                    try {
                        val pi = MediaStore.createTrashRequest(act.contentResolver, targets, true)
                        Vault.hold(90_000L)
                        act.startIntentSenderForResult(pi.intentSender, REQ_TRASH, null, 0, 0, 0)
                    } catch (e: Exception) {
                        Toast.makeText(
                            act, copied.toString() + "장을 복사했어요(갤러리 원본은 그대로예요)",
                            Toast.LENGTH_LONG
                        ).show()
                        onDone()
                    }
                } else {
                    Toast.makeText(
                        act, copied.toString() + "장을 복사했어요(갤러리 원본은 그대로예요)",
                        Toast.LENGTH_LONG
                    ).show()
                    onDone()
                }
            }
        }
    }

    private fun copyOne(uri: Uri, toFolder: String, k: Int, now: Long): File? {
        val cr = act.contentResolver
        val type = (cr.getType(uri) ?: "").lowercase()
        var ext = extFromType(type)
        if (ext == null) ext = extFromName(nameOf(uri))
        if (ext == null) return null
        val f = Store.newFile(act, toFolder, ext)
        try {
            val ins = cr.openInputStream(uri) ?: return null
            ins.use { input ->
                f.outputStream().use { out -> input.copyTo(out) }
            }
            if (f.length() <= 0L) {
                f.delete()
                return null
            }
            f.setLastModified(now - k * 1000L)
            return f
        } catch (e: Exception) {
            f.delete()
            return null
        }
    }

    private fun extFromType(t: String): String? = when {
        t.contains("jpeg") || t.contains("jpg") -> "jpg"
        t.contains("png") -> "png"
        t.contains("webp") -> "webp"
        t.contains("gif") -> "gif"
        t.contains("heic") || t.contains("heif") -> "heic"
        t.contains("mp4") -> "mp4"
        t.contains("quicktime") -> "mov"
        t.contains("webm") -> "webm"
        t.contains("3gpp") -> "3gp"
        else -> null
    }

    private fun nameOf(uri: Uri): String {
        try {
            val c = act.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (c != null) {
                c.use {
                    if (it.moveToFirst()) return it.getString(0) ?: ""
                }
            }
        } catch (e: Exception) {
        }
        return uri.lastPathSegment ?: ""
    }

    private fun extFromName(n: String): String? {
        val e = n.substringAfterLast('.', "").lowercase()
        return when (e) {
            "jpg", "jpeg" -> "jpg"
            "png", "webp", "gif", "mp4", "mov", "webm", "m4v", "3gp" -> e
            "heic", "heif" -> "heic"
            else -> null
        }
    }

    /** 갤러리(MediaStore)에 있는 파일이면 그 주소를 돌려준다. 아니면 null(복사만 가능). */
    private fun mediaUri(uri: Uri): Uri? {
        try {
            val auth = uri.authority
            if (auth == "media") {
                val p = uri.path ?: ""
                return if (p.startsWith("/picker")) null else uri
            }
            if (Build.VERSION.SDK_INT >= 31 && auth == "com.android.providers.media.documents" &&
                DocumentsContract.isDocumentUri(act, uri)
            ) {
                return MediaStore.getMediaUri(act, uri)
            }
        } catch (e: Exception) {
        }
        return null
    }
}

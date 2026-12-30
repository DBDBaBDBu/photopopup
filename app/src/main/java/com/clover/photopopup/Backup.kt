package com.clover.photopopup

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupException(msg: String) : Exception(msg)

/**
 * 백업 파일: [PPBK1][소금16][IV16][ 암호화된 zip ... ][검증값32]
 * - zip 안: normal/<폴더>/<파일>, secret/<폴더>/<파일> (비밀 폴더 포함, .src 출처 파일도 포함)
 * - 비밀번호로 만든 열쇠로 AES-CTR 암호화하고, 파일 전체를 HMAC-SHA256 으로 검증한다.
 *   (비밀번호가 틀리거나 파일이 깨졌으면 복원 전에 알아낸다)
 */
object Backup {

    private val MAGIC = "PPBK1".toByteArray(Charsets.US_ASCII)
    private const val HEAD = 5 + 16 + 16
    private const val TAG = 32
    private const val ITER = 120000

    class Result(val files: Int, val bytes: Long)

    private fun keys(pw: String, salt: ByteArray): Array<ByteArray> {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(pw.toCharArray(), salt, ITER, 256)).encoded
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(k, "HmacSHA256"))
        val enc = m.doFinal("enc".toByteArray(Charsets.US_ASCII))
        val mac = m.doFinal("mac".toByteArray(Charsets.US_ASCII))
        return arrayOf(enc, mac)
    }

    /** 바깥으로 나가는 바이트를 검증값 계산에 같이 넣는 출력 통로. close 해도 아래 통로는 닫지 않는다. */
    private class MacOut(private val out: OutputStream, private val mac: Mac) : OutputStream() {
        var written = 0L
        override fun write(b: Int) {
            mac.update(b.toByte())
            out.write(b)
            written += 1
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            mac.update(b, off, len)
            out.write(b, off, len)
            written += len
        }

        override fun flush() {
            out.flush()
        }

        override fun close() {
            out.flush()
        }
    }

    private class LimitIn(private val src: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0L) return -1
            val b = src.read()
            if (b >= 0) left -= 1
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0L) return -1
            val n = src.read(b, off, Math.min(len.toLong(), left).toInt())
            if (n > 0) left -= n.toLong()
            return n
        }
    }

    // ------------------------------------------------------------ 만들기
    fun write(c: Context, uri: Uri, pw: String): Result {
        val rnd = SecureRandom()
        val salt = ByteArray(16)
        rnd.nextBytes(salt)
        val iv = ByteArray(16)
        rnd.nextBytes(iv)
        val ks = keys(pw, salt)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(ks[1], "HmacSHA256"))
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(ks[0], "AES"), IvParameterSpec(iv))

        val raw = c.contentResolver.openOutputStream(uri, "w")
            ?: throw IOException("저장 위치를 열 수 없어요")
        var count = 0
        var total = 0L
        try {
            raw.write(MAGIC)
            raw.write(salt)
            raw.write(iv)
            mac.update(MAGIC)
            mac.update(salt)
            mac.update(iv)
            val macOut = MacOut(raw, mac)
            val cos = CipherOutputStream(macOut, cipher)
            val zos = ZipOutputStream(cos)
            zos.setLevel(0)

            zos.putNextEntry(ZipEntry("meta.txt"))
            zos.write("photopopup backup v1\n".toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val buf = ByteArray(65536)
            val names = ArrayList<String>()
            val dirs = ArrayList<File>()
            for (n in Store.folders(c)) {
                names.add("normal/" + n)
                dirs.add(Store.dir(c, n))
            }
            for (k in Store.secretFolders(c)) {
                names.add("secret/" + Store.displayName(k))
                dirs.add(Store.dir(c, k))
            }
            for (i in 0 until names.size) {
                zos.putNextEntry(ZipEntry(names[i] + "/"))
                zos.closeEntry()
                val fs = dirs[i].listFiles() ?: continue
                for (f in fs) {
                    if (!f.isFile) continue
                    zos.putNextEntry(ZipEntry(names[i] + "/" + f.name))
                    f.inputStream().use { ins ->
                        while (true) {
                            val r = ins.read(buf)
                            if (r < 0) break
                            zos.write(buf, 0, r)
                        }
                    }
                    zos.closeEntry()
                    count += 1
                }
            }
            zos.finish()
            zos.close()
            raw.write(mac.doFinal())
            raw.flush()
            total = HEAD.toLong() + macOut.written + TAG
        } finally {
            try {
                raw.close()
            } catch (e: Exception) {
            }
        }
        return Result(count, total)
    }

    // ------------------------------------------------------------ 되살리기
    private fun readHead(input: InputStream): ByteArray {
        val h = ByteArray(HEAD)
        var got = 0
        while (got < HEAD) {
            val r = input.read(h, got, HEAD - got)
            if (r < 0) throw BackupException("포토팝 백업 파일이 아니에요")
            got += r
        }
        for (i in MAGIC.indices) {
            if (h[i] != MAGIC[i]) throw BackupException("포토팝 백업 파일이 아니에요")
        }
        return h
    }

    /** 파일 전체를 읽어 검증값이 맞는지 본다. 맞으면 전체 길이를 돌려준다. */
    private fun verify(c: Context, uri: Uri, macKey: ByteArray): Long {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(macKey, "HmacSHA256"))
        val ins = c.contentResolver.openInputStream(uri) ?: throw IOException("파일을 열 수 없어요")
        ins.use { input ->
            val buf = ByteArray(65536)
            val hold = ByteArray(TAG + buf.size)
            var holdLen = 0
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n.toLong()
                System.arraycopy(buf, 0, hold, holdLen, n)
                holdLen += n
                if (holdLen > TAG) {
                    val upto = holdLen - TAG
                    mac.update(hold, 0, upto)
                    System.arraycopy(hold, upto, hold, 0, TAG)
                    holdLen = TAG
                }
            }
            if (holdLen != TAG || total < HEAD + TAG) throw BackupException("파일이 깨졌어요")
            val want = mac.doFinal()
            val tail = ByteArray(TAG)
            System.arraycopy(hold, 0, tail, 0, TAG)
            if (!MessageDigest.isEqual(want, tail)) {
                throw BackupException("비밀번호가 다르거나 파일이 깨졌어요")
            }
            return total
        }
    }

    private fun goodName(s: String): Boolean {
        if (s.isEmpty() || s == "." || s == "..") return false
        if (s.contains("/") || s.contains("\\") || s.contains("\u0000")) return false
        return true
    }

    fun restore(c: Context, uri: Uri, pw: String): Result {
        val head = c.contentResolver.openInputStream(uri)?.use { readHead(it) }
            ?: throw IOException("파일을 열 수 없어요")
        val salt = ByteArray(16)
        val iv = ByteArray(16)
        System.arraycopy(head, 5, salt, 0, 16)
        System.arraycopy(head, 21, iv, 0, 16)
        val ks = keys(pw, salt)
        val total = verify(c, uri, ks[1])

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(ks[0], "AES"), IvParameterSpec(iv))
        var count = 0
        val ins = c.contentResolver.openInputStream(uri) ?: throw IOException("파일을 열 수 없어요")
        ins.use { input ->
            readHead(input)
            val limited = LimitIn(input, total - HEAD - TAG)
            val zin = ZipInputStream(CipherInputStream(limited, cipher))
            val buf = ByteArray(65536)
            while (true) {
                val e = zin.nextEntry ?: break
                val parts = e.name.split("/")
                if (parts.size != 3) {
                    zin.closeEntry()
                    continue
                }
                val kind = parts[0]
                val folder = parts[1]
                val file = parts[2]
                if ((kind != "normal" && kind != "secret") || !goodName(folder) ||
                    Store.safeName(folder) != folder
                ) {
                    zin.closeEntry()
                    continue
                }
                val key = if (kind == "secret") Store.secretKey(folder) else folder
                val dir = Store.dir(c, key)
                if (!dir.exists()) dir.mkdirs()
                if (file.isEmpty() || !goodName(file)) {
                    zin.closeEntry()
                    continue
                }
                val target = File(dir, file)
                if (target.exists()) {
                    zin.closeEntry()
                    continue
                }
                try {
                    target.outputStream().use { out ->
                        while (true) {
                            val r = zin.read(buf)
                            if (r < 0) break
                            out.write(buf, 0, r)
                        }
                    }
                    if (!file.endsWith(".src")) count += 1
                } catch (ex: Exception) {
                    target.delete()
                }
                zin.closeEntry()
            }
        }
        return Result(count, total)
    }
}

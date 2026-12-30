package com.clover.photopopup

import android.content.Context
import java.security.MessageDigest

/**
 * 비밀 갤러리의 열림/잠금 상태.
 * - 비밀 패턴은 점 번호 순서를 변환한 값으로만 들고 있다.
 * - 앱 화면이 하나도 안 보이게 되면(홈 버튼·최근 앱·화면 꺼짐·뒤로 나가기) 즉시 잠근다.
 */
object Vault {

    private const val SECRET_HASH = "f6c0a286e6644d3c4ad5d016b29ca16544947fadb58c1a2fa6062fff07303cc9"

    @Volatile
    var unlocked = false
        private set

    private var started = 0
    private var holding = false
    private var holdUntil = 0L

    fun hash(tag: String, digits: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val b = md.digest(("ppv1|" + tag + "|" + digits).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (x in b) {
            val v = x.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString()
    }

    fun isSecretPattern(digits: String): Boolean = hash("sec", digits) == SECRET_HASH

    fun hasAdmin(c: Context): Boolean = Prefs.adminHash(c).isNotEmpty()

    fun isAdmin(c: Context, digits: String): Boolean =
        hasAdmin(c) && Prefs.adminHash(c) == hash("adm", digits)

    fun setAdmin(c: Context, digits: String) {
        Prefs.setAdminHash(c, hash("adm", digits))
    }

    fun unlock() {
        unlocked = true
    }

    fun lock() {
        unlocked = false
    }

    /**
     * 폰의 사진 선택 화면처럼 잠깐 다른 앱 화면으로 나갔다 오는 동안 잠그지 않는다.
     * 정해 둔 시간이 지나서 돌아오면 잠근다.
     */
    fun hold(ms: Long) {
        holding = true
        holdUntil = System.currentTimeMillis() + ms
    }

    /** 앱 화면이 하나 보이기 시작할 때(App 에서 불러 줌) */
    fun onStart() {
        if (started == 0 && holding && System.currentTimeMillis() > holdUntil) {
            unlocked = false
        }
        started += 1
        holding = false
    }

    /** 앱 화면이 하나 안 보이게 될 때(App 에서 불러 줌) */
    fun onStop(changingConfig: Boolean) {
        started -= 1
        if (started > 0) return
        started = 0
        if (changingConfig) return
        if (holding && System.currentTimeMillis() <= holdUntil) return
        unlocked = false
    }
}

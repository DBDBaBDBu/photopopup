package com.clover.photopopup

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("photopopup", Context.MODE_PRIVATE)

    // ---- 전체 공통 ----
    fun interval(c: Context): Int = sp(c).getInt("interval", 5)
    fun setInterval(c: Context, v: Int) = sp(c).edit().putInt("interval", v).apply()

    fun lastLink(c: Context): String = sp(c).getString("lastLink", "") ?: ""
    fun setLastLink(c: Context, v: String) = sp(c).edit().putString("lastLink", v).apply()

    fun lastFolder(c: Context): String = sp(c).getString("lastFolder", "") ?: ""
    fun setLastFolder(c: Context, v: String) = sp(c).edit().putString("lastFolder", v).apply()

    fun popupAfter(c: Context): Boolean = sp(c).getBoolean("popupAfter", true)
    fun setPopupAfter(c: Context, v: Boolean) = sp(c).edit().putBoolean("popupAfter", v).apply()

    fun askedNotif(c: Context): Boolean = sp(c).getBoolean("askedNotif", false)
    fun setAskedNotif(c: Context) = sp(c).edit().putBoolean("askedNotif", true).apply()

    // ---- 화면 모드 · 관리자 패턴 · 백업 ----
    fun dark(c: Context): Boolean = sp(c).getBoolean("dark", false)
    fun setDark(c: Context, v: Boolean) = sp(c).edit().putBoolean("dark", v).apply()

    /** 관리자 패턴은 변환한 값만 저장한다. */
    fun adminHash(c: Context): String = sp(c).getString("adm", "") ?: ""
    fun setAdminHash(c: Context, v: String) = sp(c).edit().putString("adm", v).apply()

    fun lastBackup(c: Context): Long = sp(c).getLong("lastBackup", 0L)
    fun setLastBackup(c: Context, v: Long) = sp(c).edit().putLong("lastBackup", v).apply()

    // ---- 폴더(팝업)별 ----
    private fun k(f: String, n: String) = "p:" + f + ":" + n

    fun widthDp(c: Context, f: String): Int = sp(c).getInt(k(f, "w"), 240)
    fun setWidthDp(c: Context, f: String, v: Int) = sp(c).edit().putInt(k(f, "w"), v).apply()

    fun heightDp(c: Context, f: String): Int = sp(c).getInt(k(f, "h"), -1)
    fun setHeightDp(c: Context, f: String, v: Int) = sp(c).edit().putInt(k(f, "h"), v).apply()

    fun posX(c: Context, f: String): Int = sp(c).getInt(k(f, "x"), -1)
    fun posY(c: Context, f: String): Int = sp(c).getInt(k(f, "y"), -1)
    fun setPos(c: Context, f: String, x: Int, y: Int) =
        sp(c).edit().putInt(k(f, "x"), x).putInt(k(f, "y"), y).apply()

    fun chipX(c: Context, f: String): Int = sp(c).getInt(k(f, "cx"), -1)
    fun chipY(c: Context, f: String): Int = sp(c).getInt(k(f, "cy"), -1)
    fun setChipPos(c: Context, f: String, x: Int, y: Int) =
        sp(c).edit().putInt(k(f, "cx"), x).putInt(k(f, "cy"), y).apply()

    fun auto(c: Context, f: String): Boolean = sp(c).getBoolean(k(f, "auto"), false)
    fun setAuto(c: Context, f: String, v: Boolean) = sp(c).edit().putBoolean(k(f, "auto"), v).apply()

    fun copyWindow(c: Context, from: String, to: String) {
        val e = sp(c).edit()
        e.putInt(k(to, "w"), widthDp(c, from))
        e.putInt(k(to, "h"), heightDp(c, from))
        e.putInt(k(to, "x"), posX(c, from))
        e.putInt(k(to, "y"), posY(c, from))
        e.apply()
    }

    fun renameFolder(c: Context, old: String, new: String) {
        val names = arrayOf("w", "h", "x", "y", "cx", "cy")
        val s = sp(c)
        val e = s.edit()
        for (n in names) {
            if (s.contains(k(old, n))) {
                e.putInt(k(new, n), s.getInt(k(old, n), -1))
                e.remove(k(old, n))
            }
        }
        if (s.contains(k(old, "auto"))) {
            e.putBoolean(k(new, "auto"), s.getBoolean(k(old, "auto"), false))
            e.remove(k(old, "auto"))
        }
        if (s.getString("lastFolder", "") == old) e.putString("lastFolder", new)
        e.apply()
    }

    fun clearFolder(c: Context, f: String) {
        val e = sp(c).edit()
        for (n in arrayOf("w", "h", "x", "y", "cx", "cy", "auto")) e.remove(k(f, n))
        if (sp(c).getString("lastFolder", "") == f) e.remove("lastFolder")
        e.apply()
    }
}

package com.clover.photopopup

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("photopopup", Context.MODE_PRIVATE)

    fun tree(c: Context): String? = sp(c).getString("tree", null)
    fun setTree(c: Context, v: String) = sp(c).edit().putString("tree", v).apply()

    fun sub(c: Context): Boolean = sp(c).getBoolean("sub", true)
    fun setSub(c: Context, v: Boolean) = sp(c).edit().putBoolean("sub", v).apply()

    fun interval(c: Context): Int = sp(c).getInt("interval", 5)
    fun setInterval(c: Context, v: Int) = sp(c).edit().putInt("interval", v).apply()

    fun widthDp(c: Context): Int = sp(c).getInt("w", 240)
    fun setWidthDp(c: Context, v: Int) = sp(c).edit().putInt("w", v).apply()

    fun heightDp(c: Context): Int = sp(c).getInt("h", -1)
    fun setHeightDp(c: Context, v: Int) = sp(c).edit().putInt("h", v).apply()

    fun posX(c: Context): Int = sp(c).getInt("x", -1)
    fun posY(c: Context): Int = sp(c).getInt("y", -1)
    fun setPos(c: Context, x: Int, y: Int) = sp(c).edit().putInt("x", x).putInt("y", y).apply()

    fun auto(c: Context): Boolean = sp(c).getBoolean("auto", false)
    fun setAuto(c: Context, v: Boolean) = sp(c).edit().putBoolean("auto", v).apply()
}

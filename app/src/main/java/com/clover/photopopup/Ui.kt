package com.clover.photopopup

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.LinearLayout
import android.widget.TextView

object Ui {
    const val OR = 0xFFF29216.toInt()
    const val BAR = 0xFF3B2A14.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()

    /** 다크 모드이면 true. 화면(액티비티)이 만들어질 때마다 맞춰 준다. */
    var dark = false

    val BR: Int get() = if (dark) 0xFFF1E9DC.toInt() else 0xFF3B2A14.toInt()
    val GR: Int get() = if (dark) 0xFFA39A8D.toInt() else 0xFF968C80.toInt()
    val CREAM: Int get() = if (dark) 0xFF3A2C16.toInt() else 0xFFFFF3DC.toInt()
    val LINE: Int get() = if (dark) 0xFF34302A.toInt() else 0xFFF0E8DA.toInt()
    val PAGE: Int get() = if (dark) 0xFF121212.toInt() else 0xFFFFFFFF.toInt()
    val CARD: Int get() = if (dark) 0xFF1F1D1A.toInt() else 0xFFFFFFFF.toInt()
    val SOFT: Int get() = if (dark) 0xFF2A2724.toInt() else 0xFFF6F0E6.toInt()
    val FIELD: Int get() = if (dark) 0xFF1B1A18.toInt() else 0xFFFFFAF0.toInt()
    val THUMB: Int get() = if (dark) 0xFF2A2724.toInt() else 0xFFF3ECDD.toInt()

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    /** 상태 표시줄·내비게이션 바 색을 현재 모드에 맞춘다. forceBlack 이면 검정. */
    @Suppress("DEPRECATION")
    fun window(a: Activity, forceBlack: Boolean = false) {
        val c = if (forceBlack) Color.BLACK else PAGE
        a.window.statusBarColor = c
        a.window.navigationBarColor = c
        var flags = 0
        if (!dark) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        a.window.decorView.systemUiVisibility = flags
    }

    fun bg(c: Context, color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(c, radiusDp).toFloat()
        if (strokeDp > 0) g.setStroke(dp(c, strokeDp), strokeColor)
        return g
    }

    fun topRounded(c: Context, color: Int, radiusDp: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        val r = dp(c, radiusDp).toFloat()
        g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        return g
    }

    fun text(
        c: Context, s: String, sizeSp: Float, color: Int, bold: Boolean = false
    ): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sizeSp
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        return t
    }

    fun button(c: Context, s: String, fill: Int, fg: Int, sizeSp: Float = 14f): TextView {
        val t = text(c, s, sizeSp, fg, true)
        t.gravity = Gravity.CENTER
        t.background = bg(c, fill, 22)
        t.isClickable = true
        return t
    }

    fun clipRound(v: View, radiusDp: Int) {
        val r = dp(v.context, radiusDp).toFloat()
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        v.clipToOutline = true
    }

    fun lp(w: Int, h: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h)
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    val TRANSPARENT = Color.TRANSPARENT
}

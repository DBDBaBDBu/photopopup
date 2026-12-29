package com.clover.photopopup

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
    const val BR = 0xFF3B2A14.toInt()
    const val GR = 0xFF968C80.toInt()
    const val CREAM = 0xFFFFF3DC.toInt()
    const val LINE = 0xFFF0E8DA.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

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

package com.clover.photopopup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextUtils
import android.text.TextPaint

/** 접은 팝업: 앱 꽃 아이콘 + 아래에 폴더 이름 */
class FolderChip(ctx: Context, private val label: String) : android.view.View(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private val icon: Bitmap? = BitmapFactory.decodeResource(ctx.resources, R.drawable.app_icon)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tag = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clipRect = RectF()

    init {
        shadow.color = 0x55000000
        tag.color = 0xCC1A1A1A.toInt()
        txt.color = 0xFFFFFFFF.toInt()
        txt.textSize = 10f * density
        txt.textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val s = Math.min(w, 60f * density)
        val left = (w - s) / 2f
        val top = 2f * density
        rect.set(left, top, left + s, top + s)
        val r = s * 0.22f
        // 그림자
        clipRect.set(left, top + 2f * density, left + s, top + s + 2f * density)
        canvas.drawRoundRect(clipRect, r, r, shadow)
        val b = icon
        if (b != null) {
            val save = canvas.save()
            val path = android.graphics.Path()
            path.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
            canvas.clipPath(path)
            val src = android.graphics.Rect(0, 0, b.width, b.height)
            canvas.drawBitmap(b, src, rect, bmpPaint)
            canvas.restoreToCount(save)
        }
        // 폴더 이름표
        val name = TextUtils.ellipsize(label, txt, w - 6f * density, TextUtils.TruncateAt.END).toString()
        val tw = txt.measureText(name) + 10f * density
        val ty = top + s + 4f * density
        val th = 16f * density
        val tl = (w - tw) / 2f
        rect.set(tl, ty, tl + tw, ty + th)
        canvas.drawRoundRect(rect, th / 2f, th / 2f, tag)
        canvas.drawText(name, w / 2f, ty + th * 0.72f, txt)
    }
}

package com.clover.photopopup

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

class FolderChip(ctx: Context) : View(ctx) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white = Paint(Paint.ANTI_ALIAS_FLAG)
    private val green = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    init {
        fill.color = 0xF5212121.toInt()
        fill.style = Paint.Style.FILL
        line.color = 0xFFFFFFFF.toInt()
        line.style = Paint.Style.STROKE
        white.color = 0xFFFFFFFF.toInt()
        white.style = Paint.Style.FILL
        green.color = 0xFF66BB6A.toInt()
        green.style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        val u = Math.min(width, height) / 64f
        line.strokeWidth = 2.4f * u
        rect.set(4 * u, 12 * u, 28 * u, 26 * u)
        canvas.drawRoundRect(rect, 4 * u, 4 * u, fill)
        canvas.drawRoundRect(rect, 4 * u, 4 * u, line)
        rect.set(4 * u, 20 * u, 60 * u, 54 * u)
        canvas.drawRoundRect(rect, 6 * u, 6 * u, fill)
        canvas.drawRoundRect(rect, 6 * u, 6 * u, line)
        canvas.drawCircle(19.5f * u, 31.5f * u, 3.5f * u, green)
        path.reset()
        path.moveTo(10 * u, 50 * u)
        path.lineTo(26 * u, 36 * u)
        path.lineTo(36 * u, 45 * u)
        path.lineTo(44 * u, 38 * u)
        path.lineTo(54 * u, 50 * u)
        path.close()
        canvas.drawPath(path, white)
    }
}

package com.clover.photopopup

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

class IconButton(ctx: Context, var kind: Int, private val circleColor: Int) : View(ctx) {

    companion object {
        const val MENU = 0
        const val PREV = 1
        const val NEXT = 2
        const val PLAY = 3
        const val PAUSE = 4
        const val FOLD = 5
        const val CLOSE = 6
        const val GEAR = 7
        const val GRID = 8
    }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        bg.color = circleColor
        bg.style = Paint.Style.FILL
        line.color = 0xFFFFFFFF.toInt()
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
        line.strokeJoin = Paint.Join.ROUND
        solid.color = 0xFFFFFFFF.toInt()
        solid.style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = Math.min(width, height) / 2f
        canvas.drawCircle(cx, cy, r, bg)
        val u = r * 0.42f
        line.strokeWidth = Math.max(2f, r * 0.12f)
        path.reset()
        when (kind) {
            MENU -> {
                canvas.drawLine(cx - u, cy - u * 0.7f, cx + u, cy - u * 0.7f, line)
                canvas.drawLine(cx - u, cy, cx + u, cy, line)
                canvas.drawLine(cx - u, cy + u * 0.7f, cx + u, cy + u * 0.7f, line)
            }
            PREV -> {
                path.moveTo(cx + u * 0.4f, cy - u)
                path.lineTo(cx - u * 0.4f, cy)
                path.lineTo(cx + u * 0.4f, cy + u)
                canvas.drawPath(path, line)
            }
            NEXT -> {
                path.moveTo(cx - u * 0.4f, cy - u)
                path.lineTo(cx + u * 0.4f, cy)
                path.lineTo(cx - u * 0.4f, cy + u)
                canvas.drawPath(path, line)
            }
            PLAY -> {
                path.moveTo(cx - u * 0.6f, cy - u)
                path.lineTo(cx - u * 0.6f, cy + u)
                path.lineTo(cx + u, cy)
                path.close()
                canvas.drawPath(path, solid)
            }
            PAUSE -> {
                canvas.drawRect(cx - u * 0.8f, cy - u, cx - u * 0.2f, cy + u, solid)
                canvas.drawRect(cx + u * 0.2f, cy - u, cx + u * 0.8f, cy + u, solid)
            }
            FOLD -> {
                path.moveTo(cx - u * 0.9f, cy - u * 0.4f)
                path.lineTo(cx, cy + u * 0.5f)
                path.lineTo(cx + u * 0.9f, cy - u * 0.4f)
                canvas.drawPath(path, line)
            }
            GEAR -> {
                val rr = u * 0.95f
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val c = Math.cos(a).toFloat()
                    val sn = Math.sin(a).toFloat()
                    canvas.drawLine(cx + c * rr * 0.8f, cy + sn * rr * 0.8f, cx + c * rr * 1.25f, cy + sn * rr * 1.25f, line)
                }
                canvas.drawCircle(cx, cy, rr * 0.85f, line)
                canvas.drawCircle(cx, cy, rr * 0.3f, line)
            }
            GRID -> {
                val q = u * 0.42f
                for (gx in intArrayOf(-1, 1)) {
                    for (gy in intArrayOf(-1, 1)) {
                        val x = cx + gx * u * 0.55f
                        val y = cy + gy * u * 0.55f
                        canvas.drawRoundRect(x - q, y - q, x + q, y + q, q * 0.3f, q * 0.3f, line)
                    }
                }
            }
            CLOSE -> {
                canvas.drawLine(cx - u * 0.8f, cy - u * 0.8f, cx + u * 0.8f, cy + u * 0.8f, line)
                canvas.drawLine(cx + u * 0.8f, cy - u * 0.8f, cx - u * 0.8f, cy + u * 0.8f, line)
            }
        }
    }
}

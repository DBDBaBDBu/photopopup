package com.clover.photopopup

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** 폴더 카드 위의 작은 팝업 버튼. on=true 이면 주황 바탕에 흰 아이콘 */
class PopupBtn(ctx: Context, var on: Boolean) : View(ctx) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    init {
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
        line.strokeJoin = Paint.Join.ROUND
        fill.style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = Math.min(width, height) / 2f
        bg.color = if (on) Ui.OR else 0xE6FFFFFF.toInt()
        canvas.drawCircle(cx, cy, r, bg)
        val fg = if (on) 0xFFFFFFFF.toInt() else Ui.OR
        line.color = fg
        fill.color = fg
        line.strokeWidth = Math.max(2f, r * 0.12f)
        rect.set(cx - r * 0.52f, cy - r * 0.4f, cx + r * 0.52f, cy + r * 0.4f)
        canvas.drawRoundRect(rect, r * 0.12f, r * 0.12f, line)
        path.reset()
        path.moveTo(cx - r * 0.1f, cy - r * 0.16f)
        path.lineTo(cx - r * 0.1f, cy + r * 0.16f)
        path.lineTo(cx + r * 0.2f, cy)
        path.close()
        canvas.drawPath(path, fill)
    }
}

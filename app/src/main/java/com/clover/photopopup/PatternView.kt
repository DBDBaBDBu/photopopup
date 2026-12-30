package com.clover.photopopup

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/**
 * 점 9개(3×3) 패턴판. 점 번호는 왼쪽 위부터 1~9.
 * 손을 떼면 그린 번호 순서(예: "2458")를 onDone 으로 넘기고 잠깐 뒤 지운다.
 * 맞았는지 틀렸는지는 여기서 아무 표시도 하지 않는다.
 */
class PatternView(ctx: Context, private val onDone: (String) -> Unit) : View(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = ArrayList<Int>()
    private var fx = 0f
    private var fy = 0f
    private var drawing = false
    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    private val clearRun = Runnable {
        path.clear()
        invalidate()
    }

    init {
        dotPaint.style = Paint.Style.FILL
        ringPaint.style = Paint.Style.STROKE
        ringPaint.strokeWidth = 2f * density
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = 5f * density
        linePaint.strokeCap = Paint.Cap.ROUND
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = Math.min(w, h).toFloat()
        cell = side / 3f
        ox = (w - side) / 2f
        oy = (h - side) / 2f
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clearRun)
        super.onDetachedFromWindow()
    }

    private fun cx(i: Int): Float = ox + (i % 3 + 0.5f) * cell
    private fun cy(i: Int): Float = oy + (i / 3 + 0.5f) * cell

    private fun hit(x: Float, y: Float): Int {
        val r = cell * 0.34f
        for (i in 0 until 9) {
            val dx = x - cx(i)
            val dy = y - cy(i)
            if (dx * dx + dy * dy <= r * r) return i
        }
        return -1
    }

    private fun addDot(i: Int) {
        if (path.contains(i)) return
        if (path.isNotEmpty()) {
            val a = path[path.size - 1]
            val ar = a / 3
            val ac = a % 3
            val br = i / 3
            val bc = i % 3
            val through = (ar + br) % 2 == 0 && (ac + bc) % 2 == 0 &&
                    (Math.abs(ar - br) == 2 || Math.abs(ac - bc) == 2)
            if (through) {
                val mid = ((ar + br) / 2) * 3 + (ac + bc) / 2
                if (!path.contains(mid)) path.add(mid)
            }
        }
        path.add(i)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(clearRun)
                path.clear()
                drawing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                fx = e.x
                fy = e.y
                val h = hit(e.x, e.y)
                if (h >= 0) addDot(h)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                fx = e.x
                fy = e.y
                val h = hit(e.x, e.y)
                if (h >= 0) addDot(h)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drawing = false
                val sb = StringBuilder()
                for (d in path) sb.append(d + 1)
                invalidate()
                postDelayed(clearRun, 250L)
                if (e.actionMasked == MotionEvent.ACTION_UP && sb.isNotEmpty()) {
                    onDone(sb.toString())
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun onDraw(canvas: Canvas) {
        val on = Ui.OR
        val off = Ui.GR
        // 이어진 선
        linePaint.color = on
        linePaint.alpha = 190
        for (k in 1 until path.size) {
            val a = path[k - 1]
            val b = path[k]
            canvas.drawLine(cx(a), cy(a), cx(b), cy(b), linePaint)
        }
        if (drawing && path.isNotEmpty()) {
            val last = path[path.size - 1]
            canvas.drawLine(cx(last), cy(last), fx, fy, linePaint)
        }
        // 점
        for (i in 0 until 9) {
            val picked = path.contains(i)
            if (picked) {
                dotPaint.color = on
                canvas.drawCircle(cx(i), cy(i), 9f * density, dotPaint)
                ringPaint.color = on
                canvas.drawCircle(cx(i), cy(i), 22f * density, ringPaint)
            } else {
                dotPaint.color = off
                canvas.drawCircle(cx(i), cy(i), 7f * density, dotPaint)
            }
        }
    }
}

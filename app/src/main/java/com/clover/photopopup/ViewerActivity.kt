package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.util.concurrent.Executors

/** 사진 크게 보기: 확대·축소·이동, 두 번 탭, 좌우로 넘기기, 영상 재생, 상세·삭제 */
class ViewerActivity : Activity() {

    companion object {
        const val EXTRA_FOLDER = "folder"
        const val EXTRA_INDEX = "index"
    }

    private var folder = ""
    private var photos: MutableList<Photo> = ArrayList()
    private var idx = 0
    private var seq = 0

    private lateinit var stage: FrameLayout
    private lateinit var img: ImageView
    private lateinit var vid: VideoView
    private lateinit var msg: TextView
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var posTv: TextView

    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var barsOn = true

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private fun dp(v: Int) = Ui.dp(this, v)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        folder = intent.getStringExtra(EXTRA_FOLDER) ?: ""
        idx = intent.getIntExtra(EXTRA_INDEX, 0)
        if (folder.isEmpty() || !Store.exists(this, folder) ||
            (Store.isSecret(folder) && !Vault.unlocked)
        ) {
            finish()
            return
        }
        if (Store.isSecret(folder)) {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        photos = ArrayList(Store.photos(this, folder))
        if (photos.isEmpty()) {
            finish()
            return
        }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        stage = FrameLayout(this)
        img = ImageView(this)
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        stage.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        vid = VideoView(this)
        vid.visibility = View.GONE
        stage.addView(vid, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH, Gravity.CENTER))
        root.addView(stage, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        msg = Ui.text(this, "", 13f, Color.WHITE)
        msg.gravity = Gravity.CENTER
        msg.visibility = View.GONE
        root.addView(msg, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.setBackgroundColor(0x99000000.toInt())
        val back = Ui.text(this, "←", 24f, Color.WHITE, true)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { finish() }
        topBar.addView(back, LinearLayout.LayoutParams(dp(52), dp(52)))
        posTv = Ui.text(this, "", 14f, Color.WHITE, true)
        topBar.addView(posTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topBar, FrameLayout.LayoutParams(Ui.MATCH, dp(52), Gravity.TOP))

        bottomBar = LinearLayout(this)
        bottomBar.orientation = LinearLayout.HORIZONTAL
        bottomBar.gravity = Gravity.CENTER
        bottomBar.setBackgroundColor(0x99000000.toInt())
        bottomBar.setPadding(dp(14), dp(8), dp(14), dp(8))
        val det = Ui.button(this, "상세", 0x33FFFFFF, Color.WHITE, 14f)
        det.setOnClickListener { openDetail() }
        bottomBar.addView(det, LinearLayout.LayoutParams(0, dp(44), 1f))
        val del = Ui.button(this, "삭제", 0xFFE5484D.toInt(), Color.WHITE, 14f)
        del.setOnClickListener { confirmDelete() }
        val dl = LinearLayout.LayoutParams(0, dp(44), 1f)
        dl.leftMargin = dp(10)
        bottomBar.addView(del, dl)
        root.addView(bottomBar, FrameLayout.LayoutParams(Ui.MATCH, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setupTouch(root)
        setContentView(root)
        show(idx)
    }

    private fun setupTouch(root: View) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        val swipeMin = dp(70)
        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var moved = false
        var multi = false
        var lastTapAt = 0L
        var lastTapX = 0f
        var lastTapY = 0f
        val singleTap = Runnable { toggleBars() }
        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom * detector.scaleFactor).coerceIn(1f, 6f)
                applyZoom()
                return true
            }
        })
        root.setOnTouchListener { _, e ->
            sd.onTouchEvent(e)
            if (e.pointerCount > 1 || sd.isInProgress) multi = true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    downY = e.y
                    lastX = e.x
                    lastY = e.y
                    moved = false
                    multi = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!multi) {
                        if (!moved && (Math.abs(e.x - downX) > slop || Math.abs(e.y - downY) > slop)) moved = true
                        if (moved && zoom > 1.01f) {
                            panX += e.x - lastX
                            panY += e.y - lastY
                            applyZoom()
                        }
                    }
                    lastX = e.x
                    lastY = e.y
                }
                MotionEvent.ACTION_UP -> {
                    if (!multi) {
                        val dx = e.x - downX
                        val dy = e.y - downY
                        if (!moved) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapAt < 300 && Math.abs(e.x - lastTapX) < dp(40) && Math.abs(e.y - lastTapY) < dp(40)) {
                                ui.removeCallbacks(singleTap)
                                lastTapAt = 0L
                                doubleTap(e.x, e.y)
                            } else {
                                lastTapAt = now
                                lastTapX = e.x
                                lastTapY = e.y
                                ui.postDelayed(singleTap, 300)
                            }
                        } else if (zoom <= 1.01f && Math.abs(dx) > swipeMin && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                            if (dx < 0) show(idx + 1) else show(idx - 1)
                        }
                    }
                }
            }
            true
        }
    }

    private fun doubleTap(x: Float, y: Float) {
        if (zoom > 1.01f) {
            zoom = 1f
            panX = 0f
            panY = 0f
        } else {
            zoom = 2.5f
            val cx = stage.width / 2f
            val cy = stage.height / 2f
            panX = (cx - x) * (zoom - 1f)
            panY = (cy - y) * (zoom - 1f)
        }
        applyZoom()
    }

    private fun applyZoom() {
        val mx = stage.width * (zoom - 1f) / 2f
        val my = stage.height * (zoom - 1f) / 2f
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
        stage.scaleX = zoom
        stage.scaleY = zoom
        stage.translationX = panX
        stage.translationY = panY
    }

    private fun toggleBars() {
        barsOn = !barsOn
        val v = if (barsOn) View.VISIBLE else View.GONE
        topBar.visibility = v
        bottomBar.visibility = v
    }

    private fun show(i: Int) {
        val n = photos.size
        if (n == 0) {
            finish()
            return
        }
        idx = ((i % n) + n) % n
        zoom = 1f
        panX = 0f
        panY = 0f
        applyZoom()
        posTv.text = (idx + 1).toString() + " / " + n
        msg.visibility = View.GONE
        seq += 1
        val my = seq
        val p = photos[idx]
        if (p.isVideo) {
            img.setImageDrawable(null)
            img.visibility = View.GONE
            vid.visibility = View.VISIBLE
            vid.setOnPreparedListener { m -> m.isLooping = true }
            vid.setOnErrorListener { _, _, _ ->
                vid.visibility = View.GONE
                msg.text = "영상을 재생할 수 없어요"
                msg.visibility = View.VISIBLE
                true
            }
            try {
                vid.setVideoURI(Uri.fromFile(p.file))
                vid.start()
            } catch (e: Exception) {
                vid.visibility = View.GONE
                msg.text = "영상을 재생할 수 없어요"
                msg.visibility = View.VISIBLE
            }
            return
        }
        try {
            vid.stopPlayback()
        } catch (e: Exception) {
        }
        vid.visibility = View.GONE
        img.visibility = View.VISIBLE
        img.setImageDrawable(null)
        io.execute {
            val b = Loader.decode(p.file, 2400)
            ui.post {
                if (isFinishing || my != seq) return@post
                if (b != null) {
                    img.setImageBitmap(b)
                } else {
                    msg.text = "사진을 불러올 수 없어요"
                    msg.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun openDetail() {
        val p = photos[idx]
        val i = Intent(this, DetailActivity::class.java)
        i.putExtra(DetailActivity.EXTRA_PATH, p.file.absolutePath)
        startActivity(i)
    }

    private fun confirmDelete() {
        val p = photos[idx]
        AlertDialog.Builder(this)
            .setTitle("사진 삭제")
            .setMessage("이 사진을 삭제할까요?\n삭제하면 되돌릴 수 없어요.")
            .setPositiveButton("삭제") { _, _ ->
                Store.deletePhoto(p.file)
                OverlayService.refresh(this, folder)
                photos.removeAt(idx)
                Toast.makeText(this, "삭제했어요", Toast.LENGTH_SHORT).show()
                if (photos.isEmpty()) finish() else show(idx)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    override fun onPause() {
        try {
            vid.pause()
        } catch (e: Exception) {
        }
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        if (Store.isSecret(folder) && !Vault.unlocked) finish()
    }

    override fun onResume() {
        super.onResume()
        if (::vid.isInitialized && vid.visibility == View.VISIBLE) {
            try {
                vid.start()
            } catch (e: Exception) {
            }
        }
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        try {
            vid.stopPlayback()
        } catch (e: Exception) {
        }
        io.shutdownNow()
        super.onDestroy()
    }
}

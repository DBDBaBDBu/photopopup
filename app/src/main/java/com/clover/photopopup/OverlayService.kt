package com.clover.photopopup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

class OverlayService : Service() {

    companion object {
        const val ACTION_STOP = "com.clover.photopopup.STOP"
        private const val CHANNEL = "popup"
    }

    private lateinit var wm: WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val thumbIo = Executors.newFixedThreadPool(2)

    private var root: FrameLayout? = null
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var img: ImageView
    private lateinit var msg: TextView
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var centerPlay: IconButton

    private var photos: List<Photo> = emptyList()
    private var idx = 0
    private var auto = false
    private var ready = false
    private var destroyed = false
    private var loadSeq = 0

    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f

    private var folded = false
    private var chip: FolderChip? = null
    private lateinit var chipLp: WindowManager.LayoutParams
    private var chipX = -1
    private var chipY = -1

    private var settingsOpen = false
    private var settingsView: LinearLayout? = null
    private lateinit var setLp: WindowManager.LayoutParams
    private lateinit var secTv: TextView
    private lateinit var subTv: TextView

    private var listOpen = false
    private var listView: GridView? = null
    private lateinit var listLp: WindowManager.LayoutParams

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private val hideBar = Runnable {
        if (!panelOpen()) setBars(false)
    }

    private val autoTick = object : Runnable {
        override fun run() {
            if (auto && !destroyed && !folded) {
                show(idx + 1)
                scheduleAuto()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startFg()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        buildOverlay()
        ready = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ready) {
            stopSelf()
            return START_NOT_STICKY
        }
        loadPhotos()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        ui.removeCallbacksAndMessages(null)
        closeList()
        closeSettings()
        removeChip()
        val r = root
        if (r != null) {
            try {
                wm.removeView(r)
            } catch (e: Exception) {
            }
        }
        io.shutdownNow()
        thumbIo.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "사진 팝업", NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("사진 팝업 실행 중")
            .setContentText("누르면 설정 화면, 종료 버튼을 누르면 팝업이 닫힙니다")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "종료", stop)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun clampPos() {
        val dm = resources.displayMetrics
        lp.x = lp.x.coerceIn(0, Math.max(0, dm.widthPixels - lp.width))
        lp.y = lp.y.coerceIn(0, Math.max(0, dm.heightPixels - lp.height))
    }

    private fun savePos() {
        Prefs.setPos(this, lp.x, lp.y)
    }

    private fun buildOverlay() {
        val dm = resources.displayMetrics
        val w = dp(Prefs.widthDp(this).coerceIn(160, 420))
        val savedH = Prefs.heightDp(this)
        val h = if (savedH > 0) dp(savedH.coerceIn(90, 560)) else w * 9 / 16
        lp = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        val sx = Prefs.posX(this)
        val sy = Prefs.posY(this)
        lp.x = if (sx >= 0) sx else dp(16)
        lp.y = if (sy >= 0) sy else dp(120)
        clampPos()

        val r = FrameLayout(this)
        val bg = GradientDrawable()
        bg.setColor(Color.BLACK)
        bg.cornerRadius = dp(8).toFloat()
        r.background = bg
        r.outlineProvider = ViewOutlineProvider.BACKGROUND
        r.clipToOutline = true

        img = ImageView(this)
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        r.addView(img, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        msg = TextView(this)
        msg.setTextColor(Color.WHITE)
        msg.textSize = 13f
        msg.gravity = Gravity.CENTER
        msg.visibility = View.GONE
        r.addView(msg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        auto = Prefs.auto(this)

        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.setBackgroundColor(0x991A1A1A.toInt())
        topBar.visibility = View.GONE
        topBar.addView(iconCell(IconButton.GEAR) { toggleSettings() })
        topBar.addView(iconCell(IconButton.FOLD) { fold() })
        topBar.addView(iconCell(IconButton.CLOSE) { stopSelf() })
        val topLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
        topLp.gravity = Gravity.TOP
        r.addView(topBar, topLp)

        bottomBar = LinearLayout(this)
        bottomBar.orientation = LinearLayout.HORIZONTAL
        bottomBar.gravity = Gravity.CENTER_VERTICAL
        bottomBar.setBackgroundColor(0x991A1A1A.toInt())
        bottomBar.setPadding(0, 0, dp(22), 0)
        bottomBar.visibility = View.GONE
        bottomBar.addView(iconCell(IconButton.PREV) { show(idx - 1); scheduleAuto() })
        bottomBar.addView(iconCell(IconButton.GRID) { toggleList() })
        bottomBar.addView(iconCell(IconButton.NEXT) { show(idx + 1); scheduleAuto() })
        val botLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        botLp.gravity = Gravity.BOTTOM
        r.addView(bottomBar, botLp)

        centerPlay = IconButton(this, if (auto) IconButton.PAUSE else IconButton.PLAY, 0x59FFFFFF)
        centerPlay.isClickable = true
        centerPlay.visibility = View.GONE
        centerPlay.setOnClickListener {
            toggleAuto()
            armHide()
        }
        r.addView(centerPlay, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))

        val handle = Handle(this)
        val hLp = FrameLayout.LayoutParams(dp(24), dp(24))
        hLp.gravity = Gravity.BOTTOM or Gravity.END
        r.addView(handle, hLp)

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var multi = false
        var panning = false
        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom * detector.scaleFactor).coerceIn(1f, 5f)
                applyZoom()
                return true
            }
        })
        r.setOnTouchListener { _, e ->
            sd.onTouchEvent(e)
            if (e.pointerCount > 1 || sd.isInProgress) multi = true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    lastX = e.rawX
                    lastY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    multi = false
                    panning = zoom > 1.01f
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!multi) {
                        val dx = e.rawX - downX
                        val dy = e.rawY - downY
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) moved = true
                        if (moved) {
                            if (panning) {
                                panX += e.rawX - lastX
                                panY += e.rawY - lastY
                                applyZoom()
                            } else {
                                lp.x = startX + dx.toInt()
                                lp.y = startY + dy.toInt()
                                clampPos()
                                wm.updateViewLayout(r, lp)
                                placeList()
                            }
                        }
                    }
                    lastX = e.rawX
                    lastY = e.rawY
                }
                MotionEvent.ACTION_UP -> {
                    if (!multi) {
                        if (!moved) showBar() else if (!panning) savePos()
                    }
                }
            }
            true
        }

        var hx = 0f
        var hy = 0f
        var hw = 0
        var hh = 0
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    hx = e.rawX
                    hy = e.rawY
                    hw = lp.width
                    hh = lp.height
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.width = (hw + (e.rawX - hx)).toInt().coerceIn(dp(160), dp(420))
                    lp.height = (hh + (e.rawY - hy)).toInt().coerceIn(dp(90), dp(560))
                    clampPos()
                    wm.updateViewLayout(r, lp)
                    placeList()
                    applyZoom()
                }
                MotionEvent.ACTION_UP -> {
                    Prefs.setWidthDp(this, Math.round(lp.width / dm.density))
                    Prefs.setHeightDp(this, Math.round(lp.height / dm.density))
                    savePos()
                }
            }
            true
        }

        root = r
        wm.addView(r, lp)
    }

    private fun applyZoom() {
        val mx = img.width * (zoom - 1f) / 2f
        val my = img.height * (zoom - 1f) / 2f
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
        img.scaleX = zoom
        img.scaleY = zoom
        img.translationX = panX
        img.translationY = panY
    }

    private fun iconCell(kind: Int, onClick: () -> Unit): FrameLayout {
        val cell = FrameLayout(this)
        cell.isClickable = true
        cell.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        cell.addView(
            IconButton(this, kind, 0x2EFFFFFF),
            FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER)
        )
        cell.setOnClickListener {
            onClick()
            armHide()
        }
        return cell
    }

    private fun panelOpen(): Boolean = listOpen || settingsOpen

    private fun setBars(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        topBar.visibility = v
        bottomBar.visibility = v
        centerPlay.visibility = v
    }

    private fun fold() {
        if (folded) return
        folded = true
        closeList()
        closeSettings()
        ui.removeCallbacks(hideBar)
        ui.removeCallbacks(autoTick)
        setBars(false)
        savePos()
        val r = root
        if (r != null) {
            try {
                wm.removeView(r)
            } catch (e: Exception) {
            }
        }
        val dm = resources.displayMetrics
        val size = dp(64)
        val c = FolderChip(this)
        chipLp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        chipLp.gravity = Gravity.TOP or Gravity.START
        if (chipX < 0) {
            chipX = lp.x
            chipY = lp.y
        }
        chipLp.x = chipX.coerceIn(0, Math.max(0, dm.widthPixels - size))
        chipLp.y = chipY.coerceIn(0, Math.max(0, dm.heightPixels - size))

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var dx0 = 0f
        var dy0 = 0f
        var sx = 0
        var sy = 0
        var mv = false
        c.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dx0 = e.rawX
                    dy0 = e.rawY
                    sx = chipLp.x
                    sy = chipLp.y
                    mv = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - dx0
                    val dy = e.rawY - dy0
                    if (!mv && (Math.abs(dx) > slop || Math.abs(dy) > slop)) mv = true
                    if (mv) {
                        chipLp.x = (sx + dx.toInt()).coerceIn(0, Math.max(0, dm.widthPixels - size))
                        chipLp.y = (sy + dy.toInt()).coerceIn(0, Math.max(0, dm.heightPixels - size))
                        chipX = chipLp.x
                        chipY = chipLp.y
                        try {
                            wm.updateViewLayout(c, chipLp)
                        } catch (ex: Exception) {
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!mv) unfold()
                }
            }
            true
        }
        chip = c
        wm.addView(c, chipLp)
    }

    private fun removeChip() {
        val c = chip
        if (c != null) {
            try {
                wm.removeView(c)
            } catch (e: Exception) {
            }
        }
        chip = null
    }

    private fun unfold() {
        if (!folded || destroyed) return
        folded = false
        removeChip()
        val r = root
        if (r != null) {
            clampPos()
            try {
                wm.addView(r, lp)
            } catch (e: Exception) {
            }
        }
        scheduleAuto()
    }

    private fun showBar() {
        setBars(true)
        armHide()
    }

    private fun armHide() {
        ui.removeCallbacks(hideBar)
        if (!panelOpen()) ui.postDelayed(hideBar, 3000)
    }

    private fun toggleAuto() {
        auto = !auto
        Prefs.setAuto(this, auto)
        centerPlay.kind = if (auto) IconButton.PAUSE else IconButton.PLAY
        centerPlay.invalidate()
        scheduleAuto()
    }

    private fun scheduleAuto() {
        ui.removeCallbacks(autoTick)
        if (auto && !folded) {
            val sec = Prefs.interval(this).coerceIn(1, 300)
            ui.postDelayed(autoTick, sec * 1000L)
        }
    }

    private fun loadPhotos() {
        val t = Prefs.tree(this)
        if (t == null) {
            photos = emptyList()
            show(0)
            return
        }
        val withSub = Prefs.sub(this)
        io.execute {
            val list: List<Photo> = try {
                Photos.list(this, Uri.parse(t), withSub)
            } catch (e: Exception) {
                emptyList()
            }
            ui.post {
                if (!destroyed) {
                    photos = list
                    show(0)
                    scheduleAuto()
                }
            }
        }
    }

    private fun show(i: Int) {
        if (photos.isEmpty()) {
            img.setImageDrawable(null)
            msg.text = "사진이 없습니다"
            msg.visibility = View.VISIBLE
            return
        }
        val n = photos.size
        idx = ((i % n) + n) % n
        zoom = 1f
        panX = 0f
        panY = 0f
        applyZoom()
        msg.visibility = View.GONE
        loadSeq += 1
        val seq = loadSeq
        val p = photos[idx]
        io.execute {
            val bmp = Loader.decode(this, p.uri, 2400)
            ui.post {
                if (!destroyed && seq == loadSeq) {
                    if (bmp != null) {
                        img.setImageBitmap(bmp)
                    } else {
                        img.setImageDrawable(null)
                        msg.text = "사진을 불러올 수 없습니다"
                        msg.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    private fun toggleList() {
        if (listOpen) closeList() else openList()
    }

    private fun openList() {
        if (photos.isEmpty()) return
        closeSettings()
        listOpen = true
        ui.removeCallbacks(hideBar)

        val grid = GridView(this)
        grid.numColumns = 3
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.horizontalSpacing = dp(2)
        grid.verticalSpacing = dp(2)
        grid.setBackgroundColor(0xEE1A1A1A.toInt())
        grid.setPadding(dp(4), dp(4), dp(4), dp(4))
        grid.adapter = ThumbAdapter()
        grid.setSelection(idx)
        grid.setOnItemClickListener { _, _, pos, _ ->
            show(pos)
            scheduleAuto()
            closeList()
            armHide()
        }

        listLp = WindowManager.LayoutParams(
            Math.max(lp.width, dp(240)), dp(260),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        listLp.gravity = Gravity.TOP or Gravity.START
        listView = grid
        computeListPos()
        wm.addView(grid, listLp)
    }

    private fun computePanelPos(p: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        var y = lp.y + lp.height + dp(4)
        if (y + p.height > dm.heightPixels) y = lp.y - p.height - dp(4)
        p.y = Math.max(0, y)
        p.x = lp.x.coerceIn(0, Math.max(0, dm.widthPixels - p.width))
    }

    private fun computeListPos() {
        computePanelPos(listLp)
    }

    private fun placeList() {
        val sv = settingsView
        if (settingsOpen && sv != null) {
            computePanelPos(setLp)
            try {
                wm.updateViewLayout(sv, setLp)
            } catch (e: Exception) {
            }
        }
        val g = listView
        if (listOpen && g != null) {
            computeListPos()
            try {
                wm.updateViewLayout(g, listLp)
            } catch (e: Exception) {
            }
        }
    }

    private fun closeList() {
        val g = listView
        if (g != null) {
            try {
                wm.removeView(g)
            } catch (e: Exception) {
            }
        }
        listView = null
        listOpen = false
    }

    private fun settingRow(text: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 15f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER_VERTICAL
        t.setPadding(dp(12), 0, dp(12), 0)
        t.isClickable = true
        t.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun stepText(text: String, onClick: () -> Unit, onLong: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 20f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.isClickable = true
        t.layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT)
        t.setOnClickListener { onClick() }
        t.setOnLongClickListener {
            onLong()
            true
        }
        return t
    }

    private fun subText(): String = if (Prefs.sub(this)) "하위 폴더 포함  ✓" else "하위 폴더 포함  ☐"

    private fun changeInterval(delta: Int) {
        val v = (Prefs.interval(this) + delta).coerceIn(1, 300)
        Prefs.setInterval(this, v)
        secTv.text = v.toString() + "초"
        scheduleAuto()
    }

    private fun toggleSettings() {
        if (settingsOpen) closeSettings() else openSettings()
    }

    private fun openSettings() {
        closeList()
        settingsOpen = true
        ui.removeCallbacks(hideBar)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val cbg = GradientDrawable()
        cbg.setColor(0xF2202020.toInt())
        cbg.cornerRadius = dp(8).toFloat()
        col.background = cbg
        col.setPadding(0, dp(4), 0, dp(4))

        col.addView(settingRow("폴더 선택") { pickFolder() })

        subTv = settingRow(subText()) {
            Prefs.setSub(this, !Prefs.sub(this))
            subTv.text = subText()
            loadPhotos()
        }
        col.addView(subTv)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        val lab = TextView(this)
        lab.text = "넘기는 시간"
        lab.textSize = 15f
        lab.setTextColor(Color.WHITE)
        lab.setPadding(dp(12), 0, 0, 0)
        row.addView(lab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(stepText("－", { changeInterval(-1) }, { changeInterval(-10) }))
        secTv = TextView(this)
        secTv.text = Prefs.interval(this).coerceIn(1, 300).toString() + "초"
        secTv.textSize = 15f
        secTv.setTextColor(Color.WHITE)
        secTv.gravity = Gravity.CENTER
        row.addView(secTv, LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT))
        row.addView(stepText("＋", { changeInterval(1) }, { changeInterval(10) }))
        col.addView(row)

        col.addView(settingRow("사진 목록 보기") {
            closeSettings()
            openList()
        })
        col.addView(settingRow("닫기") {
            closeSettings()
            armHide()
        })

        setLp = WindowManager.LayoutParams(
            Math.max(lp.width, dp(240)), dp(240),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        setLp.gravity = Gravity.TOP or Gravity.START
        computePanelPos(setLp)
        settingsView = col
        wm.addView(col, setLp)
    }

    private fun closeSettings() {
        val v = settingsView
        if (v != null) {
            try {
                wm.removeView(v)
            } catch (e: Exception) {
            }
        }
        settingsView = null
        settingsOpen = false
    }

    private fun pickFolder() {
        closeSettings()
        val i = Intent(this, PickFolderActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(i)
        } catch (e: Exception) {
        }
        armHide()
    }

    private inner class ThumbAdapter : BaseAdapter() {
        private val cache = LruCache<Uri, Bitmap>(60)

        override fun getCount(): Int = photos.size
        override fun getItem(position: Int): Any = photos[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v: ImageView
            if (convertView is ImageView) {
                v = convertView
            } else {
                v = ImageView(this@OverlayService)
                v.scaleType = ImageView.ScaleType.CENTER_CROP
                v.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76))
            }
            if (position == idx) {
                v.setBackgroundColor(Color.WHITE)
                v.setPadding(dp(2), dp(2), dp(2), dp(2))
            } else {
                v.setBackgroundColor(0xFF333333.toInt())
                v.setPadding(0, 0, 0, 0)
            }
            val p = photos[position]
            v.tag = p.uri
            val c = cache.get(p.uri)
            if (c != null) {
                v.setImageBitmap(c)
            } else {
                v.setImageDrawable(null)
                thumbIo.execute {
                    val b = Loader.decode(this@OverlayService, p.uri, 160)
                    if (b != null) {
                        cache.put(p.uri, b)
                        ui.post {
                            if (!destroyed && v.tag == p.uri) v.setImageBitmap(b)
                        }
                    }
                }
            }
            return v
        }
    }

    private class Handle(ctx: Context) : View(ctx) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            fill.color = 0xDDFFFFFF.toInt()
            line.color = 0xAA000000.toInt()
            line.style = Paint.Style.STROKE
            line.strokeWidth = 2f
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            path.reset()
            path.moveTo(w, 0f)
            path.lineTo(w, h)
            path.lineTo(0f, h)
            path.close()
            canvas.drawPath(path, fill)
            canvas.drawPath(path, line)
        }
    }
}

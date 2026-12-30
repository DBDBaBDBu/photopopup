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
import android.widget.VideoView
import android.media.MediaPlayer
import android.net.Uri
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class OverlayService : Service() {

    companion object {
        const val ACTION_OPEN = "com.clover.photopopup.OPEN"
        const val ACTION_CLOSE = "com.clover.photopopup.CLOSE"
        const val ACTION_CLOSE_ALL = "com.clover.photopopup.CLOSE_ALL"
        const val ACTION_REFRESH = "com.clover.photopopup.REFRESH"
        const val ACTION_SWITCH = "com.clover.photopopup.SWITCH"
        const val EXTRA_FOLDER = "folder"
        const val EXTRA_INDEX = "index"
        const val EXTRA_TO = "to"
        const val MAX_POPUPS = 3
        private const val CHANNEL = "popup"

        /** 지금 떠 있는 팝업의 폴더 이름들 (메인 스레드에서만 사용) */
        val running = LinkedHashSet<String>()
        var listener: (() -> Unit)? = null

        fun open(ctx: Context, folder: String, index: Int) {
            val i = Intent(ctx, OverlayService::class.java)
            i.action = ACTION_OPEN
            i.putExtra(EXTRA_FOLDER, folder)
            i.putExtra(EXTRA_INDEX, index)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun close(ctx: Context, folder: String) {
            if (!running.contains(folder)) return
            val i = Intent(ctx, OverlayService::class.java)
            i.action = ACTION_CLOSE
            i.putExtra(EXTRA_FOLDER, folder)
            ctx.startService(i)
        }

        fun closeAll(ctx: Context) {
            if (running.isEmpty()) return
            val i = Intent(ctx, OverlayService::class.java)
            i.action = ACTION_CLOSE_ALL
            ctx.startService(i)
        }

        fun refresh(ctx: Context, folder: String) {
            if (!running.contains(folder)) return
            val i = Intent(ctx, OverlayService::class.java)
            i.action = ACTION_REFRESH
            i.putExtra(EXTRA_FOLDER, folder)
            ctx.startService(i)
        }
    }

    private lateinit var wm: WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val thumbIo = Executors.newFixedThreadPool(2)
    private val popups = LinkedHashMap<String, Popup>()
    private var dead = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "포토팝", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val action = intent.action
        if (action == ACTION_OPEN) startFg()
        val folder = intent.getStringExtra(EXTRA_FOLDER) ?: ""
        when (action) {
            ACTION_OPEN -> openPopup(folder, intent.getIntExtra(EXTRA_INDEX, 0))
            ACTION_CLOSE -> closePopup(folder)
            ACTION_CLOSE_ALL -> {
                val names = ArrayList(popups.keys)
                for (n in names) closePopup(n)
            }
            ACTION_REFRESH -> popups[folder]?.reload()
            ACTION_SWITCH -> switchPopup(folder, intent.getStringExtra(EXTRA_TO) ?: "")
        }
        if (popups.isEmpty()) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        dead = true
        ui.removeCallbacksAndMessages(null)
        val all = ArrayList(popups.values)
        for (p in all) p.destroy()
        popups.clear()
        running.clear()
        listener?.invoke()
        io.shutdownNow()
        thumbIo.shutdownNow()
        super.onDestroy()
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    private fun openPopup(folder: String, index: Int) {
        if (folder.isEmpty() || !Store.exists(this, folder)) return
        if (!Settings.canDrawOverlays(this)) {
            toast("다른 앱 위에 표시 권한이 필요해요")
            return
        }
        val ex = popups[folder]
        if (ex != null) {
            ex.reopen(index)
            return
        }
        if (popups.size >= MAX_POPUPS) {
            toast("팝업은 " + MAX_POPUPS + "개까지 열 수 있어요")
            return
        }
        val p = Popup(folder)
        popups[folder] = p
        running.add(folder)
        p.start(index, popups.size - 1)
        updateNotif()
        listener?.invoke()
    }

    private fun closePopup(folder: String) {
        val p = popups.remove(folder) ?: return
        p.destroy()
        running.remove(folder)
        updateNotif()
        listener?.invoke()
        if (popups.isEmpty()) stopSelf()
    }

    private fun switchPopup(from: String, to: String) {
        if (to.isEmpty() || from == to || !Store.exists(this, to)) return
        if (popups.containsKey(to)) {
            toast("이미 열려 있는 폴더예요")
            return
        }
        Prefs.copyWindow(this, from, to)
        val wasAuto = Prefs.auto(this, from)
        Prefs.setAuto(this, to, wasAuto)
        val p = popups.remove(from) ?: return
        p.destroy()
        running.remove(from)
        val np = Popup(to)
        popups[to] = np
        running.add(to)
        np.start(0, popups.size - 1)
        updateNotif()
        listener?.invoke()
    }

    private fun buildNotif(): Notification {
        val n = Math.max(1, popups.size)
        val shown = ArrayList(popups.keys).filter { !Store.isSecret(it) }
        val names = if (shown.size < popups.size) "포토팝 " + popups.size + "개 실행 중"
        else shown.joinToString(", ")
        val closeAll = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_CLOSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("포토팝 " + n + "개 실행 중")
            .setContentText(if (names.isEmpty()) "포토팝" else names)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "모두 닫기", closeAll)
            .setOngoing(true)
            .build()
    }

    private fun startFg() {
        val n = buildNotif()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun updateNotif() {
        if (popups.isEmpty()) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(1, buildNotif())
    }

    // ------------------------------------------------------------------
    // 팝업 하나(폴더 하나)
    // ------------------------------------------------------------------
    private inner class Popup(val folder: String) {

        private val ctx: Context get() = this@OverlayService

        private var root: FrameLayout? = null
        private lateinit var lp: WindowManager.LayoutParams
        private lateinit var img: ImageView
        private lateinit var vid: VideoView
        private var mp: MediaPlayer? = null
        private lateinit var msg: TextView
        private lateinit var nameTag: TextView
        private lateinit var topBar: LinearLayout
        private lateinit var bottomBar: LinearLayout
        private lateinit var centerPlay: IconButton

        private var photos: List<Photo> = emptyList()
        private var idx = 0
        private var auto = false
        private var gone = false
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

        private var listOpen = false
        private var listView: GridView? = null
        private lateinit var listLp: WindowManager.LayoutParams
        private var thumbAdapter: ThumbAdapter? = null

        private val hideBar = Runnable {
            if (!panelOpen()) setBars(false)
        }

        private val autoTick = object : Runnable {
            override fun run() {
                if (auto && !gone && !folded) {
                    show(idx + 1)
                    scheduleAuto()
                }
            }
        }

        fun start(index: Int, slot: Int) {
            buildOverlay(slot)
            loadPhotos(index)
        }

        fun reopen(index: Int) {
            if (folded) unfold()
            if (photos.isEmpty()) {
                loadPhotos(index)
            } else {
                show(index)
                scheduleAuto()
            }
        }

        fun reload() {
            loadPhotos(idx)
        }

        fun destroy() {
            gone = true
            try {
                vid.stopPlayback()
            } catch (e: Exception) {
            }
            ui.removeCallbacks(hideBar)
            ui.removeCallbacks(autoTick)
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
            root = null
        }

        private fun clampPos() {
            val dm = resources.displayMetrics
            lp.x = lp.x.coerceIn(0, Math.max(0, dm.widthPixels - lp.width))
            lp.y = lp.y.coerceIn(0, Math.max(0, dm.heightPixels - lp.height))
        }

        private fun savePos() {
            Prefs.setPos(ctx, folder, lp.x, lp.y)
        }

        private fun buildOverlay(slot: Int) {
            val dm = resources.displayMetrics
            val w = dp(Prefs.widthDp(ctx, folder).coerceIn(160, 420))
            val savedH = Prefs.heightDp(ctx, folder)
            val h = if (savedH > 0) dp(savedH.coerceIn(90, 560)) else w * 9 / 16
            lp = WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or secureFlag(),
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            val sx = Prefs.posX(ctx, folder)
            val sy = Prefs.posY(ctx, folder)
            lp.x = if (sx >= 0) sx else dp(16) + slot * dp(28)
            lp.y = if (sy >= 0) sy else dp(120) + slot * dp(28)
            clampPos()

            val r = FrameLayout(ctx)
            val bg = GradientDrawable()
            bg.setColor(Color.BLACK)
            bg.cornerRadius = dp(8).toFloat()
            r.background = bg
            r.outlineProvider = ViewOutlineProvider.BACKGROUND
            r.clipToOutline = true

            img = ImageView(ctx)
            img.scaleType = ImageView.ScaleType.FIT_CENTER
            r.addView(img, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

            vid = VideoView(ctx)
            vid.visibility = View.GONE
            r.addView(vid, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))

            msg = TextView(ctx)
            msg.setTextColor(Color.WHITE)
            msg.textSize = 13f
            msg.gravity = Gravity.CENTER
            msg.visibility = View.GONE
            r.addView(msg, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

            auto = Prefs.auto(ctx, folder)

            topBar = LinearLayout(ctx)
            topBar.orientation = LinearLayout.HORIZONTAL
            topBar.gravity = Gravity.CENTER_VERTICAL
            topBar.setBackgroundColor(0x991A1A1A.toInt())
            topBar.visibility = View.GONE
            topBar.addView(iconCell(IconButton.GEAR) { toggleSettings() })
            topBar.addView(iconCell(IconButton.FOLD) { fold() })
            topBar.addView(iconCell(IconButton.CLOSE) { closePopup(folder) })
            val topLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
            topLp.gravity = Gravity.TOP
            r.addView(topBar, topLp)

            nameTag = TextView(ctx)
            nameTag.text = if (Store.isSecret(folder)) "비밀" else folder
            nameTag.textSize = 11f
            nameTag.setTextColor(Color.WHITE)
            nameTag.setPadding(dp(8), dp(2), dp(8), dp(2))
            nameTag.maxLines = 1
            nameTag.ellipsize = android.text.TextUtils.TruncateAt.END
            val tagBg = GradientDrawable()
            tagBg.setColor(0xB3000000.toInt())
            tagBg.cornerRadius = dp(10).toFloat()
            nameTag.background = tagBg
            nameTag.visibility = View.GONE
            val tagLp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            tagLp.gravity = Gravity.TOP or Gravity.START
            tagLp.topMargin = dp(44)
            tagLp.leftMargin = dp(8)
            r.addView(nameTag, tagLp)

            bottomBar = LinearLayout(ctx)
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

            centerPlay = IconButton(ctx, if (auto) IconButton.PAUSE else IconButton.PLAY, 0x59FFFFFF)
            centerPlay.isClickable = true
            centerPlay.visibility = View.GONE
            centerPlay.setOnClickListener {
                toggleAuto()
                armHide()
            }
            r.addView(centerPlay, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))

            val handle = Handle(ctx)
            val hLp = FrameLayout.LayoutParams(dp(24), dp(24))
            hLp.gravity = Gravity.BOTTOM or Gravity.END
            r.addView(handle, hLp)

            val slop = ViewConfiguration.get(ctx).scaledTouchSlop
            var downX = 0f
            var downY = 0f
            var lastX = 0f
            var lastY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            var multi = false
            var panning = false
            val sd = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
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
                                    placePanels()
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
                        placePanels()
                        applyZoom()
                    }
                    MotionEvent.ACTION_UP -> {
                        Prefs.setWidthDp(ctx, folder, Math.round(lp.width / dm.density))
                        Prefs.setHeightDp(ctx, folder, Math.round(lp.height / dm.density))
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
            vid.scaleX = zoom
            vid.scaleY = zoom
            vid.translationX = panX
            vid.translationY = panY
        }

        private fun iconCell(kind: Int, onClick: () -> Unit): FrameLayout {
            val cell = FrameLayout(ctx)
            cell.isClickable = true
            cell.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            cell.addView(
                IconButton(ctx, kind, 0x2EFFFFFF),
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
            nameTag.visibility = v
        }

        private fun fold() {
            if (folded) return
            folded = true
            closeList()
            closeSettings()
            ui.removeCallbacks(hideBar)
            ui.removeCallbacks(autoTick)
            stopVideo()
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
            val cw = dp(72)
            val ch = dp(86)
            val c = FolderChip(ctx, if (Store.isSecret(folder)) "비밀" else folder)
            chipLp = WindowManager.LayoutParams(
                cw, ch,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or secureFlag(),
                PixelFormat.TRANSLUCENT
            )
            chipLp.gravity = Gravity.TOP or Gravity.START
            if (chipX < 0) {
                val sx = Prefs.chipX(ctx, folder)
                val sy = Prefs.chipY(ctx, folder)
                chipX = if (sx >= 0) sx else lp.x
                chipY = if (sy >= 0) sy else lp.y
            }
            chipLp.x = chipX.coerceIn(0, Math.max(0, dm.widthPixels - cw))
            chipLp.y = chipY.coerceIn(0, Math.max(0, dm.heightPixels - ch))

            val slop = ViewConfiguration.get(ctx).scaledTouchSlop
            var dx0 = 0f
            var dy0 = 0f
            var sx0 = 0
            var sy0 = 0
            var mv = false
            c.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dx0 = e.rawX
                        dy0 = e.rawY
                        sx0 = chipLp.x
                        sy0 = chipLp.y
                        mv = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - dx0
                        val dy = e.rawY - dy0
                        if (!mv && (Math.abs(dx) > slop || Math.abs(dy) > slop)) mv = true
                        if (mv) {
                            chipLp.x = (sx0 + dx.toInt()).coerceIn(0, Math.max(0, dm.widthPixels - cw))
                            chipLp.y = (sy0 + dy.toInt()).coerceIn(0, Math.max(0, dm.heightPixels - ch))
                            chipX = chipLp.x
                            chipY = chipLp.y
                            try {
                                wm.updateViewLayout(c, chipLp)
                            } catch (ex: Exception) {
                            }
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (mv) {
                            Prefs.setChipPos(ctx, folder, chipLp.x, chipLp.y)
                        } else {
                            unfold()
                        }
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
            if (!folded || gone) return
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
            if (photos.isNotEmpty() && photos[idx.coerceIn(0, photos.size - 1)].isVideo) show(idx)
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
            Prefs.setAuto(ctx, folder, auto)
            centerPlay.kind = if (auto) IconButton.PAUSE else IconButton.PLAY
            centerPlay.invalidate()
            scheduleAuto()
        }

        private fun scheduleAuto() {
            ui.removeCallbacks(autoTick)
            mp?.isLooping = !auto
            val curVideo = photos.isNotEmpty() && photos[idx.coerceIn(0, photos.size - 1)].isVideo && vid.visibility == View.VISIBLE
            if (auto && !folded && !gone && !curVideo) {
                val sec = Prefs.interval(ctx).coerceIn(1, 300)
                ui.postDelayed(autoTick, sec * 1000L)
            }
        }

        private fun loadPhotos(startIdx: Int) {
            io.execute {
                val list: List<Photo> = try {
                    Store.photos(ctx, folder)
                } catch (e: Exception) {
                    emptyList()
                }
                ui.post {
                    if (!gone) {
                        photos = list
                        thumbAdapter?.notifyDataSetChanged()
                        show(startIdx)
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
            if (p.isVideo) {
                playVideo(p)
                return
            }
            stopVideo()
            img.visibility = View.VISIBLE
            io.execute {
                val bmp = Loader.decode(p.file, 2400)
                ui.post {
                    if (!gone && seq == loadSeq) {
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

        private fun stopVideo() {
            mp = null
            try {
                vid.stopPlayback()
            } catch (e: Exception) {
            }
            vid.visibility = View.GONE
        }

        private fun playVideo(p: Photo) {
            img.setImageDrawable(null)
            img.visibility = View.GONE
            vid.visibility = View.VISIBLE
            ui.removeCallbacks(autoTick)
            vid.setOnPreparedListener { m ->
                mp = m
                m.setVolume(0f, 0f)
                m.isLooping = !auto
            }
            vid.setOnCompletionListener {
                if (auto && !gone && !folded) {
                    show(idx + 1)
                    scheduleAuto()
                } else if (!gone && !folded) {
                    try {
                        vid.start()
                    } catch (e: Exception) {
                    }
                }
            }
            vid.setOnErrorListener { _, _, _ ->
                stopVideo()
                msg.text = "영상을 재생할 수 없습니다"
                msg.visibility = View.VISIBLE
                if (auto && !gone && !folded) {
                    val sec = Prefs.interval(ctx).coerceIn(1, 300)
                    ui.postDelayed(autoTick, sec * 1000L)
                }
                true
            }
            try {
                vid.setVideoURI(Uri.fromFile(p.file))
                vid.start()
            } catch (e: Exception) {
                stopVideo()
                msg.text = "영상을 재생할 수 없습니다"
                msg.visibility = View.VISIBLE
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

            val grid = GridView(ctx)
            grid.numColumns = 3
            grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
            grid.horizontalSpacing = dp(2)
            grid.verticalSpacing = dp(2)
            grid.setBackgroundColor(0xEE1A1A1A.toInt())
            grid.setPadding(dp(4), dp(4), dp(4), dp(4))
            val ad = ThumbAdapter()
            thumbAdapter = ad
            grid.adapter = ad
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
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or secureFlag(),
                PixelFormat.TRANSLUCENT
            )
            listLp.gravity = Gravity.TOP or Gravity.START
            listView = grid
            computePanelPos(listLp)
            wm.addView(grid, listLp)
        }

        private fun computePanelPos(p: WindowManager.LayoutParams) {
            val dm = resources.displayMetrics
            var y = lp.y + lp.height + dp(4)
            if (y + p.height > dm.heightPixels) y = lp.y - p.height - dp(4)
            p.y = Math.max(0, y)
            p.x = lp.x.coerceIn(0, Math.max(0, dm.widthPixels - p.width))
        }

        private fun placePanels() {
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
                computePanelPos(listLp)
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
            thumbAdapter = null
            listOpen = false
        }

        private fun settingRow(text: String, onClick: () -> Unit): TextView {
            val t = TextView(ctx)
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
            val t = TextView(ctx)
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

        private fun changeInterval(delta: Int) {
            val v = (Prefs.interval(ctx) + delta).coerceIn(1, 300)
            Prefs.setInterval(ctx, v)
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

            val col = LinearLayout(ctx)
            col.orientation = LinearLayout.VERTICAL
            val cbg = GradientDrawable()
            cbg.setColor(0xF2202020.toInt())
            cbg.cornerRadius = dp(8).toFloat()
            col.background = cbg
            col.setPadding(0, dp(4), 0, dp(4))

            col.addView(settingRow("폴더 바꾸기") { changeFolder() })

            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
            val lab = TextView(ctx)
            lab.text = "넘기는 시간"
            lab.textSize = 15f
            lab.setTextColor(Color.WHITE)
            lab.setPadding(dp(12), 0, 0, 0)
            row.addView(lab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(stepText("－", { changeInterval(-1) }, { changeInterval(-10) }))
            secTv = TextView(ctx)
            secTv.text = Prefs.interval(ctx).coerceIn(1, 300).toString() + "초"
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
            col.addView(settingRow("사진 상세보기") { openDetail() })
            col.addView(settingRow("앱 열기") { openApp() })
            col.addView(settingRow("닫기") {
                closeSettings()
                armHide()
            })

            setLp = WindowManager.LayoutParams(
                Math.max(lp.width, dp(240)), dp(284),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or secureFlag(),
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

        private fun changeFolder() {
            closeSettings()
            val others = Store.folders(ctx).filter { it != folder && !running.contains(it) }
            if (others.isEmpty()) {
                toast("바꿀 수 있는 폴더가 없어요")
                armHide()
                return
            }
            val i = Intent(ctx, PickFolderActivity::class.java)
            i.putExtra(EXTRA_FOLDER, folder)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(i)
            } catch (e: Exception) {
            }
            armHide()
        }

        /** 비밀 폴더의 팝업 창은 화면 캡처를 막는다. */
        private fun secureFlag(): Int =
            if (Store.isSecret(folder)) WindowManager.LayoutParams.FLAG_SECURE else 0

        private fun openDetail() {
            closeSettings()
            if (photos.isEmpty()) {
                toast("사진이 없어요")
                armHide()
                return
            }
            if (Store.isSecret(folder) && !Vault.unlocked) {
                toast("상세는 잠금을 풀었을 때만 볼 수 있어요")
                armHide()
                return
            }
            val i = Intent(ctx, DetailActivity::class.java)
            i.putExtra(DetailActivity.EXTRA_PATH, photos[idx].file.absolutePath)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(i)
            } catch (e: Exception) {
            }
            armHide()
        }

        private fun openApp() {
            closeSettings()
            val i = Intent(ctx, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(i)
            } catch (e: Exception) {
            }
            armHide()
        }

        private inner class ThumbAdapter : BaseAdapter() {
            private val cache = LruCache<String, Bitmap>(60)

            override fun getCount(): Int = photos.size
            override fun getItem(position: Int): Any = photos[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val v: ImageView
                if (convertView is ImageView) {
                    v = convertView
                } else {
                    v = ImageView(ctx)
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
                v.tag = p.key
                val c = cache.get(p.key)
                if (c != null) {
                    v.setImageBitmap(c)
                } else {
                    v.setImageDrawable(null)
                    thumbIo.execute {
                        val b = Loader.decode(p.file, 160)
                        if (b != null) {
                            cache.put(p.key, b)
                            ui.post {
                                if (!gone && v.tag == p.key) v.setImageBitmap(b)
                            }
                        }
                    }
                }
                return v
            }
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

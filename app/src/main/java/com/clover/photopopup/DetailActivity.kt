package com.clover.photopopup

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 사진 상세보기: 저장 정보와 인스타 원본 링크(누르면 인스타로 이동) */
class DetailActivity : Activity() {

    companion object {
        const val EXTRA_PATH = "path"
    }

    private var secret = false

    override fun onStart() {
        super.onStart()
        if (secret && !Vault.unlocked) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH) ?: ""
        val file = File(path)
        if (!file.isFile) {
            finish()
            return
        }
        val link = Store.source(file)
        val isVid = Store.isVideo(file)
        secret = Store.inVault(this, file)
        if (secret && !Vault.unlocked) {
            finish()
            return
        }
        if (secret) {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        Ui.dark = if (secret) true else Prefs.dark(this)
        Ui.window(this, secret)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setBackgroundColor(if (secret) android.graphics.Color.BLACK else Ui.PAGE)
        col.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 14))

        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(Ui.THUMB)
        Ui.clipRound(iv, 12)
        if (isVid) {
            val fl = android.widget.FrameLayout(this)
            val vv = android.widget.VideoView(this)
            vv.setVideoURI(Uri.fromFile(file))
            vv.setOnPreparedListener { m ->
                m.isLooping = true
                m.setVolume(0f, 0f)
            }
            fl.addView(iv, android.widget.FrameLayout.LayoutParams(-1, -1))
            val pb = Ui.button(this, "▶ 재생", Ui.OR, Ui.WHITE, 13f)
            var playing = false
            pb.setOnClickListener {
                if (!playing) {
                    playing = true
                    iv.visibility = android.view.View.GONE
                    fl.addView(vv, android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                    vv.start()
                    pb.text = "■ 정지"
                } else if (vv.isPlaying) {
                    vv.pause()
                    pb.text = "▶ 재생"
                } else {
                    vv.start()
                    pb.text = "■ 정지"
                }
            }
            fl.addView(pb, android.widget.FrameLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 38), Gravity.BOTTOM or Gravity.END))
            col.addView(fl, Ui.lp(Ui.MATCH, Ui.dp(this, 280)))
        } else {
            col.addView(iv, Ui.lp(Ui.MATCH, Ui.dp(this, 280)))
        }
        Thread {
            val b = Loader.decode(file, 900)
            runOnUiThread {
                if (b != null && !isFinishing) iv.setImageBitmap(b)
            }
        }.start()

        var wpx = 0
        var hpx = 0
        if (isVid) {
            val mr = android.media.MediaMetadataRetriever()
            try {
                mr.setDataSource(path)
                wpx = (mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "0").toInt()
                hpx = (mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "0").toInt()
            } catch (e: Exception) {
            } finally {
                try {
                    mr.release()
                } catch (e: Exception) {
                }
            }
        } else {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeFile(path, o)
            wpx = o.outWidth
            hpx = o.outHeight
        }
        val date = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(file.lastModified()))
        val kb = Math.max(1L, file.length() / 1024)
        val sizeText = if (kb >= 1024) String.format(Locale.US, "%.1fMB", kb / 1024.0) else kb.toString() + "KB"
        val info = Ui.text(
            this,
            (if (isVid) "영상 · " else "") + date + " 저장 · " + sizeText + " · " + wpx + "×" + hpx,
            12f, Ui.GR
        )
        val infoLp = Ui.lp(Ui.WRAP, Ui.WRAP)
        infoLp.topMargin = Ui.dp(this, 10)
        col.addView(info, infoLp)

        val lab = Ui.text(this, "인스타 원본 게시물", 13f, Ui.BR, true)
        val labLp = Ui.lp(Ui.WRAP, Ui.WRAP)
        labLp.topMargin = Ui.dp(this, 16)
        col.addView(lab, labLp)

        if (link != null) {
            val tv = Ui.text(this, InstaFetcher.shortLink(link), 14f, Ui.OR, true)
            tv.paintFlags = tv.paintFlags or Paint.UNDERLINE_TEXT_FLAG
            tv.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6))
            tv.setOnClickListener { openLink(link) }
            col.addView(tv, Ui.lp(Ui.WRAP, Ui.WRAP))
            val hint = Ui.text(this, "누르면 인스타에서 이 글로 이동해요. 글이 지워졌다면 열리지 않을 수 있어요.", 11.5f, Ui.GR)
            col.addView(hint, Ui.lp(Ui.WRAP, Ui.WRAP))
        } else {
            val tv = Ui.text(this, "출처 링크가 없어요.", 13f, Ui.GR)
            tv.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6))
            col.addView(tv, Ui.lp(Ui.WRAP, Ui.WRAP))
        }

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        val rowLp = Ui.lp(Ui.MATCH, Ui.WRAP)
        rowLp.topMargin = Ui.dp(this, 16)
        val close = Ui.button(this, "닫기", Ui.SOFT, Ui.GR, 14f)
        close.setOnClickListener { finish() }
        row.addView(close, LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f))
        if (link != null) {
            val go = Ui.button(this, "인스타에서 열기", Ui.OR, Ui.WHITE, 14f)
            go.setOnClickListener { openLink(link) }
            val goLp = LinearLayout.LayoutParams(0, Ui.dp(this, 44), 2f)
            goLp.leftMargin = Ui.dp(this, 8)
            row.addView(go, goLp)
        }
        col.addView(row, rowLp)

        setContentView(col)
    }

    private fun openLink(link: String) {
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(link))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "링크를 열 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }
}

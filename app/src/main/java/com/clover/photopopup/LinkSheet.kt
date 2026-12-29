package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.concurrent.Executors

/** 링크를 찾았을 때 아래에서 올라오는 "받기" 창 */
class LinkSheet(
    private val act: Activity,
    private val link: String,
    private val onClosed: () -> Unit
) {
    private val dlg = Dialog(act)
    private val body = LinearLayout(act)
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var folder = ""
    private var state = 0
    private var closed = false

    private fun dp(v: Int) = Ui.dp(act, v)

    fun show() {
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        body.orientation = LinearLayout.VERTICAL
        body.background = Ui.topRounded(act, Ui.WHITE, 28)
        body.setPadding(dp(18), dp(10), dp(18), dp(18))
        dlg.setContentView(body)
        val w = dlg.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setGravity(Gravity.BOTTOM)
        }
        dlg.setOnCancelListener {
            if (state == 0) Prefs.setLastLink(act, link)
        }
        dlg.setOnDismissListener {
            closed = true
            io.shutdown()
            onClosed()
        }
        val last = Prefs.lastFolder(act)
        folder = if (last.isNotEmpty() && Store.exists(act, last)) last
        else (Store.folders(act).firstOrNull() ?: "")
        showChoose()
        dlg.show()
    }

    private fun dismiss() {
        try {
            dlg.dismiss()
        } catch (e: Exception) {
        }
    }

    private fun addHandle() {
        val h = View(act)
        h.background = Ui.bg(act, 0xFFE1D7C6.toInt(), 2)
        val lp = LinearLayout.LayoutParams(dp(40), dp(4))
        lp.gravity = Gravity.CENTER_HORIZONTAL
        lp.bottomMargin = dp(12)
        body.addView(h, lp)
    }

    private fun header(title: String, sub: String) {
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val iv = ImageView(act)
        iv.setImageResource(R.drawable.app_icon)
        iv.scaleType = ImageView.ScaleType.FIT_XY
        Ui.clipRound(iv, 10)
        row.addView(iv, LinearLayout.LayoutParams(dp(42), dp(42)))
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Ui.text(act, title, 16f, Ui.BR, true))
        col.addView(Ui.text(act, sub, 12f, Ui.GR))
        val cl = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        cl.leftMargin = dp(10)
        row.addView(col, cl)
        body.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP))
    }

    // ---------------- 1. 폴더 고르기 ----------------
    private fun showChoose() {
        state = 0
        dlg.setCancelable(true)
        body.removeAllViews()
        addHandle()
        header("인스타 링크를 찾았어요", "복사한 링크로 바로 받을게요")

        val box = Ui.text(act, InstaFetcher.shortLink(link), 12.5f, Ui.BR)
        box.setPadding(dp(12), dp(10), dp(12), dp(10))
        box.background = Ui.bg(act, 0xFFFFF7E8.toInt(), 12)
        box.maxLines = 1
        box.ellipsize = TextUtils.TruncateAt.END
        val bl = Ui.lp(Ui.MATCH, Ui.WRAP)
        bl.topMargin = dp(14)
        body.addView(box, bl)

        val lab = Ui.text(act, "어느 폴더에 저장할까요?", 13f, Ui.BR, true)
        val ll = Ui.lp(Ui.WRAP, Ui.WRAP)
        ll.topMargin = dp(16)
        body.addView(lab, ll)

        val flow = FlowLayout(act)
        flow.gap = dp(8)
        val fl = Ui.lp(Ui.MATCH, Ui.WRAP)
        fl.topMargin = dp(8)
        body.addView(flow, fl)
        fillChips(flow)

        val sw = LinearLayout(act)
        sw.orientation = LinearLayout.HORIZONTAL
        sw.gravity = Gravity.CENTER_VERTICAL
        val st = Ui.text(act, "받은 뒤 바로 팝업으로 보기", 13f, Ui.BR)
        sw.addView(st, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val s = Switch(act)
        s.isChecked = Prefs.popupAfter(act)
        s.thumbTintList = ColorStateList.valueOf(Ui.WHITE)
        s.trackTintList = ColorStateList.valueOf(if (s.isChecked) Ui.OR else 0xFFD8D0C4.toInt())
        s.setOnCheckedChangeListener { _, on ->
            Prefs.setPopupAfter(act, on)
            s.trackTintList = ColorStateList.valueOf(if (on) Ui.OR else 0xFFD8D0C4.toInt())
        }
        sw.addView(s)
        val swl = Ui.lp(Ui.MATCH, Ui.WRAP)
        swl.topMargin = dp(14)
        body.addView(sw, swl)

        val btns = LinearLayout(act)
        btns.orientation = LinearLayout.HORIZONTAL
        val later = Ui.button(act, "나중에", 0xFFF6F0E6.toInt(), Ui.GR, 15f)
        later.setOnClickListener {
            Prefs.setLastLink(act, link)
            dismiss()
        }
        btns.addView(later, LinearLayout.LayoutParams(0, dp(46), 1f))
        val go = Ui.button(act, "받기", Ui.OR, Ui.WHITE, 16f)
        go.setOnClickListener { startDownload() }
        val gl = LinearLayout.LayoutParams(0, dp(46), 2.2f)
        gl.leftMargin = dp(8)
        btns.addView(go, gl)
        val bl2 = Ui.lp(Ui.MATCH, Ui.WRAP)
        bl2.topMargin = dp(18)
        body.addView(btns, bl2)
    }

    private fun fillChips(flow: FlowLayout) {
        flow.removeAllViews()
        for (n in Store.folders(act)) {
            val sel = n == folder
            val t = Ui.text(act, n, 13f, if (sel) Ui.WHITE else Ui.OR, true)
            t.setPadding(dp(14), dp(7), dp(14), dp(7))
            t.background = Ui.bg(act, if (sel) Ui.OR else Ui.CREAM, 18)
            t.setOnClickListener {
                folder = n
                fillChips(flow)
            }
            flow.addView(t)
        }
        val plus = Ui.text(act, "+ 새 폴더", 13f, Ui.OR, true)
        plus.setPadding(dp(14), dp(7), dp(14), dp(7))
        plus.background = Ui.bg(act, Ui.WHITE, 18, Ui.OR, 1)
        plus.setOnClickListener { newFolder(flow) }
        flow.addView(plus)
    }

    private fun newFolder(flow: FlowLayout) {
        val et = EditText(act)
        et.hint = "폴더 이름"
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setSingleLine(true)
        AlertDialog.Builder(act)
            .setTitle("새 폴더 만들기")
            .setView(et)
            .setPositiveButton("만들기") { _, _ ->
                val n = Store.create(act, et.text.toString())
                if (n == null) {
                    Toast.makeText(act, "폴더 이름을 확인해 주세요", Toast.LENGTH_SHORT).show()
                } else {
                    folder = n
                    fillChips(flow)
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // ---------------- 2. 받는 중 ----------------
    private fun startDownload() {
        if (folder.isEmpty()) return
        state = 1
        dlg.setCancelable(false)
        Prefs.setLastFolder(act, folder)
        Prefs.setLastLink(act, link)
        body.removeAllViews()
        addHandle()
        val title = Ui.text(act, folder + " 폴더에 저장 중…", 16f, Ui.BR, true)
        title.gravity = Gravity.CENTER
        body.addView(title, Ui.lp(Ui.MATCH, Ui.WRAP))
        val pb = ProgressBar(act)
        pb.isIndeterminate = true
        val pl = Ui.lp(dp(34), dp(34))
        pl.gravity = Gravity.CENTER_HORIZONTAL
        pl.topMargin = dp(18)
        body.addView(pb, pl)
        val status = Ui.text(act, "인스타에서 사진을 찾는 중", 12f, Ui.GR)
        status.gravity = Gravity.CENTER
        val sl = Ui.lp(Ui.MATCH, Ui.WRAP)
        sl.topMargin = dp(14)
        sl.bottomMargin = dp(10)
        body.addView(status, sl)
        val note = Ui.text(act, "자동으로 안 되면 다운로드 사이트가 열려요", 11f, 0xFFBEAE96.toInt())
        note.gravity = Gravity.CENTER
        body.addView(note, Ui.lp(Ui.MATCH, Ui.WRAP))

        val f = folder
        io.execute {
            val urls = InstaFetcher.fetchImageUrls(link)
            ui.post { if (!closed) status.text = if (urls.isEmpty()) "직접 받기가 막혀 있어요" else urls.size.toString() + "개를 찾았어요" }
            val saved = ArrayList<File>()
            val now = System.currentTimeMillis()
            for ((k, u) in urls.withIndex()) {
                val file = InstaFetcher.downloadTo(act, u, f)
                if (file != null) {
                    // 게시물의 첫 장이 가장 최근으로 보이도록 시각을 맞춘다
                    file.setLastModified(now - k * 1000L)
                    Store.setSource(file, link)
                    saved.add(file)
                }
                ui.post { if (!closed) status.text = (k + 1).toString() + " / " + urls.size + "개 저장 중" }
            }
            val thumbs = ArrayList<Bitmap>()
            for (file in saved) {
                if (thumbs.size >= 3) break
                val b = Loader.decode(file, 240)
                if (b != null) thumbs.add(b)
            }
            ui.post {
                if (closed) return@post
                if (saved.isEmpty()) fail() else done(saved.size, thumbs)
            }
        }
    }

    private fun fail() {
        Toast.makeText(act, "직접 받기가 막혀서 다운로드 사이트를 열게요", Toast.LENGTH_LONG).show()
        val i = Intent(act, SiteDownloadActivity::class.java)
        i.putExtra(SiteDownloadActivity.EXTRA_LINK, link)
        i.putExtra(SiteDownloadActivity.EXTRA_FOLDER, folder)
        act.startActivity(i)
        dismiss()
    }

    // ---------------- 3. 완료 ----------------
    private fun done(n: Int, thumbs: List<Bitmap>) {
        state = 2
        dlg.setCancelable(true)
        OverlayService.refresh(act, folder)
        val popupOn = Prefs.popupAfter(act)
        if (popupOn) Launch.openPopup(act, folder, 0)

        body.removeAllViews()
        addHandle()
        val ok = TextView(act)
        ok.text = "✓"
        ok.textSize = 24f
        ok.setTextColor(Ui.WHITE)
        ok.gravity = Gravity.CENTER
        ok.background = Ui.bg(act, Ui.OR, 24)
        val okLp = Ui.lp(dp(48), dp(48))
        okLp.gravity = Gravity.CENTER_HORIZONTAL
        body.addView(ok, okLp)
        val t = Ui.text(act, n.toString() + "개 저장했어요", 17f, Ui.BR, true)
        t.gravity = Gravity.CENTER
        val tl = Ui.lp(Ui.MATCH, Ui.WRAP)
        tl.topMargin = dp(10)
        body.addView(t, tl)
        val sub = Ui.text(act, folder + " 폴더 · 방금", 12f, Ui.GR)
        sub.gravity = Gravity.CENTER
        body.addView(sub, Ui.lp(Ui.MATCH, Ui.WRAP))

        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        for (b in thumbs) {
            val iv = ImageView(act)
            iv.setImageBitmap(b)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            Ui.clipRound(iv, 12)
            val lp = LinearLayout.LayoutParams(dp(96), dp(72))
            lp.leftMargin = dp(4)
            lp.rightMargin = dp(4)
            row.addView(iv, lp)
        }
        val rl = Ui.lp(Ui.MATCH, Ui.WRAP)
        rl.topMargin = dp(14)
        body.addView(row, rl)

        if (n == 1) {
            val more = Ui.text(act, "사진이 더 있는 글인가요?  사이트에서 전체 받기", 12f, Ui.OR, true)
            more.gravity = Gravity.CENTER
            more.setPadding(0, dp(12), 0, dp(4))
            more.setOnClickListener { fail2() }
            body.addView(more, Ui.lp(Ui.MATCH, Ui.WRAP))
        }

        val btns = LinearLayout(act)
        btns.orientation = LinearLayout.HORIZONTAL
        val open = Ui.button(act, "폴더 열기", Ui.CREAM, Ui.OR, 15f)
        open.setOnClickListener {
            val i = Intent(act, FolderActivity::class.java)
            i.putExtra(FolderActivity.EXTRA_FOLDER, folder)
            act.startActivity(i)
            dismiss()
        }
        btns.addView(open, LinearLayout.LayoutParams(0, dp(46), 1f))
        val second = if (popupOn) Ui.button(act, "완료", Ui.OR, Ui.WHITE, 15f)
        else Ui.button(act, "팝업으로 보기", Ui.OR, Ui.WHITE, 15f)
        second.setOnClickListener {
            if (!popupOn) Launch.openPopup(act, folder, 0)
            dismiss()
        }
        val sl = LinearLayout.LayoutParams(0, dp(46), 1f)
        sl.leftMargin = dp(8)
        btns.addView(second, sl)
        val bl = Ui.lp(Ui.MATCH, Ui.WRAP)
        bl.topMargin = dp(14)
        body.addView(btns, bl)
    }

    private fun fail2() {
        val i = Intent(act, SiteDownloadActivity::class.java)
        i.putExtra(SiteDownloadActivity.EXTRA_LINK, link)
        i.putExtra(SiteDownloadActivity.EXTRA_FOLDER, folder)
        act.startActivity(i)
        dismiss()
    }
}

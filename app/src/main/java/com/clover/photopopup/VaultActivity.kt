package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** 검정 비밀 갤러리: 비밀 폴더 목록. 잠금이 풀려 있을 때만 열린다. */
class VaultActivity : Activity() {

    private lateinit var box: LinearLayout
    private lateinit var subTv: TextView
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(2)
    private val covers = LruCache<String, Bitmap>(30)
    private var ready = false

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Vault.unlocked) {
            finish()
            return
        }
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        Ui.dark = true
        Ui.window(this, true)

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val back = Ui.text(this, "←", 24f, Ui.BR, true)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { finish() }
        top.addView(back, LinearLayout.LayoutParams(dp(52), dp(56)))
        val tc = LinearLayout(this)
        tc.orientation = LinearLayout.VERTICAL
        tc.addView(Ui.text(this, "비밀 갤러리", 18f, Ui.BR, true))
        subTv = Ui.text(this, "", 11.5f, Ui.GR)
        tc.addView(subTv)
        top.addView(tc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val nf = Ui.text(this, "+ 폴더 만들기", 12.5f, Ui.OR, true)
        nf.setPadding(dp(8), dp(8), dp(16), dp(8))
        nf.setOnClickListener { newFolderDialog() }
        top.addView(nf)
        col.addView(top, Ui.lp(Ui.MATCH, dp(56)))

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(4), dp(16), dp(60))
        sv.addView(box, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(sv, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        setContentView(root)
        ready = true
    }

    override fun onStart() {
        super.onStart()
        if (!Vault.unlocked) finish()
    }

    override fun onResume() {
        super.onResume()
        if (!ready) return
        if (!Vault.unlocked) {
            finish()
            return
        }
        Ui.dark = true
        OverlayService.listener = { refresh() }
        refresh()
    }

    override fun onPause() {
        OverlayService.listener = null
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        box.removeAllViews()
        val keys = Store.secretFolders(this)
        var total = 0
        val counts = HashMap<String, Int>()
        for (k in keys) {
            val c = Store.count(this, k)
            counts[k] = c
            total += c
        }
        subTv.text = "폴더 " + keys.size + "개 · 사진 " + total + "장"
        if (keys.isEmpty()) {
            val e = Ui.text(this, "비밀 폴더가 없어요\n오른쪽 위 + 폴더 만들기를 눌러 보세요", 13f, Ui.GR)
            e.gravity = Gravity.CENTER
            e.setPadding(0, dp(60), 0, dp(40))
            box.addView(e, Ui.lp(Ui.MATCH, Ui.WRAP))
            return
        }
        val cardW = (resources.displayMetrics.widthPixels - dp(32) - dp(10)) / 2
        var i = 0
        while (i < keys.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            val rl = Ui.lp(Ui.MATCH, Ui.WRAP)
            rl.topMargin = dp(10)
            for (k in 0 until 2) {
                if (i + k < keys.size) {
                    val key = keys[i + k]
                    val cl = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT)
                    if (k == 1) cl.leftMargin = dp(10)
                    row.addView(card(key, counts[key] ?: 0), cl)
                }
            }
            box.addView(row, rl)
            i += 2
        }
    }

    private fun card(key: String, count: Int): View {
        val on = OverlayService.running.contains(key)
        val f = FrameLayout(this)
        f.background = Ui.bg(this, 0xFF0E0E0E.toInt(), 18, 0xFF2E2E2E.toInt(), 1)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(8), dp(8), dp(8), dp(10))
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(0xFF1C1C1C.toInt())
        Ui.clipRound(iv, 12)
        col.addView(iv, Ui.lp(Ui.MATCH, dp(82)))
        val nt = Ui.text(this, Store.displayName(key), 13f, Ui.BR, true)
        nt.maxLines = 1
        nt.ellipsize = android.text.TextUtils.TruncateAt.END
        val ntl = Ui.lp(Ui.MATCH, Ui.WRAP)
        ntl.topMargin = dp(8)
        ntl.leftMargin = dp(4)
        col.addView(nt, ntl)
        val ctl = Ui.lp(Ui.WRAP, Ui.WRAP)
        ctl.leftMargin = dp(4)
        col.addView(Ui.text(this, count.toString() + "장", 10.5f, Ui.GR), ctl)
        f.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val pb = PopupBtn(this, on)
        val pbl = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END)
        pbl.topMargin = dp(15)
        pbl.rightMargin = dp(15)
        f.addView(pb, pbl)
        pb.setOnClickListener {
            if (OverlayService.running.contains(key)) OverlayService.close(this, key)
            else Launch.openPopup(this, key, 0)
        }
        if (on) {
            val ot = Ui.text(this, "팝업 열림", 10f, Ui.OR, true)
            val otl = FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END)
            otl.rightMargin = dp(12)
            otl.bottomMargin = dp(10)
            f.addView(ot, otl)
        }
        f.setOnClickListener {
            val i = Intent(this, FolderActivity::class.java)
            i.putExtra(FolderActivity.EXTRA_FOLDER, key)
            startActivity(i)
        }
        f.setOnLongClickListener {
            folderMenu(key)
            true
        }

        iv.tag = key
        io.execute {
            val first = Store.photos(this, key).firstOrNull()
            if (first != null) {
                var b = covers.get(first.key)
                if (b == null) {
                    b = Loader.decode(first.file, 360)
                    if (b != null) covers.put(first.key, b)
                }
                val bm = b
                ui.post { if (bm != null && iv.tag == key) iv.setImageBitmap(bm) }
            }
        }
        return f
    }

    private fun newFolderDialog() {
        val et = EditText(this)
        et.hint = "비밀 폴더 이름"
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("새 비밀 폴더")
            .setView(et)
            .setPositiveButton("만들기") { _, _ ->
                if (Store.createSecret(this, et.text.toString()) == null) {
                    Toast.makeText(this, "폴더 이름을 확인해 주세요", Toast.LENGTH_SHORT).show()
                }
                refresh()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun folderMenu(key: String) {
        AlertDialog.Builder(this)
            .setTitle(Store.displayName(key))
            .setItems(arrayOf("이름 바꾸기", "폴더 삭제")) { _, which ->
                if (which == 0) renameDialog(key) else deleteDialog(key)
            }
            .show()
    }

    private fun renameDialog(key: String) {
        val name = Store.displayName(key)
        val et = EditText(this)
        et.setText(name)
        et.setSelection(name.length)
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("폴더 이름 바꾸기")
            .setView(et)
            .setPositiveButton("바꾸기") { _, _ ->
                OverlayService.close(this, key)
                if (Store.rename(this, key, et.text.toString()) == null) {
                    Toast.makeText(this, "이름을 바꿀 수 없어요. 같은 이름이 있는지 확인해 주세요", Toast.LENGTH_LONG).show()
                }
                refresh()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun deleteDialog(key: String) {
        val n = Store.count(this, key)
        AlertDialog.Builder(this)
            .setTitle("폴더 삭제")
            .setMessage("'" + Store.displayName(key) + "' 폴더와 안의 사진 " + n + "장을 삭제할까요?\n삭제하면 되돌릴 수 없어요.")
            .setPositiveButton("삭제") { _, _ ->
                OverlayService.close(this, key)
                Store.delete(this, key)
                refresh()
            }
            .setNegativeButton("취소", null)
            .show()
    }
}

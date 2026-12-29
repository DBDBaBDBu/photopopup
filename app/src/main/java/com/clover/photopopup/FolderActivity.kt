package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** 폴더 안: 사진 모아 보기, 눌러서 크게 보기, 길게 눌러서 여러 장 선택(이동·삭제·상세보기) */
class FolderActivity : Activity() {

    companion object {
        const val EXTRA_FOLDER = "folder"
    }

    private var folder = ""
    private var photos: List<Photo> = emptyList()
    private val selected = LinkedHashSet<String>()
    private var selecting = false

    private lateinit var grid: GridView
    private lateinit var adapter: ThumbAdapter
    private lateinit var countTv: TextView
    private lateinit var popBtn: TextView
    private lateinit var emptyTv: TextView
    private lateinit var selBar: LinearLayout
    private lateinit var selTv: TextView
    private lateinit var detailBtn: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(2)
    private val cache = LruCache<String, Bitmap>(120)
    private var cell = 0

    private fun dp(v: Int) = Ui.dp(this, v)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        folder = intent.getStringExtra(EXTRA_FOLDER) ?: ""
        if (folder.isEmpty() || !Store.exists(this, folder)) {
            finish()
            return
        }
        window.statusBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val dm = resources.displayMetrics
        cell = (dm.widthPixels - dp(16) - dp(8)) / 3

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.WHITE)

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
        tc.addView(Ui.text(this, folder, 18f, Ui.BR, true))
        countTv = Ui.text(this, "", 11.5f, Ui.GR)
        tc.addView(countTv)
        top.addView(tc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        popBtn = Ui.button(this, "팝업", Ui.OR, Ui.WHITE, 13f)
        popBtn.setOnClickListener { togglePopup() }
        val pl = LinearLayout.LayoutParams(dp(84), dp(36))
        pl.rightMargin = dp(12)
        top.addView(popBtn, pl)
        col.addView(top, Ui.lp(Ui.MATCH, dp(56)))

        val body = FrameLayout(this)
        grid = GridView(this)
        grid.numColumns = 3
        grid.horizontalSpacing = dp(4)
        grid.verticalSpacing = dp(4)
        grid.setPadding(dp(8), dp(4), dp(8), dp(90))
        grid.clipToPadding = false
        grid.stretchMode = GridView.NO_STRETCH
        grid.columnWidth = cell
        adapter = ThumbAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, pos, _ -> onTap(pos) }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            onLong(pos)
            true
        }
        body.addView(grid, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        emptyTv = Ui.text(this, "사진이 없어요\n인스타 링크를 복사하고 앱을 열어 보세요", 13f, Ui.GR)
        emptyTv.gravity = Gravity.CENTER
        body.addView(emptyTv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        col.addView(body, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        selBar = LinearLayout(this)
        selBar.orientation = LinearLayout.HORIZONTAL
        selBar.gravity = Gravity.CENTER_VERTICAL
        selBar.background = Ui.bg(this, Ui.BR, 26)
        selBar.setPadding(dp(18), 0, dp(10), 0)
        selTv = Ui.text(this, "", 13f, Ui.WHITE, true)
        selBar.addView(selTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        detailBtn = barBtn("상세") { openDetail() }
        selBar.addView(barBtn("전체") { selectAll() })
        selBar.addView(detailBtn)
        selBar.addView(barBtn("이동") { moveSelected() })
        selBar.addView(barBtn("삭제") { deleteSelected() })
        selBar.addView(barBtn("취소") { exitSelect() })
        selBar.visibility = View.GONE
        val sbl = FrameLayout.LayoutParams(Ui.MATCH, dp(52), Gravity.BOTTOM)
        sbl.leftMargin = dp(14)
        sbl.rightMargin = dp(14)
        sbl.bottomMargin = dp(18)
        root.addView(selBar, sbl)

        setContentView(root)
    }

    private fun barBtn(label: String, onClick: () -> Unit): TextView {
        val t = Ui.text(this, label, 13f, Ui.WHITE, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(12), 0, dp(12), 0)
        t.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        t.setOnClickListener { onClick() }
        return t
    }

    override fun onResume() {
        super.onResume()
        if (!::grid.isInitialized) return
        OverlayService.listener = { updatePopBtn() }
        reload()
    }

    override fun onPause() {
        OverlayService.listener = null
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (selecting) exitSelect() else super.onBackPressed()
    }

    private fun reload() {
        photos = Store.photos(this, folder)
        val keep = LinkedHashSet<String>()
        for (p in photos) if (selected.contains(p.key)) keep.add(p.key)
        selected.clear()
        selected.addAll(keep)
        if (selected.isEmpty()) selecting = false
        countTv.text = "사진 " + photos.size + "장"
        emptyTv.visibility = if (photos.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
        updatePopBtn()
        updateSelBar()
    }

    private fun updatePopBtn() {
        val on = OverlayService.running.contains(folder)
        popBtn.text = if (on) "팝업 닫기" else "팝업"
        popBtn.background = if (on) Ui.bg(this, Ui.CREAM, 22, Ui.OR, 1) else Ui.bg(this, Ui.OR, 22)
        popBtn.setTextColor(if (on) Ui.OR else Ui.WHITE)
    }

    private fun togglePopup() {
        if (OverlayService.running.contains(folder)) {
            OverlayService.close(this, folder)
        } else {
            Launch.openPopup(this, folder, 0)
        }
    }

    private fun onTap(pos: Int) {
        if (pos >= photos.size) return
        if (selecting) {
            toggleSel(photos[pos].key)
        } else {
            val i = Intent(this, ViewerActivity::class.java)
            i.putExtra(ViewerActivity.EXTRA_FOLDER, folder)
            i.putExtra(ViewerActivity.EXTRA_INDEX, pos)
            startActivity(i)
        }
    }

    private fun onLong(pos: Int) {
        if (pos >= photos.size) return
        selecting = true
        toggleSel(photos[pos].key)
    }

    private fun toggleSel(key: String) {
        if (selected.contains(key)) selected.remove(key) else selected.add(key)
        if (selected.isEmpty()) selecting = false
        adapter.notifyDataSetChanged()
        updateSelBar()
    }

    private fun selectAll() {
        for (p in photos) selected.add(p.key)
        if (photos.isNotEmpty()) selecting = true
        adapter.notifyDataSetChanged()
        updateSelBar()
    }

    private fun exitSelect() {
        selecting = false
        selected.clear()
        adapter.notifyDataSetChanged()
        updateSelBar()
    }

    private fun updateSelBar() {
        selBar.visibility = if (selecting) View.VISIBLE else View.GONE
        selTv.text = selected.size.toString() + "장 선택"
        detailBtn.visibility = if (selected.size == 1) View.VISIBLE else View.GONE
    }

    private fun selectedFiles(): List<java.io.File> {
        val out = ArrayList<java.io.File>()
        for (p in photos) if (selected.contains(p.key)) out.add(p.file)
        return out
    }

    private fun openDetail() {
        val fs = selectedFiles()
        if (fs.size != 1) return
        val i = Intent(this, DetailActivity::class.java)
        i.putExtra(DetailActivity.EXTRA_PATH, fs[0].absolutePath)
        startActivity(i)
    }

    private fun moveSelected() {
        val files = selectedFiles()
        if (files.isEmpty()) return
        val others = Store.folders(this).filter { it != folder }
        if (others.isEmpty()) {
            Toast.makeText(this, "옮길 다른 폴더가 없어요. 홈에서 새 폴더를 먼저 만들어 주세요", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(files.size.toString() + "장을 어느 폴더로 옮길까요?")
            .setItems(others.toTypedArray()) { _, which ->
                val to = others[which]
                val n = Store.move(this, files, to)
                Toast.makeText(this, n.toString() + "장을 '" + to + "' 폴더로 옮겼어요", Toast.LENGTH_SHORT).show()
                OverlayService.refresh(this, folder)
                OverlayService.refresh(this, to)
                exitSelect()
                reload()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun deleteSelected() {
        val files = selectedFiles()
        if (files.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("사진 삭제")
            .setMessage(files.size.toString() + "장을 삭제할까요?\n삭제하면 폰에서 완전히 지워지고 되돌릴 수 없어요.")
            .setPositiveButton("삭제") { _, _ ->
                for (f in files) Store.deletePhoto(f)
                OverlayService.refresh(this, folder)
                exitSelect()
                reload()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private inner class ThumbAdapter : BaseAdapter() {
        override fun getCount(): Int = photos.size
        override fun getItem(position: Int): Any = photos[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v: ImageView
            if (convertView is ImageView) {
                v = convertView
            } else {
                v = ImageView(this@FolderActivity)
                v.scaleType = ImageView.ScaleType.CENTER_CROP
                v.layoutParams = AbsListView.LayoutParams(cell, cell)
            }
            val p = photos[position]
            val sel = selected.contains(p.key)
            if (sel) {
                v.setBackgroundColor(Ui.OR)
                val pad = dp(5)
                v.setPadding(pad, pad, pad, pad)
                v.alpha = 0.85f
            } else {
                v.setBackgroundColor(0xFFF3ECDD.toInt())
                v.setPadding(0, 0, 0, 0)
                v.alpha = 1f
            }
            v.tag = p.key
            val c = cache.get(p.key)
            if (c != null) {
                v.setImageBitmap(c)
            } else {
                v.setImageDrawable(null)
                io.execute {
                    val b = Loader.decode(p.file, 360)
                    if (b != null) {
                        cache.put(p.key, b)
                        ui.post {
                            if (v.tag == p.key) v.setImageBitmap(b)
                        }
                    }
                }
            }
            return v
        }
    }
}

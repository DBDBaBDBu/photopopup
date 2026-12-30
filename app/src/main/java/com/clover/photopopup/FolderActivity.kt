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
import android.view.WindowManager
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
    private var secret = false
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
    private lateinit var toSecretBtn: TextView
    private lateinit var exportBtn: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(2)
    private val importFlow = ImportFlow(this) { reload() }
    private val cache = LruCache<String, Bitmap>(120)
    private var cell = 0

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        folder = intent.getStringExtra(EXTRA_FOLDER) ?: ""
        secret = Store.isSecret(folder)
        if (folder.isEmpty() || !Store.exists(this, folder) || (secret && !Vault.unlocked)) {
            finish()
            return
        }
        Ui.dark = if (secret) true else Prefs.dark(this)
        if (secret) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        Ui.window(this, secret)

        val dm = resources.displayMetrics
        cell = (dm.widthPixels - dp(16) - dp(8)) / 3

        val root = FrameLayout(this)
        root.setBackgroundColor(if (secret) Color.BLACK else Ui.PAGE)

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
        tc.addView(Ui.text(this, Store.displayName(folder), 18f, Ui.BR, true))
        countTv = Ui.text(this, "", 11.5f, Ui.GR)
        tc.addView(countTv)
        top.addView(tc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val impBtn = Ui.button(this, "가져오기", Ui.CREAM, Ui.OR, 13f)
        impBtn.setOnClickListener { importFlow.pick(folder) }
        val il = LinearLayout.LayoutParams(dp(76), dp(36))
        il.rightMargin = dp(6)
        top.addView(impBtn, il)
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
        emptyTv = Ui.text(this, "사진이 없어요\n인스타 링크를 복사하고 앱을 열거나\n위의 [가져오기]로 갤러리 사진을 넣어 보세요", 13f, Ui.GR)
        emptyTv.gravity = Gravity.CENTER
        body.addView(emptyTv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        col.addView(body, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        selBar = LinearLayout(this)
        selBar.orientation = LinearLayout.HORIZONTAL
        selBar.gravity = Gravity.CENTER_VERTICAL
        selBar.background = Ui.bg(this, Ui.BAR, 26)
        selBar.setPadding(dp(18), 0, dp(10), 0)
        selTv = Ui.text(this, "", 13f, Ui.WHITE, true)
        selBar.addView(selTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        detailBtn = barBtn("상세") { openDetail() }
        selBar.addView(barBtn("전체") { selectAll() })
        selBar.addView(detailBtn)
        selBar.addView(barBtn("이동") { moveSelected() })
        toSecretBtn = barBtn("비밀") { moveToSecret() }
        exportBtn = barBtn("내보내기") { exportSelected() }
        selBar.addView(toSecretBtn)
        selBar.addView(exportBtn)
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!importFlow.handleResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun barBtn(label: String, onClick: () -> Unit): TextView {
        val t = Ui.text(this, label, 12.5f, Ui.WHITE, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(8), 0, dp(8), 0)
        t.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        t.setOnClickListener { onClick() }
        return t
    }

    override fun onStart() {
        super.onStart()
        if (secret && !Vault.unlocked) finish()
    }

    override fun onResume() {
        super.onResume()
        if (!::grid.isInitialized) return
        if (secret && !Vault.unlocked) {
            finish()
            return
        }
        Ui.dark = if (secret) true else Prefs.dark(this)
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
        // 비밀 관련 버튼은 잠금이 풀려 있을 때만 보인다.
        toSecretBtn.visibility = if (!secret && Vault.unlocked) View.VISIBLE else View.GONE
        exportBtn.visibility = if (secret && Vault.unlocked) View.VISIBLE else View.GONE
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
        val others = ArrayList<String>()
        for (n in Store.folders(this)) if (n != folder) others.add(n)
        if (secret && Vault.unlocked) {
            for (k in Store.secretFolders(this)) if (k != folder) others.add(k)
        }
        if (others.isEmpty()) {
            Toast.makeText(this, "옮길 다른 폴더가 없어요. 홈에서 새 폴더를 먼저 만들어 주세요", Toast.LENGTH_LONG).show()
            return
        }
        val labels = Array(others.size) { i ->
            if (Store.isSecret(others[i])) "🔒 " + Store.displayName(others[i]) else others[i]
        }
        AlertDialog.Builder(this)
            .setTitle(files.size.toString() + "장을 어느 폴더로 옮길까요?")
            .setItems(labels) { _, which -> doMove(files, others[which]) }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun doMove(files: List<java.io.File>, to: String) {
        val n = Store.move(this, files, to)
        Toast.makeText(this, n.toString() + "장을 '" + Store.displayName(to) + "' 폴더로 옮겼어요", Toast.LENGTH_SHORT).show()
        OverlayService.refresh(this, folder)
        OverlayService.refresh(this, to)
        exitSelect()
        reload()
    }

    /** 일반 폴더 → 비밀 폴더 (잠금이 풀려 있을 때만) */
    private fun moveToSecret() {
        if (!Vault.unlocked) return
        val files = selectedFiles()
        if (files.isEmpty()) return
        val secs = Store.secretFolders(this)
        val labels = ArrayList<String>()
        for (k in secs) labels.add("🔒 " + Store.displayName(k))
        labels.add("+ 새 비밀 폴더 만들기")
        AlertDialog.Builder(this)
            .setTitle(files.size.toString() + "장을 어느 비밀 폴더로 옮길까요?")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which < secs.size) doMove(files, secs[which]) else newSecretThenMove(files)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun newSecretThenMove(files: List<java.io.File>) {
        val et = android.widget.EditText(this)
        et.hint = "비밀 폴더 이름"
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("새 비밀 폴더")
            .setView(et)
            .setPositiveButton("만들고 옮기기") { _, _ ->
                val k = Store.createSecret(this, et.text.toString())
                if (k == null) {
                    Toast.makeText(this, "폴더 이름을 확인해 주세요", Toast.LENGTH_SHORT).show()
                } else {
                    doMove(files, k)
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    /** 비밀 폴더 → 폰 갤러리(포토팝 앨범). 성공한 것만 비밀 폴더에서 지운다. */
    private fun exportSelected() {
        if (!secret || !Vault.unlocked) return
        val files = selectedFiles()
        if (files.isEmpty()) return
        if (!Exporter.supported()) {
            Toast.makeText(this, "갤러리로 내보내기는 안드로이드 10 이상에서만 돼요", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("갤러리로 내보내기")
            .setMessage(files.size.toString() + "장을 폰 갤러리의 '포토팝' 앨범으로 옮길까요?\n옮기면 비밀 폴더에서는 사라지고, 갤러리에서 누구나 볼 수 있어요.")
            .setPositiveButton("내보내기") { _, _ -> runExport(files) }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun runExport(files: List<java.io.File>) {
        Toast.makeText(this, "내보내는 중이에요…", Toast.LENGTH_SHORT).show()
        io.execute {
            var ok = 0
            for (f in files) {
                if (Exporter.toGallery(this, f)) {
                    Store.deletePhoto(f)
                    ok += 1
                }
            }
            val fail = files.size - ok
            ui.post {
                val msg = if (fail == 0) ok.toString() + "장을 갤러리로 옮겼어요"
                else ok.toString() + "장 옮김, " + fail + "장은 실패해서 그대로 두었어요"
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                OverlayService.refresh(this, folder)
                exitSelect()
                reload()
            }
        }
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
                v.setBackgroundColor(Ui.THUMB)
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

package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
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

class MainActivity : Activity() {

    private lateinit var subTv: TextView
    private lateinit var linkTv: TextView
    private lateinit var foldersBox: LinearLayout
    private lateinit var popBar: LinearLayout
    private lateinit var popBarTv: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(2)
    private val covers = LruCache<String, Bitmap>(40)
    private var sheet: LinkSheet? = null
    private var pendingShare: String? = null
    private var pendingImport: List<Uri>? = null
    private val importFlow = ImportFlow(this) { refreshAll() }
    private var built = false
    private var builtDark = false
    private var holdRun: Runnable? = null

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.dark = Prefs.dark(this)
        Ui.window(this)
        Store.ensureDefault(this)
        buildUi()
        builtDark = Ui.dark
        built = true
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val t = i.type ?: ""
        if ((i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE) &&
            (t.startsWith("image/") || t.startsWith("video/") || t == "*/*")
        ) {
            val list = ArrayList<Uri>()
            if (i.action == Intent.ACTION_SEND) {
                val one = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (one != null) list.add(one)
            } else {
                val many = i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (many != null) list.addAll(many)
            }
            if (list.isEmpty()) {
                val cd = i.clipData
                if (cd != null) {
                    for (k in 0 until cd.itemCount) {
                        val u = cd.getItemAt(k).uri
                        if (u != null) list.add(u)
                    }
                }
            }
            if (list.isNotEmpty()) pendingImport = list
            i.action = null
            return
        }
        if (i.action == Intent.ACTION_SEND && i.type != null && i.type!!.startsWith("text/")) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)
            val link = InstaFetcher.extractLink(text)
            if (link != null) {
                pendingShare = link
            } else if (InstaFetcher.isReel(text)) {
                Toast.makeText(this, "인스타 게시물 링크가 아니에요", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "인스타 게시물 링크가 아니에요", Toast.LENGTH_LONG).show()
            }
            i.action = null
        }
    }

    override fun onResume() {
        super.onResume()
        Ui.dark = Prefs.dark(this)
        if (built && builtDark != Ui.dark) {
            Ui.window(this)
            buildUi()
            builtDark = Ui.dark
        }
        applySecure()
        OverlayService.listener = {
            refreshBar()
            refreshFolders()
        }
        refreshAll()
    }

    override fun onPause() {
        cancelHold()
        OverlayService.listener = null
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !built) return
        val pi = pendingImport
        if (pi != null) {
            pendingImport = null
            chooseFolderForImport(pi)
            return
        }
        val ps = pendingShare
        if (ps != null) {
            pendingShare = null
            openSheet(ps)
            return
        }
        checkClipboard()
    }

    /** 비밀 갤러리가 열려 있는 동안에는 화면 캡처·최근 앱 미리보기를 막는다. */
    private fun applySecure() {
        if (Vault.unlocked) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun cancelHold() {
        val r = holdRun
        if (r != null) ui.removeCallbacks(r)
        holdRun = null
    }

    private fun chooseFolderForImport(uris: List<Uri>) {
        val names = ArrayList<String>(Store.folders(this))
        if (Vault.unlocked) names.addAll(Store.secretFolders(this))
        if (names.isEmpty()) return
        val labels = ArrayList<String>()
        for (n in names) labels.add(if (Store.isSecret(n)) "🔒 " + Store.displayName(n) else n)
        labels.add("+ 새 폴더 만들기")
        if (Vault.unlocked) labels.add("🔒 + 새 비밀 폴더 만들기")
        AlertDialog.Builder(this)
            .setTitle(uris.size.toString() + "장을 어느 폴더에 넣을까요?")
            .setItems(labels.toTypedArray()) { _, w ->
                if (w < names.size) importFlow.start(uris, names[w])
                else newFolderThenImport(uris, w == names.size + 1)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun newFolderThenImport(uris: List<Uri>, asSecret: Boolean) {
        val et = EditText(this)
        et.hint = if (asSecret) "비밀 폴더 이름" else "폴더 이름"
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle(if (asSecret) "새 비밀 폴더" else "새 폴더")
            .setView(et)
            .setPositiveButton("만들고 넣기") { _, _ ->
                val raw = et.text.toString()
                val k = if (asSecret && Vault.unlocked) Store.createSecret(this, raw) else Store.create(this, raw)
                if (k == null) {
                    Toast.makeText(this, "폴더 이름을 확인해 주세요", Toast.LENGTH_SHORT).show()
                    chooseFolderForImport(uris)
                } else {
                    importFlow.start(uris, k)
                }
            }
            .setNegativeButton("취소") { _, _ -> chooseFolderForImport(uris) }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!importFlow.handleResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- UI
    private fun buildUi() {
        val root = FrameLayout(this)
        root.setBackgroundColor(Ui.PAGE)

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(14), dp(16), dp(100))

        // 머리글
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.app_icon)
        logo.scaleType = ImageView.ScaleType.FIT_XY
        Ui.clipRound(logo, 14)
        // 5초 동안 꾹 누르면 "관리자 모드" 패턴판이 열린다. (그 전에는 아무 표시도 없다)
        logo.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelHold()
                    val r = Runnable {
                        holdRun = null
                        startActivity(Intent(this, PatternActivity::class.java))
                    }
                    holdRun = r
                    ui.postDelayed(r, 5000L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (e.x < -dp(40) || e.y < -dp(40) || e.x > v.width + dp(40) || e.y > v.height + dp(40)) {
                        cancelHold()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cancelHold()
                    true
                }
                else -> true
            }
        }
        head.addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))
        val ht = LinearLayout(this)
        ht.orientation = LinearLayout.VERTICAL
        ht.addView(Ui.text(this, "포토팝", 21f, Ui.BR, true))
        subTv = Ui.text(this, "", 11.5f, Ui.GR)
        ht.addView(subTv)
        val hl = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        hl.leftMargin = dp(12)
        head.addView(ht, hl)
        col.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP))

        // 링크 안내 줄
        val linkRow = LinearLayout(this)
        linkRow.orientation = LinearLayout.HORIZONTAL
        linkRow.gravity = Gravity.CENTER_VERTICAL
        linkRow.background = Ui.bg(this, Ui.FIELD, 22, Ui.LINE, 1)
        linkRow.setPadding(dp(16), 0, dp(8), 0)
        linkTv = Ui.text(this, "링크를 복사하고 앱을 열면 자동으로 받아요", 11.5f, Ui.GR)
        linkRow.addView(linkTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val paste = Ui.button(this, "직접 붙여넣기", Ui.CREAM, Ui.OR, 11f)
        paste.setOnClickListener { manualPaste() }
        linkRow.addView(paste, LinearLayout.LayoutParams(dp(96), dp(30)))
        val lrl = Ui.lp(Ui.MATCH, dp(46))
        lrl.topMargin = dp(16)
        col.addView(linkRow, lrl)

        // 폴더 제목 줄
        val tr = LinearLayout(this)
        tr.orientation = LinearLayout.HORIZONTAL
        tr.gravity = Gravity.CENTER_VERTICAL
        tr.addView(Ui.text(this, "내 폴더", 13.5f, Ui.BR, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val nf = Ui.text(this, "+ 새 폴더", 12.5f, Ui.OR, true)
        nf.setPadding(dp(8), dp(8), dp(2), dp(8))
        nf.setOnClickListener { newFolderDialog() }
        tr.addView(nf)
        val trl = Ui.lp(Ui.MATCH, Ui.WRAP)
        trl.topMargin = dp(14)
        col.addView(tr, trl)

        foldersBox = LinearLayout(this)
        foldersBox.orientation = LinearLayout.VERTICAL
        col.addView(foldersBox, Ui.lp(Ui.MATCH, Ui.WRAP))

        sv.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(sv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // 아래 팝업 실행 줄
        popBar = LinearLayout(this)
        popBar.orientation = LinearLayout.HORIZONTAL
        popBar.gravity = Gravity.CENTER_VERTICAL
        popBar.background = Ui.bg(this, Ui.BAR, 26)
        popBar.setPadding(dp(14), 0, dp(10), 0)
        popBar.elevation = dp(6).toFloat()
        val bi = ImageView(this)
        bi.setImageResource(R.drawable.app_icon)
        bi.scaleType = ImageView.ScaleType.FIT_XY
        Ui.clipRound(bi, 7)
        popBar.addView(bi, LinearLayout.LayoutParams(dp(28), dp(28)))
        popBarTv = Ui.text(this, "", 13f, Ui.WHITE, true)
        val pl = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        pl.leftMargin = dp(10)
        popBar.addView(popBarTv, pl)
        val closeAll = Ui.button(this, "모두 닫기", Ui.OR, Ui.WHITE, 12f)
        closeAll.setOnClickListener { OverlayService.closeAll(this) }
        popBar.addView(closeAll, LinearLayout.LayoutParams(dp(78), dp(32)))
        popBar.visibility = View.GONE
        val bl = FrameLayout.LayoutParams(Ui.MATCH, dp(52), Gravity.BOTTOM)
        bl.leftMargin = dp(14)
        bl.rightMargin = dp(14)
        bl.bottomMargin = dp(16)
        root.addView(popBar, bl)

        setContentView(root)
    }

    private fun refreshAll() {
        refreshFolders()
        refreshBar()
        updateLinkStatus()
    }

    private fun refreshBar() {
        val n = OverlayService.running.size
        popBar.visibility = if (n > 0) View.VISIBLE else View.GONE
        popBarTv.text = "포토팝 " + n + "개 실행 중"
    }

    private fun refreshFolders() {
        foldersBox.removeAllViews()
        applySecure()
        val names = Store.folders(this)
        var total = 0
        val counts = HashMap<String, Int>()
        for (n in names) {
            val c = Store.count(this, n)
            counts[n] = c
            total += c
        }
        subTv.text = "폴더 " + names.size + "개 · 사진 " + total + "장"
        if (names.isEmpty()) {
            val e = Ui.text(this, "아직 폴더가 없어요.\n오른쪽 위 + 새 폴더를 눌러 만들어 보세요", 13f, Ui.GR)
            e.gravity = Gravity.CENTER
            e.setPadding(0, dp(40), 0, dp(40))
            foldersBox.addView(e, Ui.lp(Ui.MATCH, Ui.WRAP))
            addVaultCard()
            return
        }
        val screenW = resources.displayMetrics.widthPixels
        val cardW = (screenW - dp(32) - dp(10)) / 2
        var i = 0
        while (i < names.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            val rl = Ui.lp(Ui.MATCH, Ui.WRAP)
            rl.topMargin = dp(10)
            for (k in 0 until 2) {
                if (i + k < names.size) {
                    val nm = names[i + k]
                    val cl = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT)
                    if (k == 1) cl.leftMargin = dp(10)
                    row.addView(card(nm, counts[nm] ?: 0), cl)
                }
            }
            foldersBox.addView(row, rl)
            i += 2
        }
        addVaultCard()
    }

    /** 잠금을 풀었을 때만 보이는 검정 "비밀 갤러리" 카드 */
    private fun addVaultCard() {
        if (!Vault.unlocked) return
        val n = Store.secretFolders(this).size
        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.background = Ui.bg(this, Color.BLACK, 18, 0xFF3A3A3A.toInt(), 1)
        f.setPadding(dp(16), dp(14), dp(16), dp(14))
        f.addView(Ui.text(this, "🔒 비밀 갤러리", 14f, Ui.WHITE, true))
        f.addView(Ui.text(this, "폴더 " + n + "개", 11f, 0xFFA0A0A0.toInt()))
        f.setOnClickListener {
            startActivity(Intent(this, VaultActivity::class.java))
        }
        val fl = Ui.lp(Ui.MATCH, Ui.WRAP)
        fl.topMargin = dp(14)
        foldersBox.addView(f, fl)
    }

    private fun card(name: String, count: Int): View {
        val on = OverlayService.running.contains(name)
        val f = FrameLayout(this)
        f.background = Ui.bg(this, Ui.CARD, 18, Ui.LINE, 1)
        f.elevation = dp(2).toFloat()

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(8), dp(8), dp(8), dp(10))
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(Ui.THUMB)
        Ui.clipRound(iv, 12)
        col.addView(iv, Ui.lp(Ui.MATCH, dp(82)))
        val nt = Ui.text(this, name, 13f, Ui.BR, true)
        nt.maxLines = 1
        nt.ellipsize = android.text.TextUtils.TruncateAt.END
        val ntl = Ui.lp(Ui.MATCH, Ui.WRAP)
        ntl.topMargin = dp(8)
        ntl.leftMargin = dp(4)
        col.addView(nt, ntl)
        val ct = Ui.text(this, count.toString() + "장", 10.5f, Ui.GR)
        val ctl = Ui.lp(Ui.WRAP, Ui.WRAP)
        ctl.leftMargin = dp(4)
        col.addView(ct, ctl)
        f.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val pb = PopupBtn(this, on)
        val pbl = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END)
        pbl.topMargin = dp(15)
        pbl.rightMargin = dp(15)
        f.addView(pb, pbl)
        pb.setOnClickListener { togglePopup(name) }

        if (on) {
            val ot = Ui.text(this, "팝업 열림", 10f, Ui.OR, true)
            val otl = FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END)
            otl.rightMargin = dp(12)
            otl.bottomMargin = dp(10)
            f.addView(ot, otl)
        }

        f.setOnClickListener {
            val i = Intent(this, FolderActivity::class.java)
            i.putExtra(FolderActivity.EXTRA_FOLDER, name)
            startActivity(i)
        }
        f.setOnLongClickListener {
            folderMenu(name)
            true
        }

        iv.tag = name
        io.execute {
            val first = Store.photos(this, name).firstOrNull()
            if (first != null) {
                val key = first.key
                var b = covers.get(key)
                if (b == null) {
                    b = Loader.decode(first.file, 360)
                    if (b != null) covers.put(key, b)
                }
                val bm = b
                ui.post {
                    if (bm != null && iv.tag == name) iv.setImageBitmap(bm)
                }
            }
        }
        return f
    }

    private fun togglePopup(name: String) {
        if (OverlayService.running.contains(name)) {
            OverlayService.close(this, name)
        } else {
            Launch.openPopup(this, name, 0)
        }
    }

    // ---------------------------------------------------------------- 폴더 관리
    private fun newFolderDialog() {
        val et = EditText(this)
        et.hint = "폴더 이름"
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("새 폴더 만들기")
            .setView(et)
            .setPositiveButton("만들기") { _, _ ->
                val n = Store.create(this, et.text.toString())
                if (n == null) {
                    Toast.makeText(this, "폴더 이름을 확인해 주세요", Toast.LENGTH_SHORT).show()
                }
                refreshAll()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun folderMenu(name: String) {
        // "비밀로 변경"은 비밀 모드가 풀려 있을 때만 나온다.
        val items = ArrayList<String>()
        items.add("이름 바꾸기")
        if (Vault.unlocked) items.add("비밀로 변경")
        items.add("폴더 삭제")
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(items.toTypedArray()) { _, which ->
                val label = items[which]
                if (label == "이름 바꾸기") renameDialog(name)
                else if (label == "비밀로 변경") toSecretDialog(name)
                else deleteDialog(name)
            }
            .show()
    }

    private fun toSecretDialog(name: String) {
        if (!Vault.unlocked) return
        val n = Store.count(this, name)
        AlertDialog.Builder(this)
            .setTitle("비밀로 변경")
            .setMessage("'" + name + "' 폴더와 사진 " + n + "장을 비밀 갤러리로 옮길까요?\n옮기면 일반 화면에서는 사라져요.")
            .setPositiveButton("옮기기") { _, _ ->
                OverlayService.close(this, name)
                val k = Store.toSecret(this, name)
                if (k == null) {
                    Toast.makeText(this, "옮기지 못했어요. 비밀 갤러리에 같은 이름이 있는지 확인해 주세요", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "비밀 갤러리로 옮겼어요", Toast.LENGTH_SHORT).show()
                }
                Store.ensureDefault(this)
                refreshAll()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun renameDialog(name: String) {
        val et = EditText(this)
        et.setText(name)
        et.setSelection(name.length)
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("폴더 이름 바꾸기")
            .setView(et)
            .setPositiveButton("바꾸기") { _, _ ->
                OverlayService.close(this, name)
                val n = Store.rename(this, name, et.text.toString())
                if (n == null) {
                    Toast.makeText(this, "이름을 바꿀 수 없어요. 같은 이름이 있는지 확인해 주세요", Toast.LENGTH_LONG).show()
                }
                refreshAll()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun deleteDialog(name: String) {
        val n = Store.count(this, name)
        AlertDialog.Builder(this)
            .setTitle("폴더 삭제")
            .setMessage("'" + name + "' 폴더와 안의 사진 " + n + "장을 삭제할까요?\n삭제하면 되돌릴 수 없어요.")
            .setPositiveButton("삭제") { _, _ ->
                OverlayService.close(this, name)
                Store.delete(this, name)
                Store.ensureDefault(this)
                refreshAll()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // ---------------------------------------------------------------- 링크 인식
    private fun readClipLink(): String? {
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (!cm.hasPrimaryClip()) return null
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            val text = clip.getItemAt(0).coerceToText(this)?.toString()
            InstaFetcher.extractLink(text)
        } catch (e: Exception) {
            null
        }
    }

    private fun updateLinkStatus() {
        // 클립보드는 앱 화면이 맨 앞일 때만 읽을 수 있다.
        if (!hasWindowFocus()) return
        val link = readClipLink()
        linkTv.text = if (link != null) "복사한 인스타 링크가 있어요" else "복사한 인스타 링크가 없어요"
    }

    private fun checkClipboard() {
        if (sheet != null) return
        val link = readClipLink()
        linkTv.text = if (link != null) "복사한 인스타 링크가 있어요" else "복사한 인스타 링크가 없어요"
        if (link == null) return
        if (link == Prefs.lastLink(this)) return
        openSheet(link)
    }

    private fun openSheet(link: String) {
        if (sheet != null) return
        val s = LinkSheet(this, link) {
            sheet = null
            refreshAll()
        }
        sheet = s
        s.show()
    }

    private fun manualPaste() {
        val clip = readClipLink()
        if (clip != null) {
            openSheet(clip)
            return
        }
        val et = EditText(this)
        et.hint = "인스타 게시물 링크"
        et.inputType = InputType.TYPE_TEXT_VARIATION_URI
        et.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("링크 붙여넣기")
            .setView(et)
            .setPositiveButton("확인") { _, _ ->
                val txt = et.text.toString()
                val l = InstaFetcher.extractLink(txt)
                if (l != null) {
                    openSheet(l)
                } else if (InstaFetcher.isReel(txt)) {
                    Toast.makeText(this, "인스타 게시물 링크가 아니에요", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "인스타 게시물 링크가 아니에요", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }
}

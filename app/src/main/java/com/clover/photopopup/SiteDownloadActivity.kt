package com.clover.photopopup

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.util.concurrent.Executors

/** 앱이 직접 못 받을 때: 다운로드 사이트를 앱 안에서 열고, 받은 사진을 폴더에 저장한다. */
class SiteDownloadActivity : Activity() {

    companion object {
        const val EXTRA_LINK = "link"
        const val EXTRA_FOLDER = "folder"
        const val SITE = "https://ko.savefrom.net/137kq/download-from-instagram"
    }

    private lateinit var web: WebView
    private lateinit var countTv: TextView
    private var count = 0
    private var link = ""
    private var folder = ""
    private var injected = false
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        link = intent.getStringExtra(EXTRA_LINK) ?: ""
        folder = intent.getStringExtra(EXTRA_FOLDER) ?: ""
        if (folder.isEmpty()) {
            finish()
            return
        }
        window.statusBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("link", link))
        } catch (e: Exception) {
        }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val back = Ui.text(this, "←", 24f, Ui.BR, true)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { finish() }
        top.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Ui.text(this, folder + " 폴더에 받기", 15f, Ui.BR, true))
        countTv = Ui.text(this, "받은 사진 0장", 11.5f, Ui.GR)
        col.addView(countTv)
        top.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val done = Ui.button(this, "완료", Ui.OR, Ui.WHITE, 13f)
        done.setOnClickListener { finish() }
        val dl = LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 36))
        dl.rightMargin = Ui.dp(this, 12)
        top.addView(done, dl)
        root.addView(top, Ui.lp(Ui.MATCH, Ui.dp(this, 52)))

        val hint = Ui.text(
            this,
            "링크가 입력칸에 자동으로 들어가요. 안 들어가면 입력칸을 길게 눌러 붙여넣기 하세요. " +
                    "사진이 나오면 사진을 길게 눌러 [사진 저장]을 누르세요. 영상이면 아래 [이 화면의 영상 저장]을 누르세요. 이 폴더에 저장돼요. (광고가 뜨는 [다운로드] 버튼은 누르지 않아도 돼요)",
            11.5f, Ui.BR
        )
        hint.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
        hint.setBackgroundColor(0xFFFFF3DC.toInt())
        root.addView(hint, Ui.lp(Ui.MATCH, Ui.WRAP))

        val vbtn = Ui.button(this, "이 화면의 영상 저장", 0xFFF6F0E6.toInt(), Ui.BR, 13f)
        vbtn.setOnClickListener { saveVideosOnPage() }
        val vlp = Ui.lp(Ui.MATCH, Ui.dp(this, 40))
        vlp.leftMargin = Ui.dp(this, 12)
        vlp.rightMargin = Ui.dp(this, 12)
        vlp.topMargin = Ui.dp(this, 6)
        vlp.bottomMargin = Ui.dp(this, 6)
        root.addView(vbtn, vlp)

        web = WebView(this)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.mediaPlaybackRequiresUserGesture = true
        s.setSupportMultipleWindows(false)
        s.javaScriptCanOpenWindowsAutomatically = false
        s.cacheMode = WebSettings.LOAD_DEFAULT
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                injected = false
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!injected && url.contains("savefrom")) {
                    injected = true
                    fillLink()
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url.toString()
                if (!u.startsWith("http")) return true
                if (InstaFetcher.isImageUrl(u)) {
                    save(u, InstaFetcher.UA)
                    return true
                }
                if (request.isForMainFrame) {
                    val h = request.url.host ?: ""
                    if (!h.endsWith("savefrom.net")) {
                        Toast.makeText(this@SiteDownloadActivity, "광고 이동을 막았어요", Toast.LENGTH_SHORT).show()
                        return true
                    }
                }
                return false
            }
        }
        web.setDownloadListener { url, userAgent, _, _, _ ->
            save(url, userAgent)
        }
        web.setOnLongClickListener {
            val r = web.hitTestResult
            val t = r.type
            val u = r.extra
            if ((t == WebView.HitTestResult.IMAGE_TYPE ||
                        t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && !u.isNullOrEmpty()
            ) {
                askSave(u)
                true
            } else {
                false
            }
        }
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl(SITE)
    }

    private fun saveVideosOnPage() {
        val js = "(function(){var r=[];function a(u){if(u&&r.indexOf(u)<0)r.push(u);}" +
                "document.querySelectorAll('video').forEach(function(v){a(v.currentSrc);a(v.src);" +
                "v.querySelectorAll('source').forEach(function(s){a(s.src);});});" +
                "document.querySelectorAll('a[href]').forEach(function(l){var h=l.href||'';" +
                "if(/\\.(mp4|mov|webm|m4v)(\\?|#|$)/i.test(h))a(h);});" +
                "return JSON.stringify(r);})();"
        web.evaluateJavascript(js) { v ->
            val urls = ArrayList<String>()
            try {
                val s = org.json.JSONTokener(v).nextValue()
                if (s is String) {
                    val arr = org.json.JSONArray(s)
                    for (i in 0 until arr.length()) {
                        val u = arr.getString(i)
                        if (u.startsWith("http")) urls.add(u)
                    }
                }
            } catch (e: Exception) {
            }
            if (urls.isEmpty()) {
                Toast.makeText(this, "화면에서 영상을 찾지 못했어요", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "영상 " + urls.size + "개 저장을 시작해요", Toast.LENGTH_SHORT).show()
                for (u in urls) save(u, web.settings.userAgentString ?: InstaFetcher.UA)
            }
        }
    }

    private fun askSave(u: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle("이 사진을")
            .setItems(arrayOf("사진 저장", "취소")) { d, which ->
                if (which == 0) save(u, web.settings.userAgentString ?: InstaFetcher.UA)
                d.dismiss()
            }
            .show()
    }

    private fun saveData(u: String) {
        val f = folder
        val lk = link
        io.execute {
            var file: java.io.File? = null
            try {
                val head = u.substringBefore(",")
                val body = u.substringAfter(",")
                if (head.contains("base64")) {
                    val ext = when {
                        head.contains("png") -> "png"
                        head.contains("webp") -> "webp"
                        head.contains("gif") -> "gif"
                        else -> "jpg"
                    }
                    val bytes = android.util.Base64.decode(body, android.util.Base64.DEFAULT)
                    if (bytes.size >= 2048) {
                        val nf = Store.newFile(this, f, ext)
                        nf.writeBytes(bytes)
                        file = nf
                    }
                }
            } catch (e: Exception) {
                file = null
            }
            finishSave(file, f, lk)
        }
    }

    private fun finishSave(file: java.io.File?, f: String, lk: String) {
        ui.post {
            if (file != null) {
                if (lk.isNotEmpty()) Store.setSource(file, lk)
                count += 1
                countTv.text = "받은 사진 " + count + "장"
                Toast.makeText(this, "저장했어요", Toast.LENGTH_SHORT).show()
                OverlayService.refresh(this, f)
            } else {
                Toast.makeText(this, "저장하지 못했어요(사진·영상 파일이 아니거나 막혀 있어요)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun fillLink() {
        val js = "(function(){try{var l=" + JSONObject.quote(link) +
                ";var i=document.querySelector('input[name=sf_url]')||document.querySelector('input[type=text]')" +
                "||document.querySelector('input[type=url]')" +
                "||document.querySelector('input:not([type=hidden]):not([type=submit]):not([type=checkbox])');" +
                "if(!i)return;i.focus();i.value=l;" +
                "i.dispatchEvent(new Event('input',{bubbles:true}));" +
                "i.dispatchEvent(new Event('change',{bubbles:true}));" +
                "var f=i.form;var b=f?(f.querySelector('button[type=submit]')||f.querySelector('input[type=submit]')" +
                "||f.querySelector('button')):null;" +
                "if(b){setTimeout(function(){b.click();},400);}}catch(e){}})();"
        web.evaluateJavascript(js, null)
    }

    private fun save(url: String, ua: String) {
        if (url.startsWith("data:")) {
            saveData(url)
            return
        }
        if (!url.startsWith("http")) {
            Toast.makeText(this, "이 사진은 저장하지 못했어요", Toast.LENGTH_SHORT).show()
            return
        }
        val referer: String? = web.url
        val cookie: String? = CookieManager.getInstance().getCookie(url)
        val f = folder
        val lk = link
        io.execute {
            val file = InstaFetcher.downloadTo(this, url, f, ua, referer, cookie)
            finishSave(file, f, lk)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        try {
            web.destroy()
        } catch (e: Exception) {
        }
        io.shutdown()
        super.onDestroy()
    }
}

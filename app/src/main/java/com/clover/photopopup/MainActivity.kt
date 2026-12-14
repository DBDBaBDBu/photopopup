package com.clover.photopopup

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var folderTv: TextView
    private lateinit var permTv: TextView
    private lateinit var secEt: EditText
    private lateinit var seek: SeekBar

    private val green = 0xFF2E7D32.toInt()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun label(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 15f
        tv.setTextColor(green)
        tv.setPadding(0, dp(22), 0, dp(6))
        return tv
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.setOnClickListener { onClick() }
        return b
    }

    private fun buildUi() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(40), dp(20), dp(30))

        val title = TextView(this)
        title.text = "사진 팝업"
        title.textSize = 24f
        title.setTextColor(Color.BLACK)
        col.addView(title)

        col.addView(label("사진 폴더"))
        folderTv = TextView(this)
        folderTv.textSize = 15f
        folderTv.setTextColor(Color.DKGRAY)
        col.addView(folderTv)
        col.addView(button("폴더 선택") { pickFolder() })

        val sub = CheckBox(this)
        sub.text = "하위 폴더의 사진도 포함"
        sub.isChecked = Prefs.sub(this)
        sub.setOnCheckedChangeListener { _, checked -> Prefs.setSub(this, checked) }
        col.addView(sub)

        col.addView(label("자동 넘기기 간격"))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        seek = SeekBar(this)
        seek.max = 299
        seek.progress = Prefs.interval(this).coerceIn(1, 300) - 1
        row.addView(seek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        secEt = EditText(this)
        secEt.inputType = InputType.TYPE_CLASS_NUMBER
        secEt.setText(Prefs.interval(this).coerceIn(1, 300).toString())
        secEt.gravity = Gravity.CENTER
        row.addView(secEt, LinearLayout.LayoutParams(dp(70), ViewGroup.LayoutParams.WRAP_CONTENT))

        val unit = TextView(this)
        unit.text = "초"
        unit.textSize = 16f
        row.addView(unit)
        col.addView(row)

        val hint = TextView(this)
        hint.text = "1~300초. 팝업의 ▶ 버튼을 누르면 이 간격으로 사진이 자동으로 넘어갑니다. 팝업이 떠 있는 중에 바꿔도 바로 적용됩니다."
        hint.textSize = 13f
        hint.setTextColor(Color.GRAY)
        col.addView(hint)

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val v = progress + 1
                    Prefs.setInterval(this@MainActivity, v)
                    secEt.setText(v.toString())
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        secEt.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val v = s?.toString()?.toIntOrNull() ?: return
                val c = v.coerceIn(1, 300)
                Prefs.setInterval(this@MainActivity, c)
                seek.progress = c - 1
            }
        })
        secEt.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) normalize() }

        col.addView(label("다른 앱 위에 표시"))
        permTv = TextView(this)
        permTv.textSize = 15f
        col.addView(permTv)
        col.addView(button("권한 설정 열기") { openOverlaySettings() })

        col.addView(label("실행"))
        col.addView(button("팝업 시작") { start() })
        col.addView(button("팝업 종료") { stopService(Intent(this, OverlayService::class.java)) })

        val scroll = ScrollView(this)
        scroll.addView(col)
        setContentView(scroll)
    }

    private fun normalize() {
        val c = (secEt.text.toString().toIntOrNull() ?: Prefs.interval(this)).coerceIn(1, 300)
        Prefs.setInterval(this, c)
        if (secEt.text.toString() != c.toString()) secEt.setText(c.toString())
        seek.progress = c - 1
    }

    private fun refresh() {
        val t = Prefs.tree(this)
        if (t == null) {
            folderTv.text = "선택 안 됨"
        } else {
            val id = try {
                DocumentsContract.getTreeDocumentId(Uri.parse(t))
            } catch (e: Exception) {
                t
            }
            val path = id.substringAfter(":", id)
            val shown = if (id.startsWith("primary:")) "내부 저장소/" + path else id
            folderTv.text = shown
        }
        if (Settings.canDrawOverlays(this)) {
            permTv.text = "허용됨"
            permTv.setTextColor(green)
        } else {
            permTv.text = "허용 안 됨 (아래 버튼을 눌러 허용해 주세요)"
            permTv.setTextColor(0xFF8B1A1A.toInt())
        }
    }

    @Suppress("DEPRECATION")
    private fun pickFolder() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        i.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
        startActivityForResult(i, 100)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK) {
            val u = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            Prefs.setTree(this, u.toString())
            refresh()
        }
    }

    private fun openOverlaySettings() {
        val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName))
        startActivity(i)
    }

    private fun start() {
        normalize()
        if (Prefs.tree(this) == null) {
            Toast.makeText(this, "먼저 사진 폴더를 선택해 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "'다른 앱 위에 표시' 권한을 먼저 허용해 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        moveTaskToBack(true)
    }
}

package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** 환경설정: 화면 모드, 백업·복원, 관리자 패턴 */
class SettingsActivity : Activity() {

    companion object {
        const val REQ_CREATE = 8101
        const val REQ_OPEN = 8102
    }

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var pw = ""
    private var busy: AlertDialog? = null

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        Ui.dark = Prefs.dark(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        Ui.dark = Prefs.dark(this)
    }

    override fun onDestroy() {
        io.shutdown()
        busy?.dismiss()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- 화면
    private fun buildUi() {
        Ui.window(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.PAGE)

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val back = Ui.text(this, "←", 24f, Ui.BR, true)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { finish() }
        top.addView(back, LinearLayout.LayoutParams(dp(52), dp(56)))
        top.addView(Ui.text(this, "환경설정", 18f, Ui.BR, true))
        root.addView(top, Ui.lp(Ui.MATCH, dp(56)))

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(4), dp(16), dp(30))

        col.addView(modeCard(), cardLp())
        col.addView(backupCard(), cardLp())
        col.addView(adminCard(), cardLp())

        sv.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(sv, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        setContentView(root)
    }

    private fun cardLp(): LinearLayout.LayoutParams {
        val l = Ui.lp(Ui.MATCH, Ui.WRAP)
        l.topMargin = dp(12)
        return l
    }

    private fun card(title: String): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = Ui.bg(this, Ui.CARD, 18, Ui.LINE, 1)
        c.setPadding(dp(16), dp(14), dp(16), dp(16))
        c.addView(Ui.text(this, title, 14.5f, Ui.BR, true))
        return c
    }

    private fun modeCard(): LinearLayout {
        val c = card("화면 모드")
        val now = Ui.text(this, if (Ui.dark) "지금은 다크 모드예요" else "지금은 라이트 모드예요", 12f, Ui.GR)
        val nl = Ui.lp(Ui.WRAP, Ui.WRAP)
        nl.topMargin = dp(4)
        c.addView(now, nl)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val light = modeBtn("라이트", !Ui.dark)
        light.setOnClickListener { setMode(false) }
        val dark = modeBtn("다크", Ui.dark)
        dark.setOnClickListener { setMode(true) }
        row.addView(light, LinearLayout.LayoutParams(0, dp(44), 1f))
        val dl = LinearLayout.LayoutParams(0, dp(44), 1f)
        dl.leftMargin = dp(10)
        row.addView(dark, dl)
        val rl = Ui.lp(Ui.MATCH, Ui.WRAP)
        rl.topMargin = dp(12)
        c.addView(row, rl)
        return c
    }

    private fun modeBtn(label: String, on: Boolean): TextView {
        return if (on) Ui.button(this, label, Ui.OR, Ui.WHITE, 14f)
        else Ui.button(this, label, Ui.CREAM, Ui.OR, 14f)
    }

    private fun setMode(dark: Boolean) {
        Prefs.setDark(this, dark)
        Ui.dark = dark
        buildUi()
    }

    private fun backupCard(): LinearLayout {
        val c = card("백업")
        val d = Ui.text(
            this,
            "사진·영상·폴더를 모두 하나의 파일로 묶어요(비밀 폴더도 포함). 백업 비밀번호로 잠겨서 클라우드에서 열어도 내용이 안 보여요. " +
                    "비밀번호를 잊으면 열 수 없으니 꼭 기억해 두세요.",
            12f, Ui.GR
        )
        val dl = Ui.lp(Ui.WRAP, Ui.WRAP)
        dl.topMargin = dp(6)
        c.addView(d, dl)

        val make = Ui.button(this, "백업 파일 만들어서 클라우드에 보내기", Ui.OR, Ui.WHITE, 14f)
        make.setOnClickListener { startBackup() }
        val ml = Ui.lp(Ui.MATCH, dp(48))
        ml.topMargin = dp(12)
        c.addView(make, ml)

        val tip = Ui.text(
            this,
            "저장 화면이 뜨면 왼쪽 위 ☰ 를 눌러 'Drive'(구글 드라이브) 같은 클라우드를 고르고 [저장]을 누르세요.",
            11.5f, Ui.GR
        )
        val tl = Ui.lp(Ui.WRAP, Ui.WRAP)
        tl.topMargin = dp(6)
        c.addView(tip, tl)

        val res = Ui.button(this, "백업에서 복원하기", Ui.CREAM, Ui.OR, 14f)
        res.setOnClickListener { startRestore() }
        val rl = Ui.lp(Ui.MATCH, dp(48))
        rl.topMargin = dp(12)
        c.addView(res, rl)

        val last = Prefs.lastBackup(this)
        val lt = if (last <= 0L) "아직 백업한 적이 없어요"
        else "마지막 백업: " + SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(last))
        val ll = Ui.lp(Ui.WRAP, Ui.WRAP)
        ll.topMargin = dp(10)
        c.addView(Ui.text(this, lt, 11.5f, Ui.GR), ll)
        return c
    }

    private fun adminCard(): LinearLayout {
        val c = card("관리자 패턴")
        val b = Ui.button(this, "관리자 패턴 설정하기", Ui.CREAM, Ui.OR, 14f)
        b.setOnClickListener {
            val i = Intent(this, PatternActivity::class.java)
            i.putExtra(PatternActivity.EXTRA_MODE, PatternActivity.MODE_SET)
            startActivity(i)
        }
        val bl = Ui.lp(Ui.MATCH, dp(48))
        bl.topMargin = dp(10)
        c.addView(b, bl)
        return c
    }

    // ---------------------------------------------------------------- 백업
    private fun askPassword(title: String, confirm: Boolean, onOk: (String) -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val a = EditText(this)
        a.hint = "백업 비밀번호 (4자 이상)"
        a.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        a.setSingleLine(true)
        box.addView(a, Ui.lp(Ui.MATCH, Ui.WRAP))
        val b = EditText(this)
        b.hint = "비밀번호 한 번 더"
        b.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        b.setSingleLine(true)
        if (confirm) box.addView(b, Ui.lp(Ui.MATCH, Ui.WRAP))
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("확인") { _, _ ->
                val p = a.text.toString()
                if (p.length < 4) {
                    Toast.makeText(this, "비밀번호는 4자 이상이에요", Toast.LENGTH_SHORT).show()
                    askPassword(title, confirm, onOk)
                } else if (confirm && p != b.text.toString()) {
                    Toast.makeText(this, "두 비밀번호가 달라요", Toast.LENGTH_SHORT).show()
                    askPassword(title, confirm, onOk)
                } else {
                    onOk(p)
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun startBackup() {
        askPassword("백업 비밀번호 정하기", true) { p ->
            pw = p
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "application/octet-stream"
            i.putExtra(Intent.EXTRA_TITLE, "포토팝백업_" + stamp + ".ppbak")
            try {
                startActivityForResult(i, REQ_CREATE)
            } catch (e: Exception) {
                pw = ""
                Toast.makeText(this, "저장 화면을 열 수 없어요", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startRestore() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        try {
            startActivityForResult(i, REQ_OPEN)
        } catch (e: Exception) {
            Toast.makeText(this, "파일 선택 화면을 열 수 없어요", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CREATE) {
            val u = data?.data
            if (resultCode == RESULT_OK && u != null) {
                runBackup(u)
            } else {
                pw = ""
            }
        } else if (requestCode == REQ_OPEN) {
            val u = data?.data
            if (resultCode == RESULT_OK && u != null) {
                askPassword("백업 비밀번호 입력", false) { p -> runRestore(u, p) }
            }
        }
    }

    private fun showBusy(msg: String) {
        busy?.dismiss()
        busy = AlertDialog.Builder(this).setMessage(msg).setCancelable(false).show()
    }

    private fun hideBusy() {
        busy?.dismiss()
        busy = null
    }

    private fun mb(b: Long): String = String.format(Locale.US, "%.1fMB", b / 1048576.0)

    private fun runBackup(uri: Uri) {
        val p = pw
        pw = ""
        if (p.length < 4) {
            Toast.makeText(this, "비밀번호를 잃어버렸어요. 처음부터 다시 해 주세요", Toast.LENGTH_LONG).show()
            return
        }
        showBusy("백업 파일을 만드는 중이에요…\n사진이 많으면 오래 걸려요")
        io.execute {
            var msg = ""
            var ok = false
            try {
                val r = Backup.write(this, uri, p)
                msg = "백업했어요 (파일 " + r.files + "개 · " + mb(r.bytes) + ")"
                ok = true
            } catch (e: Exception) {
                msg = "백업에 실패했어요: " + (e.message ?: "알 수 없는 오류")
            }
            ui.post {
                hideBusy()
                if (ok) Prefs.setLastBackup(this, System.currentTimeMillis())
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                if (!isFinishing) buildUi()
            }
        }
    }

    private fun runRestore(uri: Uri, p: String) {
        showBusy("백업에서 되살리는 중이에요…")
        io.execute {
            var msg = ""
            try {
                val r = Backup.restore(this, uri, p)
                msg = "되살렸어요 (파일 " + r.files + "개). 같은 이름 파일은 그대로 두었어요"
            } catch (e: BackupException) {
                msg = e.message ?: "되살리지 못했어요"
            } catch (e: Exception) {
                msg = "되살리지 못했어요: " + (e.message ?: "알 수 없는 오류")
            }
            ui.post {
                hideBusy()
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }
    }
}

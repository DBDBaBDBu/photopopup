package com.clover.photopopup

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * "관리자 모드" 패턴판.
 * - 관리자 패턴을 그리면 환경설정으로 간다.
 * - 비밀 패턴을 그리면 비밀 갤러리가 열린다. (화면에는 아무 표시도 없다)
 * - 그 밖의 패턴은 아무 반응이 없다.
 * - 관리자 패턴이 아직 없으면 먼저 정하게 한다.
 */
class PatternActivity : Activity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_GATE = 0
        const val MODE_SET = 1
    }

    private var mode = MODE_GATE
    private var step = 0
    private var first = ""
    private lateinit var sub: TextView

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getIntExtra(EXTRA_MODE, MODE_GATE)
        Ui.dark = Prefs.dark(this)
        Ui.window(this)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setBackgroundColor(Ui.PAGE)
        root.setPadding(dp(24), dp(80), dp(24), dp(24))

        val title = Ui.text(this, if (mode == MODE_SET) "관리자 패턴 설정" else "관리자 모드", 22f, Ui.BR, true)
        title.gravity = Gravity.CENTER
        root.addView(title, Ui.lp(Ui.WRAP, Ui.WRAP))

        sub = Ui.text(this, "", 13f, Ui.GR)
        sub.gravity = Gravity.CENTER
        val sl = Ui.lp(Ui.MATCH, Ui.WRAP)
        sl.topMargin = dp(10)
        root.addView(sub, sl)

        val pad = PatternView(this) { d -> onPattern(d) }
        val pl = Ui.lp(dp(300), dp(300))
        pl.topMargin = dp(40)
        root.addView(pad, pl)

        setContentView(root)
        if (mode == MODE_SET) {
            sub.text = "새 관리자 패턴을 그려 주세요 (점 4개 이상)"
        } else if (!Vault.hasAdmin(this)) {
            sub.text = "처음이에요. 관리자 패턴을 정해 주세요 (점 4개 이상)"
        }
    }

    private fun setting(): Boolean = mode == MODE_SET || !Vault.hasAdmin(this)

    private fun onPattern(d: String) {
        if (!setting()) {
            // 평소: 틀리면 아무 반응도 하지 않는다.
            if (d.length < 4) return
            if (Vault.isSecretPattern(d)) {
                Vault.unlock()
                finish()
                return
            }
            if (Vault.isAdmin(this, d)) {
                startActivity(Intent(this, SettingsActivity::class.java))
                finish()
            }
            return
        }
        // 관리자 패턴을 정하는 중
        if (d.length < 4) {
            sub.text = "점을 4개 이상 이어 주세요"
            return
        }
        if (step == 0) {
            if (Vault.isSecretPattern(d)) {
                if (mode == MODE_GATE) {
                    Vault.unlock()
                    finish()
                } else {
                    sub.text = "이 패턴은 쓸 수 없어요. 다른 패턴으로 그려 주세요"
                }
                return
            }
            first = d
            step = 1
            sub.text = "한 번 더 그려 주세요"
        } else {
            if (d == first) {
                Vault.setAdmin(this, d)
                Toast.makeText(this, "관리자 패턴을 정했어요", Toast.LENGTH_SHORT).show()
                if (mode == MODE_GATE) startActivity(Intent(this, SettingsActivity::class.java))
                finish()
            } else {
                step = 0
                first = ""
                sub.text = "달라요. 처음부터 다시 그려 주세요"
            }
        }
    }
}

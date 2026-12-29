package com.clover.photopopup

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

/** 팝업의 "폴더 바꾸기": 앱 안 폴더 목록에서 하나를 골라 이 팝업을 그 폴더로 바꾼다. */
class PickFolderActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val from = intent.getStringExtra(OverlayService.EXTRA_FOLDER) ?: ""
        val names = Store.folders(this).filter {
            it != from && !OverlayService.running.contains(it)
        }
        if (names.isEmpty()) {
            finish()
            return
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("어느 폴더로 바꿀까요?")
            .setItems(names.toTypedArray()) { _, which ->
                val i = Intent(this, OverlayService::class.java)
                i.action = OverlayService.ACTION_SWITCH
                i.putExtra(OverlayService.EXTRA_FOLDER, from)
                i.putExtra(OverlayService.EXTRA_TO, names[which])
                try {
                    startService(i)
                } catch (e: Exception) {
                }
                finish()
            }
            .setNegativeButton("취소") { _, _ -> finish() }
            .create()
        dlg.setOnCancelListener { finish() }
        dlg.show()
    }
}

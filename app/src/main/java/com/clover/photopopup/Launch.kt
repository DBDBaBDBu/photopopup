package com.clover.photopopup

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

object Launch {

    fun openPopup(a: Activity, folder: String, index: Int) {
        if (!Settings.canDrawOverlays(a)) {
            askOverlay(a)
            return
        }
        if (Store.count(a, folder) == 0) {
            Toast.makeText(a, "이 폴더에는 사진이 없어요", Toast.LENGTH_SHORT).show()
            return
        }
        if (!OverlayService.running.contains(folder) &&
            OverlayService.running.size >= OverlayService.MAX_POPUPS
        ) {
            Toast.makeText(a, "팝업은 " + OverlayService.MAX_POPUPS + "개까지 열 수 있어요", Toast.LENGTH_SHORT).show()
            return
        }
        askNotification(a)
        OverlayService.open(a, folder, index)
    }

    private fun askNotification(a: Activity) {
        if (Build.VERSION.SDK_INT >= 33 && !Prefs.askedNotif(a)) {
            Prefs.setAskedNotif(a)
            if (a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            }
        }
    }

    fun askOverlay(a: Activity) {
        AlertDialog.Builder(a)
            .setTitle("권한이 필요해요")
            .setMessage(
                "팝업을 다른 앱 위에 띄우려면 '다른 앱 위에 표시'를 허용해야 해요.\n\n" +
                        "[설정 열기]를 누른 뒤 목록에서 '내 사진함'을 눌러 켜 주세요."
            )
            .setPositiveButton("설정 열기") { _, _ ->
                val i = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + a.packageName)
                )
                try {
                    a.startActivity(i)
                } catch (e: Exception) {
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }
}

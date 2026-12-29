package com.clover.photopopup

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.media.MediaMetadataRetriever
import android.media.ExifInterface
import java.io.File

object Loader {
    private fun videoFrame(file: File, maxSide: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            var f = r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val big = Math.max(f.width, f.height)
            if (big > maxSide) {
                val k = maxSide.toFloat() / big
                f = Bitmap.createScaledBitmap(
                    f, Math.max(1, (f.width * k).toInt()), Math.max(1, (f.height * k).toInt()), true
                )
            }
            val out = f.copy(Bitmap.Config.ARGB_8888, true) ?: return f
            if (maxSide < 1000) {
                val c = Canvas(out)
                val cx = out.width / 2f
                val cy = out.height / 2f
                val rad = Math.min(out.width, out.height) * 0.2f
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = 0x99000000.toInt()
                c.drawCircle(cx, cy, rad, p)
                p.color = Color.WHITE
                val path = Path()
                path.moveTo(cx - rad * 0.3f, cy - rad * 0.5f)
                path.lineTo(cx - rad * 0.3f, cy + rad * 0.5f)
                path.lineTo(cx + rad * 0.55f, cy)
                path.close()
                c.drawPath(path, p)
            }
            return out
        } catch (t: Throwable) {
            return null
        } finally {
            try {
                r.release()
            } catch (e: Throwable) {
            }
        }
    }

    fun decode(file: File, maxSide: Int): Bitmap? {
        if (Store.isVideo(file)) return videoFrame(file, maxSide)
        try {
            val path = file.absolutePath
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) {
                sample *= 2
            }
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            val bmp = BitmapFactory.decodeFile(path, opts) ?: return null

            var orientation = ExifInterface.ORIENTATION_NORMAL
            try {
                orientation = ExifInterface(path).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (e: Exception) {
                orientation = ExifInterface.ORIENTATION_NORMAL
            }

            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) return bmp
            val m = Matrix()
            m.postRotate(degrees)
            return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        } catch (t: Throwable) {
            return null
        }
    }
}

package com.lcw.assist

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lcw.assist.session.JpegDetailPolicy
import com.lcw.assist.session.legacyVideoProfile
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real Android JPEG codec, synthetic pixels only: the test never captures a screen or opens a network. */
@RunWith(AndroidJUnit4::class)
class JpegTextDetailTest {
    @Test fun stillTextImprovesWithinTheHeartbeatBudget() {
        val w = 384
        val h = 320
        val source = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(source)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(35, 35, 35) }
            repeat(10) { line ->
                paint.textSize = (12 + line % 3).toFloat()
                canvas.drawText("设置   屏幕共享   停止   Aa3 09:26 / 1080", 10f, 22f + line * 30, paint)
            }
            fun jpeg(q: Int) = ByteArrayOutputStream().use {
                assertTrue(source.compress(Bitmap.CompressFormat.JPEG, q, it)); it.toByteArray()
            }
            val base = jpeg(legacyVideoProfile("good").jpegQuality)
            val detail = jpeg(JpegDetailPolicy.QUALITY)
            val original = IntArray(w * h)
            source.getPixels(original, 0, w, 0, 0, w, h)
            fun mse(bytes: ByteArray): Double {
                val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                try {
                    val pixels = IntArray(w * h)
                    decoded.getPixels(pixels, 0, w, 0, 0, w, h)
                    // Count both stroke and background errors across the same monochrome image.
                    return original.indices.sumOf { i ->
                        val d = Color.red(original[i]) - Color.red(pixels[i]); (d * d).toLong()
                    }.toDouble() / pixels.size
                } finally { decoded.recycle() }
            }
            val before = mse(base)
            val after = mse(detail)
            val evidence = "fixture=${w}x$h mse=$before->$after bytes=${base.size}->${detail.size}"
            Log.i("AssistQualityFixture", evidence)
            assertTrue(evidence, JpegDetailPolicy.fits(base.size, detail.size))
            assertTrue(evidence, before > 0 && after < before)
        } finally { source.recycle() }
    }
}

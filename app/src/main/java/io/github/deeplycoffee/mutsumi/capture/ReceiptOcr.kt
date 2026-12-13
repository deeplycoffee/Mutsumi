package io.github.deeplycoffee.mutsumi.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

// Serialize native recognition to bound memory even if a picker is dismissed and reopened.
object ReceiptOcr {
    @Synchronized
    fun read(context: Context, uri: Uri): String {
        require(uri.scheme == "content")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        fun decode() = requireNotNull(context.contentResolver.openInputStream(uri)).use {
            BitmapFactory.decodeStream(it, null, options)
        }
        decode()
        require(options.outWidth in 1..16000 && options.outHeight in 1..16000)
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        while (maxOf(options.outHeight, options.outWidth) / options.inSampleSize.coerceAtLeast(1) > 2600)
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        return recognize(context, requireNotNull(decode()))
    }

    internal fun recognize(context: Context, image: Bitmap): String {
        val base = File(context.cacheDir, "ocr-v1")
        val model = File(base, "tessdata/chi_sim.traineddata")
        if (!model.isFile) {
            model.parentFile!!.mkdirs()
            val temp = File(base, "model.tmp")
            context.assets.open(model.name).use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.renameTo(model))
        }
        val api = TessBaseAPI()
        try {
            check(api.init(base.absolutePath, "chi_sim"))
            api.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
            api.setImage(image)
            return api.getUTF8Text().orEmpty().take(4096)
        } finally {
            api.recycle()
            image.recycle()
        }
    }
}

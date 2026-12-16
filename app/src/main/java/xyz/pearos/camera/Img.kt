package xyz.pearos.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

object Img {
    private val TAGS = listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FLASH,
        ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SOFTWARE)

    fun name(p: String = "PEAR_") = p + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    /** Decodes [uri] upright; longest side is at most [maxDim] (power-of-two subsampling). */
    fun decode(c: Context, uri: Uri, maxDim: Int): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > maxDim) s *= 2
        val b = c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }!!
        val deg = c.contentResolver.openInputStream(uri)!!.use { when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f } }
        return if (deg == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true).also { b.recycle() }
    }

    /** Straighten by [angle] degrees and crop to the largest inscribed rectangle of [aspect] (w/h; null = keep). */
    fun straightenCrop(src: Bitmap, angle: Float, aspect: Float?): Bitmap {
        if (angle == 0f && aspect == null) return src
        val W = src.width.toFloat(); val H = src.height.toFloat(); val a = aspect ?: (W / H)
        val t = Math.toRadians(abs(angle).toDouble()); val c = cos(t).toFloat(); val s = sin(t).toFloat()
        val h = min(W / (a * c + s), H / (a * s + c)); val w = a * h
        val out = Bitmap.createBitmap(w.roundToInt(), h.roundToInt(), Bitmap.Config.ARGB_8888)
        Canvas(out).apply { translate(w / 2, h / 2); rotate(angle); translate(-W / 2, -H / 2); drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) }
        src.recycle()
        return out
    }

    /** Writes [bmp] as JPEG q97 with the EXIF of [exifSrc] (orientation reset) and inserts it into DCIM/Camera as a NEW file. */
    fun saveCopy(c: Context, bmp: Bitmap, exifSrc: Uri?, prefix: String): Uri {
        val tmp = File(c.cacheDir, "out.jpg")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 97, it) }
        try {
            if (exifSrc != null) {
                val s = c.contentResolver.openInputStream(exifSrc)!!.use { ExifInterface(it) }
                val d = ExifInterface(tmp.path)
                for (t in TAGS) s.getAttribute(t)?.let { d.setAttribute(t, it) }
                d.setAttribute(ExifInterface.TAG_ORIENTATION, "1"); d.saveAttributes()
            }
        } catch (e: Exception) { android.util.Log.w("PearCamera", "exif copy failed: $e") }
        val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name(prefix)); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Camera") }
        val uri = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)!!
        c.contentResolver.openOutputStream(uri)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
        android.util.Log.i("PearCamera", "saved $uri ${bmp.width}x${bmp.height} ${tmp.length() / 1024}KB")
        tmp.delete()
        return uri
    }
}

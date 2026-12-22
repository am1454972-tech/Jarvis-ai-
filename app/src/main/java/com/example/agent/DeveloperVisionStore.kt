package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "DeveloperVisionStore"
private const val PREFS_NAME = "developer_vision_prefs"
private const val KEY_CLEARED_BUNDLED = "bundled_dev_cleared"
private const val REF_FILE_NAME = "developer_face_ref.jpg"
private const val MAX_DIM_PX = 768
private const val JPEG_QUALITY = 84

/**
 * Private app-internal developer face reference store (`filesDir`) pre-seeded with the
 * developer's (Umair Khan's, age 18) bundled reference photos (with and without glasses)
 * so JARVIS and ULTRON recognize him right out of the box.
 */
class DeveloperVisionStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val refFile: File
        get() = File(context.filesDir, REF_FILE_NAME)

    private val bundledResIds = listOf(
        R.drawable.dev_umair_ref_1, // Studio portrait with glasses
        R.drawable.dev_umair_ref_2, // Indoor portrait with glasses
        R.drawable.dev_umair_ref_3  // Casual selfie without glasses
    )

    private val isBundledCleared: Boolean
        get() = prefs.getBoolean(KEY_CLEARED_BUNDLED, false)

    fun hasCustomReference(): Boolean = refFile.exists() && refFile.length() > 1024L

    fun hasDeveloperReference(): Boolean = hasCustomReference() || !isBundledCleared

    fun referenceCount(): Int {
        val custom = if (hasCustomReference()) 1 else 0
        val bundled = if (!isBundledCleared) bundledResIds.size else 0
        return (custom + bundled).coerceAtMost(3)
    }

    /**
     * Primary thumbnail shown in Vision HUD & Settings.
     */
    fun loadReferenceBitmap(): Bitmap? {
        if (hasCustomReference()) {
            return runCatching { BitmapFactory.decodeFile(refFile.absolutePath) }.getOrNull()
        }
        if (!isBundledCleared) {
            return decodeBundled(bundledResIds.first(), 400)
        }
        return null
    }

    /**
     * Returns up to 3 reference frames (with & without glasses) for accurate Gemini Vision matching.
     */
    fun loadReferenceBitmaps(): List<Bitmap> {
        val list = mutableListOf<Bitmap>()
        if (hasCustomReference()) {
            runCatching { BitmapFactory.decodeFile(refFile.absolutePath) }.getOrNull()?.let {
                list.add(scaleBitmapDown(it, 512))
            }
        }
        if (!isBundledCleared) {
            for (resId in bundledResIds) {
                if (list.size >= 3) break
                decodeBundled(resId, 512)?.let { list.add(it) }
            }
        }
        return list
    }

    suspend fun saveReferenceBitmap(bitmap: Bitmap): Boolean = withContext(Dispatchers.IO) {
        try {
            val scaled = scaleBitmapDown(bitmap, MAX_DIM_PX)
            FileOutputStream(refFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (scaled !== bitmap) scaled.recycle()
            prefs.edit().putBoolean(KEY_CLEARED_BUNDLED, false).apply()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving developer reference bitmap", e)
            false
        }
    }

    suspend fun saveReferenceFromUri(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeAndRotateUri(uri) ?: return@withContext null
            val scaled = scaleBitmapDown(bitmap, MAX_DIM_PX)
            FileOutputStream(refFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (scaled !== bitmap) bitmap.recycle()
            prefs.edit().putBoolean(KEY_CLEARED_BUNDLED, false).apply()
            scaled
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving developer reference from URI", e)
            null
        }
    }

    suspend fun decodeFromUriForScan(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val raw = decodeAndRotateUri(uri) ?: return@withContext null
            val scaled = scaleBitmapDown(raw, MAX_DIM_PX)
            if (scaled !== raw) raw.recycle()
            scaled
        } catch (e: Exception) {
            Log.e(TAG, "Failed decoding URI bitmap for vision scan", e)
            null
        }
    }

    fun clearReference() {
        runCatching {
            if (refFile.exists()) refFile.delete()
        }
        prefs.edit().putBoolean(KEY_CLEARED_BUNDLED, true).apply()
    }

    fun restoreBundledDeveloper() {
        prefs.edit().putBoolean(KEY_CLEARED_BUNDLED, false).apply()
    }

    private fun decodeBundled(resId: Int, maxDim: Int): Bitmap? {
        return try {
            val raw = BitmapFactory.decodeResource(context.resources, resId) ?: return null
            val scaled = scaleBitmapDown(raw, maxDim)
            if (scaled !== raw) raw.recycle()
            scaled
        } catch (e: Exception) {
            Log.e(TAG, "Failed decoding bundled developer ref $resId", e)
            null
        }
    }

    private fun decodeAndRotateUri(uri: Uri): Bitmap? {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return null

        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        return if (rotation != 0f) rotateBitmap(raw, rotation) else raw
    }

    companion object {
        fun scaleBitmapDown(source: Bitmap, maxDimension: Int = MAX_DIM_PX): Bitmap {
            val longest = max(source.width, source.height)
            if (longest <= maxDimension) return source
            val ratio = maxDimension.toFloat() / longest.toFloat()
            val targetW = (source.width * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (source.height * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(source, targetW, targetH, true)
        }

        fun rotateBitmap(source: Bitmap, degrees: Float, mirrorHorizontal: Boolean = false): Bitmap {
            val matrix = Matrix().apply {
                if (degrees != 0f) postRotate(degrees)
                if (mirrorHorizontal) postScale(-1f, 1f)
            }
            return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }
    }
}

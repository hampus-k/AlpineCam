package com.alpinecam.data

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Size
import com.alpinecam.domain.ClipType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FoundFile(val uri: Uri, val pending: Boolean)

/** Allt som rör filerna i den delade mediemappen (MediaStore). */
class MediaStorage(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    fun collection(type: ClipType): Uri = when (type) {
        ClipType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ClipType.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }

    suspend fun exists(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.count > 0 } ?: false
        } catch (e: SecurityException) {
            // Filen finns men ägs inte längre av appen (t.ex. efter ominstallation).
            true
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    suspend fun rename(uri: Uri, newFileName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newFileName) }
            resolver.update(uri, values, null, null) > 0
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalStateException) {
            false
        }
    }

    suspend fun delete(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.delete(uri, null, null) > 0
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    /**
     * Letar upp en fil på namn och mapp, även om den fortfarande är markerad som pågående
     * (IS_PENDING). Används för att städa upp efter en krasch mitt i en inspelning.
     */
    suspend fun findIncludingPending(type: ClipType, fileName: String, relativePath: String): List<FoundFile> =
        withContext(Dispatchers.IO) {
            val collection = collection(type)
            val baseName = fileName.substringBeforeLast('.')
            val selection =
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
            val args = arrayOf("$baseName%", relativePath)
            val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_PENDING)
            val cursor = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val queryArgs = Bundle().apply {
                        putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                        putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                        putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                    }
                    resolver.query(collection, projection, queryArgs, null)
                } else {
                    @Suppress("DEPRECATION")
                    resolver.query(MediaStore.setIncludePending(collection), projection, selection, args, null)
                }
            } catch (e: SecurityException) {
                null
            }
            val result = mutableListOf<FoundFile>()
            cursor?.use {
                while (it.moveToNext()) {
                    result += FoundFile(Uri.withAppendedPath(collection, it.getLong(0).toString()), it.getInt(1) != 0)
                }
            }
            result
        }

    suspend fun thumbnail(uri: Uri, size: Size): Bitmap? = withContext(Dispatchers.IO) {
        try {
            resolver.loadThumbnail(uri, size, null)
        } catch (e: Exception) {
            null
        }
    }

    /** Filens storlek i byte, eller -1 om den inte går att läsa. */
    suspend fun size(uri: Uri): Long = withContext(Dispatchers.IO) {
        try {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        } catch (e: Exception) {
            -1L
        }
    }

    /** Ledigt utrymme i den delade lagringen, i byte. */
    fun freeBytes(): Long = try {
        @Suppress("DEPRECATION")
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes
    } catch (e: IllegalArgumentException) {
        -1L
    }

    companion object {
        const val LOW_STORAGE_BYTES = 2L * 1024 * 1024 * 1024
    }
}

package com.photoclean.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.photoclean.app.model.MediaItem
import com.photoclean.app.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 기기 안 썸네일만 메모리 캐시에 담아 표시한다. 네트워크 요청 없음.
 */
object ThumbnailCache {
    private const val MAX_DIM = 384
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(context: Context, uri: Uri, isVideo: Boolean): Bitmap? {
        val key = "$uri|${if (isVideo) "v" else "i"}"
        cache.get(key)?.let { return it }
        val bitmap = runCatching { decode(context, uri, isVideo) }.getOrNull() ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun decode(context: Context, uri: Uri, isVideo: Boolean): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val thumb = runCatching {
                resolver.loadThumbnail(uri, Size(MAX_DIM, MAX_DIM), null)
            }.getOrNull()
            if (thumb != null) return thumb
        }
        if (isVideo) {
            val mmr = MediaMetadataRetriever()
            return try {
                mmr.setDataSource(context, uri)
                mmr.getFrameAtTime(0L)
            } catch (_: Exception) {
                null
            } finally {
                runCatching { mmr.release() }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (maxOf(w, h) / sample > MAX_DIM) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}

@Composable
fun MediaThumb(
    item: MediaItem,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val p = LocalPalette.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = item.uriString) {
        value = withContext(Dispatchers.IO) {
            ThumbnailCache.load(context, item.uri, item.isVideo)?.asImageBitmap()
        }
    }
    Box(modifier = modifier.background(p.card2), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        } else {
            Icon(
                imageVector = if (item.isVideo) Icons.Rounded.Movie else Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = p.ink2,
                modifier = Modifier.fillMaxSize(0.35f)
            )
        }
    }
}

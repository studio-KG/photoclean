package com.photoclean.app.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.photoclean.app.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * MediaStore 에서 기기 안의 사진·동영상을 "읽기만" 한다.
 *
 * - 인터넷 권한이 없으므로 어떤 데이터도 기기 밖으로 나갈 수 없다.
 * - 위치(EXIF GPS)는 읽지 않는다.
 * - 휴지통(IS_TRASHED=1)에 이미 들어간 항목은 후보에서 제외한다.
 * - 실제 파일 크기(SIZE) · 해상도 · 촬영일시 · 폴더 경로를 그대로 사용한다(추정치 없음).
 */
class MediaScanner(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun scanAll(onProgress: (Int) -> Unit = {}): List<MediaItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<MediaItem>()
        out.addAll(queryImages(onProgress))
        out.addAll(queryVideos())
        onProgress(out.size)
        out.sortedByDescending { it.dateTakenMillis }
    }

    // -------------------------------------------------------------------------
    // 사진
    // -------------------------------------------------------------------------
    private fun queryImages(onProgress: (Int) -> Unit): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.Images.ImageColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projection.add(MediaStore.MediaColumns.DATA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projection.add(MediaStore.MediaColumns.IS_TRASHED)
        }

        val selection = buildSelection()
        try {
            resolver.query(
                collection,
                projection.toTypedArray(),
                selection,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndex(MediaStore.MediaColumns._ID)
                if (idCol < 0) return@use
                while (c.moveToNext()) {
                    val mediaId = c.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collection, mediaId)
                    var width = c.intOf(MediaStore.MediaColumns.WIDTH)
                    var height = c.intOf(MediaStore.MediaColumns.HEIGHT)
                    if (width <= 0 || height <= 0) {
                        val bounds = readImageBounds(contentUri)
                        if (bounds != null) {
                            width = bounds.first
                            height = bounds.second
                        }
                    }
                    val taken = c.longOf(MediaStore.Images.ImageColumns.DATE_TAKEN)
                    val added = c.longOf(MediaStore.MediaColumns.DATE_ADDED) * 1000L
                    val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        c.strOf(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else {
                        @Suppress("DEPRECATION")
                        c.strOf(MediaStore.MediaColumns.DATA)
                    }
                    out.add(
                        MediaItem(
                            id = "img_$mediaId",
                            uriString = contentUri.toString(),
                            displayName = c.strOf(MediaStore.MediaColumns.DISPLAY_NAME, "photo_$mediaId.jpg"),
                            sizeBytes = c.longOf(MediaStore.MediaColumns.SIZE),
                            width = width,
                            height = height,
                            dateTakenMillis = if (taken > 0L) taken else added,
                            bucketName = c.strOf(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME),
                            relativePath = path,
                            mimeType = c.strOf(MediaStore.MediaColumns.MIME_TYPE, "image/*"),
                            isVideo = false,
                            durationMillis = 0L,
                            mediaStoreId = mediaId
                        )
                    )
                    onProgress(out.size)
                }
            }
        } catch (_: SecurityException) {
            // 권한이 없는 미디어(예: 부분 허용에서 선택하지 않은 사진)는 조용히 건너뛴다.
        } catch (_: Exception) {
            // 쿼리 실패 시 빈 목록으로 계속 진행한다.
        }
        return out
    }

    // -------------------------------------------------------------------------
    // 동영상
    // -------------------------------------------------------------------------
    private fun queryVideos(): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.Video.VideoColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.Video.VideoColumns.DURATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projection.add(MediaStore.MediaColumns.DATA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projection.add(MediaStore.MediaColumns.IS_TRASHED)
        }

        val selection = buildSelection()
        try {
            resolver.query(
                collection,
                projection.toTypedArray(),
                selection,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndex(MediaStore.MediaColumns._ID)
                if (idCol < 0) return@use
                while (c.moveToNext()) {
                    val mediaId = c.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collection, mediaId)
                    val taken = c.longOf(MediaStore.Video.VideoColumns.DATE_TAKEN)
                    val added = c.longOf(MediaStore.MediaColumns.DATE_ADDED) * 1000L
                    val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        c.strOf(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else {
                        @Suppress("DEPRECATION")
                        c.strOf(MediaStore.MediaColumns.DATA)
                    }
                    out.add(
                        MediaItem(
                            id = "vid_$mediaId",
                            uriString = contentUri.toString(),
                            displayName = c.strOf(MediaStore.MediaColumns.DISPLAY_NAME, "video_$mediaId.mp4"),
                            sizeBytes = c.longOf(MediaStore.MediaColumns.SIZE),
                            width = c.intOf(MediaStore.MediaColumns.WIDTH),
                            height = c.intOf(MediaStore.MediaColumns.HEIGHT),
                            dateTakenMillis = if (taken > 0L) taken else added,
                            bucketName = c.strOf(MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME),
                            relativePath = path,
                            mimeType = c.strOf(MediaStore.MediaColumns.MIME_TYPE, "video/*"),
                            isVideo = true,
                            durationMillis = c.longOf(MediaStore.Video.VideoColumns.DURATION),
                            mediaStoreId = mediaId
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        return out
    }

    private fun buildSelection(): String {
        val parts = mutableListOf("${MediaStore.MediaColumns.SIZE} > 0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            parts.add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
        }
        return parts.joinToString(" AND ")
    }

    // -------------------------------------------------------------------------
    // 사진 선택(Photo Picker / 파일 선택)으로 가져온 URI
    // -------------------------------------------------------------------------
    suspend fun importUris(uris: List<Uri>): List<MediaItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<MediaItem>()
        uris.forEachIndexed { index, uri ->
            val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: guessMime(uri)
            val isVideo = mime.startsWith("video/")

            var name = "선택한_사진_${index + 1}"
            var size = 0L
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                    }
                }
            }

            // MediaStore 메타데이터(수정 시각·해상도)를 함께 읽는다. 제공자에 따라 없을 수 있다.
            var date = 0L
            var width = 0
            var height = 0
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(
                        MediaStore.MediaColumns.DATE_MODIFIED,
                        MediaStore.MediaColumns.WIDTH,
                        MediaStore.MediaColumns.HEIGHT
                    ),
                    null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val dm = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                        if (dm >= 0 && !c.isNull(dm)) date = c.getLong(dm) * 1000L
                        val wi = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                        if (wi >= 0 && !c.isNull(wi)) width = c.getInt(wi)
                        val hi = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                        if (hi >= 0 && !c.isNull(hi)) height = c.getInt(hi)
                    }
                }
            }

            if (!isVideo && (width <= 0 || height <= 0)) {
                val bounds = readImageBounds(uri)
                if (bounds != null) {
                    width = bounds.first
                    height = bounds.second
                }
            }
            if (size <= 0L) {
                size = runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length >= 0L) afd.length else 0L
                    } ?: 0L
                }.getOrDefault(0L)
            }

            out.add(
                MediaItem(
                    id = "pick_${index}_${uri.toString().hashCode().toUInt()}",
                    uriString = uri.toString(),
                    displayName = name,
                    sizeBytes = size,
                    width = width,
                    height = height,
                    dateTakenMillis = date,
                    bucketName = name.substringBeforeLast('.').substringAfterLast('/').substringAfterLast('\\'),
                    relativePath = uri.toString(),
                    mimeType = mime,
                    isVideo = isVideo,
                    durationMillis = 0L,
                    mediaStoreId = -1L
                )
            )
        }
        out
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------
    private fun readImageBounds(uri: Uri): Pair<Int, Int>? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }.getOrNull()

    private fun guessMime(uri: Uri): String {
        val lower = uri.toString().lowercase()
        return when {
            lower.contains(".mp4") || lower.contains(".mov") || lower.contains(".mkv") || lower.contains(".webm") -> "video/mp4"
            lower.contains(".png") -> "image/png"
            lower.contains(".webp") -> "image/webp"
            else -> "image/jpeg"
        }
    }

    private fun Cursor.longOf(name: String, default: Long = 0L): Long {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else default
    }

    private fun Cursor.intOf(name: String, default: Int = 0): Int {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) else default
    }

    private fun Cursor.strOf(name: String, default: String = ""): String {
        val idx = getColumnIndex(name)
        return if (idx >= 0 && !isNull(idx)) getString(idx) ?: default else default
    }
}

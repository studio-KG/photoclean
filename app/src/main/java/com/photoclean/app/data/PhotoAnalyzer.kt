package com.photoclean.app.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.photoclean.app.model.AnalysisResult
import com.photoclean.app.model.AnalysisSummary
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.GroupRole
import com.photoclean.app.model.MediaCandidate
import com.photoclean.app.model.MediaGroup
import com.photoclean.app.model.MediaItem
import com.photoclean.app.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/** 이미지 1장에서 뽑아낸 시각 특징(지각 해시·선명도·내용 해시). */
data class ImageFeatures(
    /** 64비트 dHash (8x8 비교 비트). 계산 실패 시 null */
    val dHash: Long? = null,
    /** 라플라시안 분산 (클수록 선명, 작을수록 흐릿) */
    val sharpness: Double? = null,
    /** SHA-256 내용 해시 — 크기·해상도가 같은 후보끼리만 계산한다 */
    val contentHash: String? = null
)

/**
 * 순수 판정 로직 (Android Bitmap 없이도 단위 테스트 가능).
 *
 * 규칙 요약
 *  ① 중복·연사 : 같은 내용 해시(완전 중복) 또는 "촬영시각 2초 이내 + 같은 해상도 + dHash 거리 ≤ 12" 로 그룹.
 *                 그룹에서 가장 선명한 1장을 '지킬 1장'으로 남기고, 나머지만 후보가 된다.
 *  ② 스크린샷  : 파일 이름·경로 키워드 또는 세로 비율(≥1.8, 높이 ≥1200px).
 *  ③ 흔들림    : 라플라시안 분산이 낮은 하위 구간 → '의심'으로만 표시. 자동 선택·자동 삭제 없음.
 *  ④ 대용량    : 동영상(≥80MB) 우선, 용량 내림차순. 큰 원본 사진(≥12MB)도 포함.
 *
 * 어떤 항목도 앱이 자동으로 '버리기'를 선택하지 않는다. 모든 후보는 스와이프에서 사용자가 결정한다.
 */
object PhotoAnalysisCore {

    const val BURST_WINDOW_MS = 2_000L
    const val BURST_HASH_MAX_DISTANCE = 12

    /** 이 값 미만이면서 하위 25% 안에 들면 '흔들림 의심' (256px 기준 라플라시안 분산) */
    const val BLUR_ABSOLUTE_THRESHOLD = 100.0
    /** 아주 심하게 뭉갠 사진은 백분위와 무관하게 의심으로 표시 */
    const val BLUR_HARD_THRESHOLD = 30.0
    const val BLUR_PERCENTILE_CUTOFF = 0.25
    const val MIN_IMAGES_FOR_PERCENTILE = 8

    const val LARGE_VIDEO_BYTES = 80L * 1024L * 1024L
    const val LARGE_IMAGE_BYTES = 12L * 1024L * 1024L

    private val SCREENSHOT_NAME_REGEX =
        Regex("(screenshot|스크린샷|screen[ _-]?shot|캡처|capture)", RegexOption.IGNORE_CASE)

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** 스크린샷으로 보이면 그 이유를, 아니면 null 을 돌려준다. */
    fun screenshotReason(item: MediaItem): String? {
        if (item.isVideo) return null
        val haystack = "${item.bucketName} ${item.relativePath} ${item.displayName}"
        if (SCREENSHOT_NAME_REGEX.containsMatchIn(haystack)) {
            return "파일 이름·경로가 스크린샷으로 보여요"
        }
        val longPortrait = item.width > 0 &&
            item.height.toDouble() >= item.width * 1.8 &&
            item.height >= 1200 &&
            !item.displayName.startsWith("IMG_", ignoreCase = true)
        if (longPortrait) {
            return "세로로 긴 화면 비율이라 스크린샷으로 보여요"
        }
        return null
    }

    fun looksLikeScreenshot(item: MediaItem): Boolean = screenshotReason(item) != null

    fun analyze(items: List<MediaItem>, features: Map<String, ImageFeatures>): AnalysisResult {
        val images = items.filter { !it.isVideo }
        val screenshotReasons = HashMap<String, String>()
        for (img in images) {
            screenshotReason(img)?.let { screenshotReasons[img.id] = it }
        }
        val screenshotIds: Set<String> = screenshotReasons.keys

        // 1) 선명도 분포 (전체 이미지 기준)
        val sharpnessById = HashMap<String, Double>()
        for (img in images) {
            features[img.id]?.sharpness?.let { sharpnessById[img.id] = it }
        }
        val sortedScores = sharpnessById.values.sorted()

        // 2) 중복·연사 그룹 (스크린샷 제외한 이미지)
        val pool = images.filter { it.id !in screenshotIds }
        val uf = UnionFind(pool.map { it.id })

        // 2-a) 완전 중복: 내용 해시가 같으면 같은 그룹
        pool.filter { !features[it.id]?.contentHash.isNullOrEmpty() }
            .groupBy { features.getValue(it.id).contentHash!! }
            .values
            .forEach { same ->
                if (same.size >= 2) {
                    for (i in 1 until same.size) uf.union(same.first().id, same[i].id)
                }
            }

        // 2-b) 연사·유사: 촬영 시각 2초 이내 + 같은 해상도 + dHash 거리 임계값 이하
        val timed = pool
            .filter { it.dateTakenMillis > 0L && features[it.id]?.dHash != null }
            .sortedBy { it.dateTakenMillis }
        for (i in timed.indices) {
            var j = i + 1
            while (j < timed.size && timed[j].dateTakenMillis - timed[i].dateTakenMillis <= BURST_WINDOW_MS) {
                val a = timed[i]
                val b = timed[j]
                val fa = features.getValue(a.id)
                val fb = features.getValue(b.id)
                if (sameResolution(a, b) &&
                    hammingDistance(fa.dHash!!, fb.dHash!!) <= BURST_HASH_MAX_DISTANCE
                ) {
                    uf.union(a.id, b.id)
                }
                j++
            }
        }

        val candidates = ArrayList<MediaCandidate>()
        val groups = LinkedHashMap<String, MediaGroup>()
        val groupMemberIds = HashSet<String>()
        var groupCounter = 0

        val clusters = pool.groupBy { uf.find(it.id) }.values.filter { it.size >= 2 }
        for (members in clusters) {
            val keeper = pickKeeper(members, features)
            val groupId = "grp_${groupCounter++}"
            val hashes = members.mapNotNull { features[it.id]?.contentHash }.distinct()
            val exact = hashes.size == 1 && members.all { !features[it.id]?.contentHash.isNullOrEmpty() }
            val orderedMembers = members.sortedWith(
                compareBy<MediaItem> { it.dateTakenMillis }.thenBy { it.id }
            )
            groups[groupId] = MediaGroup(
                id = groupId,
                keeperId = keeper.id,
                items = orderedMembers,
                exactDuplicate = exact
            )
            for (m in members) {
                groupMemberIds.add(m.id)
                if (m.id == keeper.id) continue
                candidates.add(
                    MediaCandidate(
                        item = m,
                        category = CleanCategory.DUPLICATE,
                        why = buildDuplicateWhy(m, keeper, members, features),
                        groupId = groupId,
                        groupRole = GroupRole.EXTRA,
                        sharpness = features[m.id]?.sharpness
                    )
                )
            }
        }

        // 3) 흔들림 '의심' — 그룹에 속하지 않은 이미지만. 자동 선택 없음.
        for (img in images) {
            if (img.id in screenshotIds || img.id in groupMemberIds) continue
            val score = features[img.id]?.sharpness ?: continue
            val pct = percentileOf(score, sortedScores)
            val relativeSuspect = sortedScores.size >= MIN_IMAGES_FOR_PERCENTILE &&
                pct <= BLUR_PERCENTILE_CUTOFF
            val hardSuspect = score < BLUR_HARD_THRESHOLD
            if (score < BLUR_ABSOLUTE_THRESHOLD && (relativeSuspect || hardSuspect)) {
                val pctLabel = (pct * 100.0).toInt().coerceIn(1, 99)
                candidates.add(
                    MediaCandidate(
                        item = img,
                        category = CleanCategory.BLURRY,
                        why = "선명도가 낮아 흔들림이 의심돼요 (하위 ${pctLabel}%) · 자동 선택은 하지 않았어요",
                        sharpness = score,
                        sharpnessPercentile = pct
                    )
                )
            }
        }

        // 4) 스크린샷
        for (img in images) {
            val reason = screenshotReasons[img.id] ?: continue
            candidates.add(
                MediaCandidate(
                    item = img,
                    category = CleanCategory.SCREENSHOT,
                    why = reason
                )
            )
        }

        // 5) 대용량 파일 — 아직 어떤 카테고리에도 속하지 않은 항목만
        val assignedIds = HashSet<String>()
        candidates.forEach { assignedIds.add(it.item.id) }
        assignedIds.addAll(groupMemberIds)
        assignedIds.addAll(screenshotIds)

        val large = ArrayList<MediaItem>()
        for (item in items) {
            if (item.id in assignedIds) continue
            if (item.isVideo) {
                if (item.sizeBytes >= LARGE_VIDEO_BYTES) large.add(item)
            } else {
                if (item.sizeBytes >= LARGE_IMAGE_BYTES) large.add(item)
            }
        }
        // 동영상을 먼저, 각각 용량 내림차순
        large.sortWith(
            compareByDescending<MediaItem> { it.isVideo }.thenByDescending { it.sizeBytes }
        )
        for (item in large) {
            val why = if (item.isVideo) {
                val dur = if (item.durationMillis > 0L) " · ${Formatters.duration(item.durationMillis)}" else ""
                "동영상 ${Formatters.bytes(item.sizeBytes)}$dur · 큰 동영상이에요"
            } else {
                "${Formatters.bytes(item.sizeBytes)} · ${LARGE_IMAGE_BYTES / (1024L * 1024L)}MB가 넘는 큰 원본 사진이에요"
            }
            candidates.add(
                MediaCandidate(
                    item = item,
                    category = CleanCategory.LARGE,
                    why = why
                )
            )
        }

        // 정렬: 카테고리 순서(중복→스크린샷→흔들림→대용량) → 용량 내림차순
        val order = CleanCategory.displayOrder.withIndex().associate { it.value to it.index }
        val sorted = candidates.sortedWith(
            compareBy<MediaCandidate> { order.getValue(it.category) }
                .thenByDescending { it.item.sizeBytes }
                .thenBy { it.item.dateTakenMillis }
                .thenBy { it.item.id }
        )
        return AnalysisSummary.summarize(items, sorted, groups)
    }

    /** 그룹에서 '지킬 1장'을 고른다: 가장 선명한 사진 → 큰 파일 → 먼저 찍은 사진. */
    fun pickKeeper(members: List<MediaItem>, features: Map<String, ImageFeatures>): MediaItem =
        members.sortedWith(
            compareByDescending<MediaItem> { features[it.id]?.sharpness ?: -1.0 }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.dateTakenMillis }
                .thenBy { it.id }
        ).first()

    private fun buildDuplicateWhy(
        item: MediaItem,
        keeper: MediaItem,
        members: List<MediaItem>,
        features: Map<String, ImageFeatures>
    ): String {
        val itemHash = features[item.id]?.contentHash
        val keeperHash = features[keeper.id]?.contentHash
        if (itemHash != null && itemHash == keeperHash) {
            return "원본과 내용이 완전히 같은 사본이에요"
        }
        val sameMoment = members.any { other -> other.id != item.id && isSameMoment(other, item) }
        val itemSharp = features[item.id]?.sharpness
        val keeperSharp = features[keeper.id]?.sharpness
        return if (sameMoment) {
            buildString {
                append("같은 순간에 찍은 ${members.size}장 중 한 장 · 구도가 비슷해요")
                if (itemSharp != null && keeperSharp != null && keeperSharp > 0.0 &&
                    itemSharp < keeperSharp * 0.7
                ) {
                    append(" · 선명도가 더 낮아요")
                }
            }
        } else {
            "해상도와 모습이 비슷한 사본으로 보여요"
        }
    }

    private fun isSameMoment(a: MediaItem, b: MediaItem): Boolean {
        if (a.dateTakenMillis <= 0L || b.dateTakenMillis <= 0L) return false
        return abs(a.dateTakenMillis - b.dateTakenMillis) <= BURST_WINDOW_MS
    }

    private fun sameResolution(a: MediaItem, b: MediaItem): Boolean =
        a.width > 0 && a.height > 0 && a.width == b.width && a.height == b.height

    /** value 이하인 점수의 비율 (0..1) */
    private fun percentileOf(value: Double, sortedAscending: List<Double>): Double {
        if (sortedAscending.isEmpty()) return 1.0
        var count = 0
        for (s in sortedAscending) if (s <= value) count++
        return count.toDouble() / sortedAscending.size
    }

    private class UnionFind(ids: List<String>) {
        private val parent = HashMap<String, String>(ids.size)

        init {
            ids.forEach { parent[it] = it }
        }

        fun find(x: String): String {
            var root = x
            while (parent.getValue(root) != root) root = parent.getValue(root)
            var cur = x
            while (parent.getValue(cur) != root) {
                val next = parent.getValue(cur)
                parent[cur] = root
                cur = next
            }
            return root
        }

        fun union(a: String, b: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }
    }
}

/**
 * 실제 기기에서 PhotoAnalyzer 가 하는 일:
 *  1. 이미지를 작게 디코딩해 64비트 dHash 와 라플라시안 분산(선명도)을 계산
 *  2. 크기+해상도가 같은 묶음에 대해서만 SHA-256 내용 해시를 계산
 *  3. [PhotoAnalysisCore.analyze] 로 판정
 *
 * 모든 작업은 Dispatchers.IO 에서 한 장씩 처리하고 Bitmap 을 즉시 recycle 한다.
 */
class PhotoAnalyzer(private val resolver: ContentResolver) {

    suspend fun analyze(
        items: List<MediaItem>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): AnalysisResult = withContext(Dispatchers.IO) {
        val images = items.filter { !it.isVideo }
        val features = HashMap<String, ImageFeatures>()
        var done = 0
        for (item in images) {
            coroutineContext.ensureActive()
            features[item.id] = runCatching { readFeatures(item) }.getOrElse { ImageFeatures() }
            done++
            if (done % 3 == 0 || done == images.size) onProgress(done, images.size)
        }

        // 완전 중복 판별용 내용 해시: 크기+해상도가 같은 묶음만 (불필요한 파일 읽기 최소화)
        val buckets = images
            .filter { !PhotoAnalysisCore.looksLikeScreenshot(it) }
            .groupBy { "${it.sizeBytes}:${it.width}x${it.height}" }
        for (bucket in buckets.values) {
            if (bucket.size < 2) continue
            for (item in bucket) {
                coroutineContext.ensureActive()
                val hash = runCatching { sha256(item.uri) }.getOrNull() ?: continue
                val cur = features[item.id] ?: ImageFeatures()
                features[item.id] = cur.copy(contentHash = hash)
            }
        }

        onProgress(images.size, images.size)
        PhotoAnalysisCore.analyze(items, features)
    }

    private fun readFeatures(item: MediaItem): ImageFeatures {
        val bitmap = decodeSampled(item.uri, FEATURE_MAX_DIM) ?: return ImageFeatures()
        return try {
            ImageFeatures(
                dHash = computeDHash(bitmap),
                sharpness = computeLaplacianVariance(bitmap)
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeSampled(uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val big = maxOf(bounds.outWidth, bounds.outHeight)
        while (big / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** 영역 평균(박스 필터)으로 회색조 리사이즈. 반환값은 0..255 밝기. */
    private fun resizeGrayscale(src: Bitmap, outW: Int, outH: Int): IntArray {
        val sw = src.width
        val sh = src.height
        val pixels = IntArray(sw * sh)
        src.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val gray = IntArray(sw * sh)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            gray[i] = (r * 299 + g * 587 + b * 114) / 1000
        }
        val out = IntArray(outW * outH)
        for (oy in 0 until outH) {
            val y0 = oy * sh / outH
            val y1 = maxOf(y0 + 1, (oy + 1) * sh / outH).coerceAtMost(sh)
            for (ox in 0 until outW) {
                val x0 = ox * sw / outW
                val x1 = maxOf(x0 + 1, (ox + 1) * sw / outW).coerceAtMost(sw)
                var sum = 0
                var n = 0
                for (y in y0 until y1) {
                    val row = y * sw
                    for (x in x0 until x1) {
                        sum += gray[row + x]
                        n++
                    }
                }
                out[oy * outW + ox] = if (n > 0) sum / n else 0
            }
        }
        return out
    }

    /** 9x8 회색조에서 가로 인접 픽셀 비교 → 64비트 dHash */
    private fun computeDHash(bitmap: Bitmap): Long {
        val w = 9
        val h = 8
        val g = resizeGrayscale(bitmap, w, h)
        var hash = 0L
        var bit = 0
        for (y in 0 until h) {
            for (x in 0 until w - 1) {
                val left = g[y * w + x]
                val right = g[y * w + x + 1]
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    /** 4이웃 라플라시안 응답의 분산 (클수록 선명) */
    private fun computeLaplacianVariance(bitmap: Bitmap): Double {
        val big = maxOf(bitmap.width, bitmap.height)
        val scale = if (big > FEATURE_MAX_DIM) FEATURE_MAX_DIM.toFloat() / big else 1f
        val w = maxOf(3, (bitmap.width * scale).toInt())
        val h = maxOf(3, (bitmap.height * scale).toInt())
        val g = resizeGrayscale(bitmap, w, h)
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val c = g[y * w + x]
                val lap = (4 * c -
                    g[(y - 1) * w + x] -
                    g[(y + 1) * w + x] -
                    g[y * w + x - 1] -
                    g[y * w + x + 1]).toDouble()
                sum += lap
                sumSq += lap * lap
                n++
            }
        }
        if (n == 0) return 0.0
        val mean = sum / n
        return (sumSq / n - mean * mean).coerceAtLeast(0.0)
    }

    private fun sha256(uri: Uri): String? {
        val md = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
            val digest = md.digest()
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) sb.append(String.format(Locale.US, "%02x", b))
            return sb.toString()
        }
        return null
    }

    companion object {
        /** 특징 계산용으로 디코딩하는 최대 변 길이(px). 메모리를 작게 유지한다. */
        private const val FEATURE_MAX_DIM = 256
    }
}

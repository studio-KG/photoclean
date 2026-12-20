package com.photoclean.app.model

import android.net.Uri
import com.photoclean.app.util.Formatters

/**
 * 기기 안 사진/동영상 1개. MediaStore 에서 읽은 "실제" 메타데이터만 담는다.
 * - 위치 정보(EXIF GPS)는 읽지 않는다.
 * - URI 는 문자열로 보관해 스냅샷(JSON) 저장과 단위 테스트를 단순하게 한다.
 */
data class MediaItem(
    val id: String,
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateTakenMillis: Long,
    val bucketName: String,
    val relativePath: String,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMillis: Long = 0L,
    val mediaStoreId: Long = -1L
) {
    val uri: Uri get() = Uri.parse(uriString)

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "해상도 정보 없음"
}

/** 정리 후보 4개 카테고리 (프로토타입 KIND 와 1:1 대응) */
enum class CleanCategory(
    val key: String,
    val label: String,
    val description: String
) {
    DUPLICATE("dup", "중복·연사", "비슷하거나 똑같은 사진"),
    SCREENSHOT("shot", "스크린샷", "화면을 캡처한 이미지"),
    BLURRY("blur", "흔들림·저화질", "어둡거나 흔들린 사진"),
    LARGE("big", "대용량 파일", "큰 동영상·원본 사진");

    companion object {
        val displayOrder: List<CleanCategory> = listOf(DUPLICATE, SCREENSHOT, BLURRY, LARGE)

        fun fromKey(key: String?): CleanCategory? =
            entries.firstOrNull { it.key == key || it.name == key }
    }
}

enum class GroupRole { KEEPER, EXTRA }

/**
 * 스와이프 검토 대상 "후보" 1개.
 * 자동 선택·자동 삭제는 없다. 이 목록도 "후보"일 뿐이며 사용자가 결정해야만 휴지통 목록에 담긴다.
 */
data class MediaCandidate(
    val item: MediaItem,
    val category: CleanCategory,
    val why: String,
    val groupId: String? = null,
    val groupRole: GroupRole? = null,
    val sharpness: Double? = null,
    /** 0..1, 전체 이미지 중 선명도가 낮은 순위(낮을수록 흐릿함). '의심' 표시용 참고값 */
    val sharpnessPercentile: Double? = null
)

/** 같은 순간(연사)·같은 내용(완전 중복)으로 묶인 그룹. 지킬 1장(keeperId)은 후보에서 제외된다. */
data class MediaGroup(
    val id: String,
    val keeperId: String,
    val items: List<MediaItem>,
    val exactDuplicate: Boolean
)

data class CategorySummary(
    val category: CleanCategory,
    val count: Int,
    val bytes: Long
)

data class AnalysisResult(
    val items: List<MediaItem>,
    val candidates: List<MediaCandidate>,
    val groups: Map<String, MediaGroup>,
    val categorySummaries: List<CategorySummary>,
    val candidateCount: Int,
    val candidateBytes: Long,
    val totalBytes: Long,
    val imageCount: Int,
    val videoCount: Int,
    val insight: String?
) {
    val candidatesByCategory: Map<CleanCategory, List<MediaCandidate>>
        get() = candidates.groupBy { it.category }
}

enum class Decision(val key: String) {
    KEEP("keep"),
    TRASH("trash");

    companion object {
        fun fromKey(key: String?): Decision? = entries.firstOrNull { it.key == key }
    }
}

enum class Stage { SCAN, SWIPE, TRASH, RECEIPT }

/** 분석 결과의 요약·인사이트 문구. 스냅샷 복원에서도 같은 계산을 재사용한다. */
object AnalysisSummary {
    private const val MB = 1024L * 1024L

    fun summarize(
        items: List<MediaItem>,
        candidates: List<MediaCandidate>,
        groups: Map<String, MediaGroup>
    ): AnalysisResult {
        val summaries = CleanCategory.displayOrder.map { cat ->
            val list = candidates.filter { it.category == cat }
            CategorySummary(
                category = cat,
                count = list.size,
                bytes = list.sumOf { it.item.sizeBytes }
            )
        }
        val candidateBytes = candidates.sumOf { it.item.sizeBytes }
        val totalBytes = items.sumOf { it.sizeBytes }

        val topVideos = items.filter { it.isVideo }.sortedByDescending { it.sizeBytes }.take(3)
        val videoBytes = topVideos.sumOf { it.sizeBytes }
        val photoCandidateBytes = candidates.filter { !it.item.isVideo }.sumOf { it.item.sizeBytes }

        val insight: String? = when {
            candidates.isEmpty() -> null
            topVideos.isNotEmpty() && videoBytes > photoCandidateBytes && videoBytes >= 50 * MB ->
                "가장 큰 건 동영상 ${topVideos.size}개(${Formatters.bytes(videoBytes)})예요. " +
                    "사진만 지우면 ${Formatters.bytes(photoCandidateBytes)}도 안 줄어요."
            else -> {
                val biggest = summaries.maxByOrNull { it.bytes }
                if (biggest != null && biggest.bytes > 0L) {
                    "${biggest.category.label}에서 가장 많이 찾았어요 · ${Formatters.bytes(biggest.bytes)}"
                } else {
                    null
                }
            }
        }

        return AnalysisResult(
            items = items,
            candidates = candidates,
            groups = groups,
            categorySummaries = summaries,
            candidateCount = candidates.size,
            candidateBytes = candidateBytes,
            totalBytes = totalBytes,
            imageCount = items.count { !it.isVideo },
            videoCount = items.count { it.isVideo },
            insight = insight
        )
    }
}

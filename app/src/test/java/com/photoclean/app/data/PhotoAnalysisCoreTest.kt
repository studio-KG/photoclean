package com.photoclean.app.data

import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.GroupRole
import com.photoclean.app.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 순수 판정 로직 테스트 (JVM 단위 테스트, Android 기기 불필요).
 * 실행: ./gradlew testDebugUnitTest
 */
class PhotoAnalysisCoreTest {

    private fun item(
        id: String,
        sizeBytes: Long = 1_000_000,
        width: Int = 4032,
        height: Int = 3024,
        dateMillis: Long = 1_700_000_000_000L,
        name: String = "IMG_$id.jpg",
        bucket: String = "Camera",
        path: String = "DCIM/Camera/",
        isVideo: Boolean = false,
        durationMillis: Long = 0L
    ) = MediaItem(
        id = id,
        uriString = "content://test/$id",
        displayName = name,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        dateTakenMillis = dateMillis,
        bucketName = bucket,
        relativePath = path,
        mimeType = if (isVideo) "video/mp4" else "image/jpeg",
        isVideo = isVideo,
        durationMillis = durationMillis
    )

    private fun dHashFromDistance(base: Long, bit: Int): Long =
        if (bit < 0) base else base xor (1L shl bit)

    @Test
    fun hammingDistance_countsDifferentBits() {
        assertEquals(0, PhotoAnalysisCore.hammingDistance(0b1010L, 0b1010L))
        assertEquals(1, PhotoAnalysisCore.hammingDistance(0b1010L, 0b1000L))
        assertEquals(4, PhotoAnalysisCore.hammingDistance(0b1010L, 0b0101L))
        assertEquals(64, PhotoAnalysisCore.hammingDistance(0L, -1L))
    }

    @Test
    fun screenshot_detectedByFileNameAndPath() {
        val byName = item("a", name = "Screenshot_20261219_101010.png", bucket = "Pictures", path = "Pictures/")
        assertTrue(PhotoAnalysisCore.looksLikeScreenshot(byName))

        val byPath = item("b", name = "capture_01.png", path = "DCIM/Screenshots/")
        assertTrue(PhotoAnalysisCore.looksLikeScreenshot(byPath))

        val normal = item("c", name = "IMG_20261219_101010.jpg")
        assertFalse(PhotoAnalysisCore.looksLikeScreenshot(normal))
    }

    @Test
    fun screenshot_detectedByLongPortraitRatio() {
        val longPortrait = item("p", width = 1080, height = 2400, name = "photo_1.png")
        assertTrue(PhotoAnalysisCore.looksLikeScreenshot(longPortrait))

        // 카메라 기본 파일명(IMG_)은 비율만으로 스크린샷이라 하지 않는다.
        val camera = item("q", width = 1080, height = 2400, name = "IMG_0001.jpg")
        assertFalse(PhotoAnalysisCore.looksLikeScreenshot(camera))

        // 1.8 미만 비율은 제외
        val ratio = item("r", width = 1080, height = 1900, name = "photo_2.png")
        assertFalse(PhotoAnalysisCore.looksLikeScreenshot(ratio))
    }

    @Test
    fun burstGroup_keepsSharpestAndMarksExtrasAsCandidates() {
        val t = 1_700_000_000_000L
        val a = item("a", dateMillis = t, sizeBytes = 3_000_000)
        val b = item("b", dateMillis = t + 800, sizeBytes = 3_100_000)
        val c = item("c", dateMillis = t + 1_600, sizeBytes = 2_900_000)
        val features = mapOf(
            "a" to ImageFeatures(dHash = 0b1010L, sharpness = 50.0),
            "b" to ImageFeatures(dHash = 0b1010L xor 1L, sharpness = 800.0),  // 가장 선명 → keeper
            "c" to ImageFeatures(dHash = 0b1010L xor 3L, sharpness = 120.0)
        )

        val result = PhotoAnalysisCore.analyze(listOf(a, b, c), features)

        assertEquals(1, result.groups.size)
        val group = result.groups.values.first()
        assertEquals("b", group.keeperId)
        assertEquals(3, group.items.size)

        // keeper 는 후보에서 제외, 나머지 2장만 중복·연사 후보
        val dupes = result.candidates.filter { it.category == CleanCategory.DUPLICATE }
        assertEquals(2, dupes.size)
        assertTrue(dupes.all { it.groupRole == GroupRole.EXTRA })
        assertTrue(dupes.none { it.item.id == "b" })
        assertEquals(setOf("a", "c"), dupes.map { it.item.id }.toSet())
    }

    @Test
    fun burstGroup_doesNotLinkPhotosBeyondTwoSecondsOrDifferentResolution() {
        val t = 1_700_000_000_000L
        val a = item("a", dateMillis = t)
        val b = item("b", dateMillis = t + 2_500) // 2.5초 뒤 → 연사 아님
        val c = item("c", dateMillis = t + 1_000, width = 3024, height = 3024) // 해상도 다름
        val features = mapOf(
            "a" to ImageFeatures(dHash = 7L, sharpness = 500.0),
            "b" to ImageFeatures(dHash = 7L, sharpness = 500.0),
            "c" to ImageFeatures(dHash = 7L, sharpness = 500.0)
        )

        val result = PhotoAnalysisCore.analyze(listOf(a, b, c), features)
        assertTrue(result.groups.isEmpty())
        assertTrue(result.candidates.none { it.category == CleanCategory.DUPLICATE })
    }

    @Test
    fun exactDuplicate_groupsByContentHashAndKeepsOne() {
        val t = 1_700_000_000_000L
        val a = item("a", sizeBytes = 2_000_000, dateMillis = t)
        val b = item("b", sizeBytes = 2_000_000, dateMillis = t - 86_400_000, name = "IMG_copy.jpg")
        val features = mapOf(
            "a" to ImageFeatures(dHash = 1L, sharpness = 400.0, contentHash = "abc"),
            "b" to ImageFeatures(dHash = 2L, sharpness = 300.0, contentHash = "abc")
        )

        val result = PhotoAnalysisCore.analyze(listOf(a, b), features)
        assertEquals(1, result.groups.size)
        val group = result.groups.values.first()
        assertTrue(group.exactDuplicate)
        assertEquals("a", group.keeperId) // 더 선명한 쪽(400)이 keeper
        val dupes = result.candidates.filter { it.category == CleanCategory.DUPLICATE }
        assertEquals(1, dupes.size)
        assertEquals("b", dupes.first().item.id)
        assertTrue(dupes.first().why.contains("완전히 같은"))
    }

    @Test
    fun blurry_isOnlySuspectedFromBottomSharpeness_andNeverAutoSelected() {
        // 9장: 8장은 선명(500~900), 1장만 아주 흐림(10)
        val items = (0 until 9).map { i ->
            item("i$i", dateMillis = 1_700_000_000_000L + i * 60_000L)
        }
        val features = items.associate { it.id to ImageFeatures(dHash = it.id.hashCode().toLong(), sharpness = 500.0 + it.id.hashCode() % 400) }.toMutableMap()
        features["i8"] = ImageFeatures(dHash = 99L, sharpness = 10.0)

        val result = PhotoAnalysisCore.analyze(items, features)
        val blurry = result.candidates.filter { it.category == CleanCategory.BLURRY }
        assertEquals(listOf("i8"), blurry.map { it.item.id })
        assertTrue(blurry.first().why.contains("의심"))
        // 후보는 "제안"일 뿐 — 결과에 자동 선택/삭제 같은 상태는 없다. 후보가 아니면 아무 영향 없음.
        assertEquals(1, result.candidateCount)
    }

    @Test
    fun largeVideos_areSortedBySizeDescending_andListedFirst() {
        val vSmall = item("v1", sizeBytes = 90L * 1024 * 1024, isVideo = true, durationMillis = 65_000L, name = "small.mp4", bucket = "Movies", path = "Movies/")
        val vBig = item("v2", sizeBytes = 500L * 1024 * 1024, isVideo = true, durationMillis = 3_661_000L, name = "big.mp4", bucket = "Movies", path = "Movies/")
        val vTiny = item("v3", sizeBytes = 5L * 1024 * 1024, isVideo = true, name = "tiny.mp4", bucket = "Movies", path = "Movies/")
        val hugeImage = item("p1", sizeBytes = 15L * 1024 * 1024, width = 8000, height = 6000, name = "IMG_huge.jpg")
        val features = mapOf(
            "p1" to ImageFeatures(dHash = 5L, sharpness = 600.0)
        )

        val result = PhotoAnalysisCore.analyze(listOf(vSmall, vBig, vTiny, hugeImage), features)
        val large = result.candidates.filter { it.category == CleanCategory.LARGE }
        assertEquals(listOf("v2", "v1", "p1"), large.map { it.item.id })
        assertTrue(result.categorySummaries.first { it.category == CleanCategory.LARGE }.count == 3)
        // 5MB 동영상은 후보 아님
        assertTrue(result.candidates.none { it.item.id == "v3" })
    }

    @Test
    fun screenshot_takesPriority_andLargeVideoInsightMentionsVideo() {
        val shot = item("s1", width = 1080, height = 2400, name = "Screenshot_1.png", sizeBytes = 14L * 1024 * 1024)
        val v1 = item("v1", sizeBytes = 600L * 1024 * 1024, isVideo = true, name = "a.mp4")
        val v2 = item("v2", sizeBytes = 600L * 1024 * 1024, isVideo = true, name = "b.mp4")
        val features = mapOf("s1" to ImageFeatures(dHash = 1L, sharpness = 500.0))

        val result = PhotoAnalysisCore.analyze(listOf(shot, v1, v2), features)
        val shotCandidates = result.candidates.filter { it.category == CleanCategory.SCREENSHOT }
        assertEquals(listOf("s1"), shotCandidates.map { it.item.id })
        assertEquals(0, result.candidates.count { it.category == CleanCategory.LARGE && it.item.id == "s1" })
        assertNotNull(result.insight)
        assertTrue(result.insight!!.contains("동영상"))
    }
}

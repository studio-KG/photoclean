package com.photoclean.app.data

import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/**
 * 삭제는 항상 OS 확인창을 거친다. 앱은 어떤 파일도 직접 지우지 않는다.
 *
 *  - Android 11+(API 30+) : MediaStore.createTrashRequest(30일 휴지통)
 *                           MediaStore.createDeleteRequest(영구 삭제 — "지금 바로 공간 비우기" 전용)
 *  - Android 10 이하      : 시스템 휴지통 API가 없다.
 *                           ContentResolver.delete 시도 → 시스템이 거부(RecoverableSecurityException 등)하면
 *                           실패로 집계해 사용자에게 정직하게 알린다.
 *
 * 자동 삭제·사전 체크 0개: 이 클래스는 UI 에서 사용자가 "1.4초 길게 누르기"를 마쳤을 때만 호출된다.
 */
class SafeDeleteManager(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    /** OS 휴지통(30일 보관) 요청을 만들 수 있는지 */
    fun canUseTrash(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /**
     * OS 휴지통으로 보내기 요청 (Android 11+).
     * 시스템 확인창이 뜨고, 사용자가 확인해야만 실제로 휴지통으로 옮겨진다.
     */
    fun createTrashRequest(uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                val pending = MediaStore.createTrashRequest(resolver, uris, true)
                pending.intentSender
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    /**
     * OS 영구 삭제 요청 (Android 11+).
     * 휴지통을 거치지 않고 완전히 지운다. 반드시 앱 자체 확인 대화상자("이 단계는 되돌릴 수 없어요") 뒤에만 호출한다.
     */
    fun createDeleteRequest(uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                val pending = MediaStore.createDeleteRequest(resolver, uris)
                pending.intentSender
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    /**
     * Android 10 이하의 대체 경로. 시스템 휴지통이 없으므로 영구 삭제만 시도한다.
     * 시스템 확인이 필요한 항목(SecurityException)은 삭제하지 않고 실패로 집계한다.
     */
    fun deleteWithoutTrash(uris: List<Uri>): LegacyDeleteResult {
        var deleted = 0
        var failed = 0
        for (uri in uris) {
            try {
                val rows = resolver.delete(uri, null, null)
                if (rows > 0) deleted++ else failed++
            } catch (_: SecurityException) {
                failed++
            } catch (_: Exception) {
                failed++
            }
        }
        return LegacyDeleteResult(deleted = deleted, failed = failed)
    }

    data class LegacyDeleteResult(val deleted: Int, val failed: Int)
}

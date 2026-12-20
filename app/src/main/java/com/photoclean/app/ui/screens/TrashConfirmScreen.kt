package com.photoclean.app.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.photoclean.app.AppState
import com.photoclean.app.data.SafeDeleteManager
import com.photoclean.app.model.MediaCandidate
import com.photoclean.app.ui.components.GhostButton
import com.photoclean.app.ui.components.MediaThumb
import com.photoclean.app.ui.components.SectionCard
import com.photoclean.app.ui.theme.LocalPalette
import com.photoclean.app.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 휴지통 검토 — 삭제 3단계 중 2단계(1차 확인).
 *
 *  - 담은 항목을 썸네일 그리드로 전부 보여준다 (숫자만 보여주지 않는다)
 *  - 항목별 "살리기" / "모두 살리기"
 *  - 확정은 "1.4초 길게 누르기" — 실수로 눌러 삭제되는 경로를 물리적으로 차단
 *  - 확정하면 OS 의 MediaStore.createTrashRequest 확인창(3단계)이 한 번 더 뜬다
 */
@Composable
fun TrashConfirmScreen(
    state: AppState,
    safeDelete: SafeDeleteManager,
    onRestoreItem: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onBackToSwipe: () -> Unit,
    onTrashConfirmed: (permanentlyDeleted: Boolean) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val trashed = state.trashed
    val uris = remember(trashed) { trashed.map { it.item.uri } }
    val canTrash = safeDelete.canUseTrash()
    val scope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onTrashConfirmed(false)
        } else {
            onMessage("OS 확인이 취소됐어요. 아무것도 삭제되지 않았어요.")
        }
    }

    fun confirmAction() {
        if (trashed.isEmpty()) return
        if (canTrash) {
            val sender = safeDelete.createTrashRequest(uris)
            if (sender == null) {
                onMessage("시스템 휴지통 요청을 만들지 못했어요. 잠시 후 다시 시도해 주세요.")
                return
            }
            try {
                launcher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (e: Exception) {
                onMessage("시스템 확인창을 열지 못했어요: ${e.message ?: "알 수 없는 오류"}")
            }
        } else {
            // Android 10 이하: 시스템 휴지통 API 없음 → 영구 삭제만 시도한다.
            scope.launch {
                val res = withContext(Dispatchers.IO) { safeDelete.deleteWithoutTrash(uris) }
                if (res.failed == 0 && res.deleted > 0) {
                    onTrashConfirmed(true)
                } else {
                    onMessage(
                        "이 기기에서는 ${res.deleted}장만 지웠어요. ${res.failed}장은 시스템 확인이 필요해 지우지 못했어요. " +
                            "갤러리 앱에서 직접 삭제해 주세요."
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text("휴지통 검토", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
        Spacer(Modifier.height(2.dp))
        Text(
            "한 번 더 확인하세요. 여기서 살리기를 누르면 원래대로 돌아가요.",
            fontSize = 12.5.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(10.dp))

        if (trashed.isEmpty()) {
            SectionCard {
                Text("담아둔 사진이 없어요", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "스와이프에서 '버리기'를 눌러 후보를 담아 주세요.",
                    fontSize = 13.sp,
                    color = p.ink2
                )
                Spacer(Modifier.height(14.dp))
                GhostButton("스와이프로 돌아가기", onClick = onBackToSwipe)
            }
        } else {
            // ---- 요약 ----
            SectionCard(padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (number, unit) = Formatters.bytesSplit(state.trashedBytes)
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(number, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
                        Spacer(Modifier.width(2.dp))
                        Text(unit, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "비울 후보 용량",
                            fontSize = 11.5.sp,
                            color = p.ink2,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            Formatters.count(trashed.size),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = p.ink
                        )
                        Text(
                            if (canTrash) "휴지통으로 이동 예정" else "영구 삭제 예정",
                            fontSize = 11.sp,
                            color = p.ink2
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            // ---- 썸네일 그리드 (전부 노출) ----
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(trashed, key = { it.item.id }) { candidate ->
                    TrashCell(
                        candidate = candidate,
                        onRestore = { onRestoreItem(candidate.item.id) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (!canTrash) {
                Text(
                    "이 기기(Android 10 이하)는 시스템 휴지통이 없어요. 확인하면 영구 삭제되고 되돌릴 수 없어요.",
                    fontSize = 11.5.sp,
                    color = p.danger,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(6.dp))
            }

            // ---- 1.4초 길게 누르기 확정 버튼 ----
            HoldToConfirmButton(
                text = if (canTrash) {
                    "${Formatters.bytes(state.trashedBytes)} 휴지통으로 보내기"
                } else {
                    "${Formatters.bytes(state.trashedBytes)} 영구 삭제하기"
                },
                enabled = trashed.isNotEmpty(),
                onConfirm = { confirmAction() }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (canTrash) "1.4초 길게 누르고 있으면 확정돼요 · 잘못 눌러도 바로 살릴 수 있어요"
                else "1.4초 길게 누르고 있으면 영구 삭제돼요 · 되돌릴 수 없어요",
                fontSize = 10.5.sp,
                color = p.ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = "모두 살리기",
                    onClick = onRestoreAll,
                    modifier = Modifier.weight(1f)
                )
                GhostButton(
                    text = "더 고르기",
                    onClick = onBackToSwipe,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (canTrash) {
                    "보낸 사진은 휴대폰의 '최근 삭제된 항목'으로 가요. 30일 동안 되살릴 수 있고, 그 뒤에 완전히 지워져요."
                } else {
                    "Android 10 이하에서는 갤러리 앱의 삭제 확인이 필요할 수 있어요."
                },
                fontSize = 10.sp,
                color = p.ink2,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun TrashCell(
    candidate: MediaCandidate,
    onRestore: () -> Unit
) {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(p.card2)
            .border(1.dp, p.line, RoundedCornerShape(14.dp))
    ) {
        MediaThumb(candidate.item, Modifier.fillMaxSize())

        // 용량 라벨
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Text(
                Formatters.bytes(candidate.item.sizeBytes),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 개별 살리기
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClick = onRestore),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.Undo,
                contentDescription = "${candidate.item.displayName} 살리기",
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * 길게 누르기 확정 버튼. 누르고 있는 동안 진행 막대가 차오르고,
 * holdDurationMs(기본 1.4초)를 채운 순간에만 onConfirm 이 호출된다.
 * 손을 떼면 즉시 취소된다.
 */
@Composable
private fun HoldToConfirmButton(
    text: String,
    enabled: Boolean,
    holdDurationMs: Long = 1400L,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) p.accent else p.card2)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        job?.cancel()
                        progress = 0f
                        job = scope.launch {
                            val start = System.currentTimeMillis()
                            while (isActive) {
                                val elapsed = System.currentTimeMillis() - start
                                val next = (elapsed.toFloat() / holdDurationMs).coerceIn(0f, 1f)
                                progress = next
                                if (next >= 1f) {
                                    onConfirm()
                                    break
                                }
                                delay(16L)
                            }
                        }
                        tryAwaitRelease()
                        job?.cancel()
                        job = null
                        progress = 0f
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // 차오르는 진행 막대
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(p.accent2.copy(alpha = 0.55f))
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.TouchApp,
                contentDescription = null,
                tint = if (enabled) p.onAccent else p.ink2,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                color = if (enabled) p.onAccent else p.ink2,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
    }
}

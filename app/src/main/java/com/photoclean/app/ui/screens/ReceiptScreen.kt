package com.photoclean.app.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.photoclean.app.AppState
import com.photoclean.app.data.SafeDeleteManager
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.Decision
import com.photoclean.app.ui.components.GhostButton
import com.photoclean.app.ui.components.PrimaryButton
import com.photoclean.app.ui.components.SectionCard
import com.photoclean.app.ui.theme.LocalPalette
import com.photoclean.app.util.Formatters

/**
 * 완료(영수증) — 삭제 3단계 중 마지막 결과 화면.
 *
 *  - 카테고리별 장수·용량 합계 → 비운 용량 → 남은 사진 → 정리 전/후 막대
 *  - "휴지통에 있는 동안은 공간이 늘어나지 않는다"는 사실을 숨기지 않는다
 *  - "지금 바로 공간 비우기" → 앱 확인 대화상자 → OS createDeleteRequest 확인창
 *  - Pro: 정리 리포트 PDF 내보내기
 */
@Composable
fun ReceiptScreen(
    state: AppState,
    safeDelete: SafeDeleteManager,
    onEmptyConfirmed: () -> Unit,
    onGoTrash: () -> Unit,
    onRestart: () -> Unit,
    onExportReport: () -> Unit,
    onOpenPro: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val analysis = state.analysis ?: return
    val trashed = state.trashed
    val freed = state.trashedBytes
    val total = analysis.totalBytes
    val remainingCount = analysis.items.count { state.decisions[it.id] != Decision.TRASH }
    val byCategory = trashed.groupBy { it.category }
    var askEmpty by remember { mutableStateOf(false) }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onEmptyConfirmed()
        } else {
            onMessage("OS 확인이 취소됐어요. 휴지통은 그대로예요.")
        }
    }

    fun performPermanentDelete() {
        if (trashed.isEmpty()) return
        val sender = safeDelete.createDeleteRequest(trashed.map { it.item.uri })
        if (sender == null) {
            onMessage("이 기기에서는 시스템 영구 삭제 요청을 만들 수 없어요.")
            return
        }
        try {
            deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } catch (e: Exception) {
            onMessage("시스템 확인창을 열지 못했어요: ${e.message ?: "알 수 없는 오류"}")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            "정리 끝!",
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        // ---- 영수증 카드 ----
        SectionCard(padding = 18.dp) {
            Text(
                "PHOTOCLEAN RECEIPT",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = p.accent,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.height(3.dp))
            Text("정리 영수증", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
            Spacer(Modifier.height(2.dp))
            Text(
                Formatters.stamp(state.startedAtMillis),
                fontSize = 11.5.sp,
                color = p.ink2
            )
            Spacer(Modifier.height(12.dp))
            DividerLine()
            Spacer(Modifier.height(12.dp))

            // 카테고리별 내역
            var hasLine = false
            CleanCategory.displayOrder.forEach { cat ->
                val list = byCategory[cat]
                if (list != null && list.isNotEmpty()) {
                    hasLine = true
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${cat.label}  ${list.size}개",
                            fontSize = 14.sp,
                            color = p.ink,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            Formatters.bytes(list.sumOf { it.item.sizeBytes }),
                            fontSize = 14.sp,
                            color = p.ink,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (!hasLine) {
                Text("담은 사진 없음", fontSize = 14.sp, color = p.ink2, modifier = Modifier.padding(vertical = 5.dp))
            }

            Spacer(Modifier.height(10.dp))
            DividerLine()
            Spacer(Modifier.height(14.dp))

            // 비운 용량 + 남은 사진
            Row(verticalAlignment = Alignment.Bottom) {
                val (number, unit) = Formatters.bytesSplit(freed)
                Column(Modifier.weight(1f)) {
                    Text(if (state.emptied) "늘어난 공간" else "비운 용량", fontSize = 11.5.sp, color = p.ink2)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(number, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
                        Spacer(Modifier.width(2.dp))
                        Text(
                            unit,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("남은 사진", fontSize = 11.5.sp, color = p.ink2)
                    Text("${remainingCount}장", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.ink)
                }
            }

            Spacer(Modifier.height(14.dp))

            // 정리 전 / 후 막대
            Text("정리 전  ${Formatters.bytes(total)}", fontSize = 11.5.sp, color = p.ink2)
            Spacer(Modifier.height(4.dp))
            StorageBar(ratio = if (total > 0L) 1f else 0f, color = p.accent)
            Spacer(Modifier.height(9.dp))
            val after = (total - freed).coerceAtLeast(0L)
            Text("정리 후  ${Formatters.bytes(after)}", fontSize = 11.5.sp, color = p.ink2)
            Spacer(Modifier.height(4.dp))
            StorageBar(ratio = if (total > 0L) after.toFloat() / total else 0f, color = p.accent)

            Spacer(Modifier.height(14.dp))

            // 스탬프
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(50))
                    .background(p.accent.copy(alpha = 0.12f))
                    .border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                Text(
                    if (state.emptied) "✓ 영구 삭제 완료" else "✓ 휴지통 보관 30일",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent
                )
            }

            Spacer(Modifier.height(12.dp))

            // 정직한 안내
            Text(
                if (state.emptied) {
                    "휴지통을 비웠어요. 이제 ${Formatters.bytes(freed)}가 실제로 늘었어요.\n" +
                        "기기의 저장공간 표시는 시스템에 따라 최대 48~72시간 늦게 반영될 수 있어요."
                } else {
                    "계산은 파일의 실제 크기 합계예요. 추정치로 부풀리지 않았어요.\n" +
                        "지금은 휴지통에 있어서, '지금 바로 공간 비우기'를 눌러야 공간이 실제로 늘어나요."
                },
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = p.ink2
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 버튼들 ----
        PrimaryButton(
            text = if (state.emptied) "공간 비우기 완료" else "지금 바로 공간 비우기",
            onClick = { askEmpty = true },
            enabled = !state.emptied && trashed.isNotEmpty() && safeDelete.canUseTrash()
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(
            text = if (state.isPro) "정리 리포트 PDF 내보내기" else "정리 리포트 내보내기 · Pro",
            onClick = { if (state.isPro) onExportReport() else onOpenPro() }
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!state.emptied) {
                GhostButton(
                    text = "휴지통 다시 보기",
                    onClick = onGoTrash,
                    modifier = Modifier.weight(1f)
                )
            }
            GhostButton(
                text = "처음부터 다시 정리",
                onClick = onRestart,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "정리 전/후 막대는 파일 크기 합계 기준이에요. 휴지통에 있는 동안은 공간이 늘지 않아요. " +
                "삭제 확인과 영구 삭제는 항상 휴대폰(OS)의 확인창을 거쳐요.",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(20.dp))
    }

    if (askEmpty) {
        AlertDialog(
            onDismissRequest = { askEmpty = false },
            containerColor = p.card,
            title = {
                Text("휴지통을 비울까요?", fontWeight = FontWeight.Bold, color = p.ink)
            },
            text = {
                Text(
                    "담아둔 ${trashed.size}개(${Formatters.bytes(freed)})가 완전히 지워져요. 이 단계는 되돌릴 수 없어요.",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = p.ink2
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askEmpty = false
                    performPermanentDelete()
                }) {
                    Text("영구 삭제", color = p.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { askEmpty = false }) {
                    Text("그만두기", color = p.ink2)
                }
            }
        )
    }
}

@Composable
private fun DividerLine() {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(p.line)
    )
}

@Composable
private fun StorageBar(ratio: Float, color: androidx.compose.ui.graphics.Color) {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(p.card2)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(ratio.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color)
        )
    }
}

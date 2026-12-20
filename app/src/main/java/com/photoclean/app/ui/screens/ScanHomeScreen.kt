package com.photoclean.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.photoclean.app.AppState
import com.photoclean.app.model.AnalysisResult
import com.photoclean.app.model.CategorySummary
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.ui.components.CategoryIcon
import com.photoclean.app.ui.components.GhostButton
import com.photoclean.app.ui.components.PrimaryButton
import com.photoclean.app.ui.components.SectionCard
import com.photoclean.app.ui.components.TrustRow
import com.photoclean.app.ui.theme.LocalPalette
import com.photoclean.app.ui.theme.tint
import com.photoclean.app.util.Formatters

@Composable
fun ScanHomeScreen(
    state: AppState,
    hasFullAccess: Boolean,
    hasPartialAccess: Boolean,
    hasAnyAccess: Boolean,
    onRequestPermission: () -> Unit,
    onPickPhotos: () -> Unit,
    onScan: () -> Unit,
    onStartReview: (CleanCategory?) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val analysis = state.analysis

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            "사진 정리 · 광고 없이",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = p.accent,
            letterSpacing = 0.6.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            buildAnnotatedString {
                append("내 갤러리,\n")
                withStyle(SpanStyle(color = p.accent)) { append("몇 GB") }
                append("나\n비울 수 있을까요?")
            },
            fontSize = 30.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.ink
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "스와이프로 고르고, 한 번 더 확인하고, 휴지통에서 30일 동안 되살릴 수 있어요.\n사진은 폰 밖으로 나가지 않습니다.",
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(16.dp))

        when {
            state.scanning -> ScanningCard(state)

            analysis == null && !hasAnyAccess -> PermissionCard(
                onRequestPermission = onRequestPermission,
                onPickPhotos = onPickPhotos
            )

            analysis == null -> ReadyCard(
                hasPartialAccess = hasPartialAccess,
                hasFullAccess = hasFullAccess,
                onScan = onScan,
                onPickPhotos = onPickPhotos,
                onRequestPermission = onRequestPermission
            )

            analysis.items.isEmpty() -> EmptyLibraryCard(
                hasFullAccess = hasFullAccess,
                onScan = onScan,
                onRequestPermission = onRequestPermission,
                onPickPhotos = onPickPhotos
            )

            else -> ScanResultContent(
                state = state,
                analysis = analysis,
                hasFullAccess = hasFullAccess,
                hasPartialAccess = hasPartialAccess,
                onRequestPermission = onRequestPermission,
                onPickPhotos = onPickPhotos,
                onScan = onScan,
                onStartReview = onStartReview
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ScanningCard(state: AppState) {
    val p = LocalPalette.current
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                color = p.accent,
                strokeWidth = 3.dp,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("사진을 살펴보는 중…", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink)
                Text(
                    if (state.scanProgressTotal > 0) {
                        "선명도·중복 확인 ${state.scanProgressDone}/${state.scanProgressTotal}장"
                    } else {
                        "기기 안 사진 목록을 읽는 중이에요"
                    },
                    fontSize = 13.sp,
                    color = p.ink2
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "모든 계산은 폰 안에서만 해요. 서버로 보내는 것도, 인터넷 권한도 없어요.",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = p.ink2
        )
    }
}

@Composable
private fun PermissionCard(
    onRequestPermission: () -> Unit,
    onPickPhotos: () -> Unit
) {
    val p = LocalPalette.current
    SectionCard {
        Text("사진을 살펴보려면 사진 읽기 권한만 필요해요", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "권한은 사진·동영상을 읽는 데만 써요. 광고·추적 SDK 가 없고, 인터넷 권한 자체를 선언하지 않아서 어떤 사진도 폰 밖으로 나갈 수 없어요.",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(14.dp))
        PrimaryButton("내 폰 사진 불러오기", onClick = onRequestPermission)
        Spacer(Modifier.height(8.dp))
        GhostButton("사진 골라서 불러오기", onClick = onPickPhotos)
        Spacer(Modifier.height(8.dp))
        Text(
            "사진 골라서 불러오기는 고른 사진만 살펴봐요.",
            fontSize = 11.5.sp,
            color = p.ink2
        )
    }
    Spacer(Modifier.height(12.dp))
    TrustCard()
}

@Composable
private fun ReadyCard(
    hasPartialAccess: Boolean,
    hasFullAccess: Boolean,
    onScan: () -> Unit,
    onPickPhotos: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val p = LocalPalette.current
    if (hasPartialAccess && !hasFullAccess) {
        PartialAccessBanner(onRequestPermission = onRequestPermission)
        Spacer(Modifier.height(10.dp))
    }
    SectionCard {
        Text("사진을 살펴볼 준비가 됐어요", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "기기 안 사진·동영상을 스캔해서 정리 후보만 골라 보여드려요. 아무것도 자동으로 지우지 않아요.",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(14.dp))
        PrimaryButton("갤러리 스캔하기", onClick = onScan)
        Spacer(Modifier.height(8.dp))
        GhostButton("사진 골라서 불러오기", onClick = onPickPhotos)
    }
}

@Composable
private fun EmptyLibraryCard(
    hasFullAccess: Boolean,
    onScan: () -> Unit,
    onRequestPermission: () -> Unit,
    onPickPhotos: () -> Unit
) {
    val p = LocalPalette.current
    SectionCard {
        Text("사진을 찾지 못했어요", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "갤러리에 사진이 없거나, 사진 접근이 허용되지 않았어요. 권한을 확인한 뒤 다시 스캔해 주세요.",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(14.dp))
        PrimaryButton(
            text = if (hasFullAccess) "다시 스캔하기" else "사진 읽기 권한 허용하기",
            onClick = if (hasFullAccess) onScan else onRequestPermission
        )
        Spacer(Modifier.height(8.dp))
        GhostButton("사진 골라서 불러오기", onClick = onPickPhotos)
    }
}

@Composable
private fun PartialAccessBanner(onRequestPermission: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.dangerSoft)
            .padding(14.dp)
    ) {
        Text("선택한 사진만 볼 수 있게 허용돼 있어요", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "전체 갤러리를 정리하려면 권한을 '모든 사진 허용'으로 바꿔 주세요.",
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = p.ink2
        )
        Spacer(Modifier.height(8.dp))
        GhostButton("전체 사진 접근 허용하기", onClick = onRequestPermission)
    }
}

@Composable
private fun ScanResultContent(
    state: AppState,
    analysis: AnalysisResult,
    hasFullAccess: Boolean,
    hasPartialAccess: Boolean,
    onRequestPermission: () -> Unit,
    onPickPhotos: () -> Unit,
    onScan: () -> Unit,
    onStartReview: (CleanCategory?) -> Unit
) {
    val p = LocalPalette.current

    if (hasPartialAccess && !hasFullAccess) {
        PartialAccessBanner(onRequestPermission = onRequestPermission)
        Spacer(Modifier.height(10.dp))
    }

    // ---- 스캔 결과 히어로 ----
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("스캔 결과", fontSize = 12.sp, color = p.ink2, modifier = Modifier.weight(1f))
            Text(
                "사진 ${analysis.imageCount}장 · 동영상 ${analysis.videoCount}개",
                fontSize = 12.sp,
                color = p.ink2
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(p.card2)
        ) {
            val ratio = if (analysis.totalBytes > 0L) {
                (analysis.candidateBytes.toFloat() / analysis.totalBytes).coerceIn(0f, 1f)
            } else 0f
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio)
                    .fillMaxHeight()
                    .background(p.accent)
            )
        }
        Spacer(Modifier.height(6.dp))
        Row {
            Text(
                "정리 후보 ${analysis.candidateCount}개",
                fontSize = 11.5.sp,
                color = p.accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "그대로 둘 항목 ${analysis.items.size - analysis.candidateCount}개",
                fontSize = 11.5.sp,
                color = p.ink2
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            val (number, unit) = Formatters.bytesSplit(analysis.candidateBytes)
            Text(number, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = p.ink, lineHeight = 42.sp)
            Spacer(Modifier.width(4.dp))
            Text(
                unit,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
                modifier = Modifier.padding(bottom = 5.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "비울 수 있는\n후보 용량",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = p.ink2,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        analysis.insight?.let { insight ->
            Spacer(Modifier.height(8.dp))
            Text(insight, fontSize = 13.sp, lineHeight = 19.sp, color = p.ink2)
        }
    }

    Spacer(Modifier.height(12.dp))

    // ---- 카테고리 4종 ----
    if (analysis.candidateCount == 0) {
        SectionCard {
            Text("정리할 후보를 찾지 못했어요", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "갤러리가 깔끔해요. 큰 동영상도 기준(80MB)을 넘지 않았어요.",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = p.ink2
            )
        }
        Spacer(Modifier.height(12.dp))
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            analysis.categorySummaries.forEach { summary ->
                CategoryRow(
                    summary = summary,
                    enabled = summary.count > 0,
                    onClick = { onStartReview(summary.category) }
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        // ---- CTA ----
        PrimaryButton(
            text = if (state.hasProgress) "정리 이어가기  →" else "정리 시작하기  →",
            onClick = { onStartReview(null) }
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(
                text = "다시 스캔",
                onClick = onScan,
                modifier = Modifier.weight(1f)
            )
            GhostButton(
                text = "사진 선택",
                onClick = onPickPhotos,
                modifier = Modifier.weight(1f)
            )
        }
    }

    Spacer(Modifier.height(14.dp))

    // ---- 출처 안내 ----
    val sourceText = if (state.imported) {
        "선택한 사진 ${analysis.items.size}장을 폰 안에서만 살펴봤어요. 어디에도 올리지 않았어요."
    } else {
        "사진 ${analysis.items.size}장을 폰 안에서만 살펴봤어요. 어디에도 올리지 않았어요."
    }
    Text(sourceText, fontSize = 10.5.sp, color = p.ink2)

    Spacer(Modifier.height(12.dp))
    TrustCard()
}

@Composable
private fun CategoryRow(
    summary: CategorySummary,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .border(1.dp, p.line, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(summary.category.tint(p).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            CategoryIcon(summary.category, Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(summary.category.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Text(summary.category.description, fontSize = 12.sp, color = p.ink2)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Formatters.bytes(summary.bytes),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = if (enabled) p.ink else p.ink2
            )
            Text("${summary.count}개", fontSize = 12.sp, color = p.ink2)
        }
    }
}

@Composable
private fun TrustCard() {
    val p = LocalPalette.current
    SectionCard(padding = 14.dp) {
        Text("포토클린의 약속", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
        Spacer(Modifier.height(6.dp))
        TrustRow("권한은 사진 읽기만")
        TrustRow("광고·추적 SDK 0")
        TrustRow("서버 전송 0 · 인터넷 권한 없음")
        TrustRow("삭제는 휴대폰 휴지통으로 (30일 복구)")
    }
}

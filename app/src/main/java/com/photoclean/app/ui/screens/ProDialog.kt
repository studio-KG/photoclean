package com.photoclean.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.photoclean.app.ui.theme.LocalPalette

/**
 * 정식 버전 안내 — "9,900원 1회 결제 · 구독 없음".
 * 무료 범위(스캔·미리보기·스와이프·휴지통 보내기)는 그대로 두고, 부가 기능만 유료로 둔다.
 */
@Composable
fun ProDialog(
    isPro: Boolean,
    onDismiss: () -> Unit,
    onPurchase: () -> Unit,
    onRestore: () -> Unit
) {
    val p = LocalPalette.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        title = {
            Column {
                Text(
                    "포토클린 정식 버전",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.ink
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "9,900원 1회 결제 · 구독 없음",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent
                )
            }
        },
        text = {
            Column {
                ProFeatureRow("정리 리포트 PDF 내보내기")
                ProFeatureRow("대용량 일괄 선택 모드 (직접 체크)")
                ProFeatureRow("이후 추가 도구")
                Spacer(Modifier.height(10.dp))
                Text(
                    "스캔·미리보기·스와이프·휴지통 보내기는 전부 무료예요.\n" +
                        "결제는 Google Play 가 처리하며, 갱신·체험 기간·해지 개념이 없어요.",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = p.ink2
                )
                if (isPro) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "이미 정식 버전을 사용 중이에요.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent
                    )
                }
                Spacer(Modifier.height(2.dp))
                TextButton(
                    onClick = onRestore,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text("구매 복원", fontSize = 12.5.sp, color = p.ink2)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onPurchase,
                enabled = !isPro,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = p.accent,
                    contentColor = p.onAccent,
                    disabledContainerColor = p.card2,
                    disabledContentColor = p.ink2
                )
            ) {
                Text(
                    if (isPro) "구매 완료" else "9,900원 결제하기 · 1회",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("닫기", color = p.ink2)
            }
        }
    )
}

@Composable
private fun ProFeatureRow(text: String) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = p.accent,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.5.sp, color = p.ink)
    }
}

package com.photoclean.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.photoclean.app.AppState
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.Stage
import com.photoclean.app.ui.theme.LocalPalette
import com.photoclean.app.ui.theme.tint

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = LocalPalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = p.accent,
            contentColor = p.onAccent,
            disabledContainerColor = p.card2,
            disabledContentColor = p.ink2
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = LocalPalette.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, p.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = p.ink,
            disabledContentColor = p.ink2
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(p.card)
            .border(1.dp, p.line, RoundedCornerShape(22.dp))
            .padding(padding),
        content = content
    )
}

@Composable
fun Badge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    contentColor: Color = Color.White
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text, color = contentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TrustRow(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = p.accent,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, color = p.ink2)
    }
}

@Composable
fun CategoryIcon(category: CleanCategory, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val icon = when (category) {
        CleanCategory.DUPLICATE -> Icons.Rounded.ContentCopy
        CleanCategory.SCREENSHOT -> Icons.Rounded.Smartphone
        CleanCategory.BLURRY -> Icons.Rounded.BlurOn
        CleanCategory.LARGE -> Icons.Rounded.Movie
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = category.tint(p),
        modifier = modifier
    )
}

/** 프로토타입의 1→4 단계 표시줄. 이동 가능한 단계만 누를 수 있다. */
@Composable
fun StepBar(
    state: AppState,
    onSelect: (Stage) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val canSwipe = state.analysis?.candidates?.isNotEmpty() == true
    val canTrash = state.trashed.isNotEmpty() && !state.emptied
    val canDone = state.done

    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Stage.entries.forEachIndexed { index, stage ->
            val enabled = when (stage) {
                Stage.SCAN -> true
                Stage.SWIPE -> canSwipe
                Stage.TRASH -> canTrash
                Stage.RECEIPT -> canDone
            }
            val active = state.stage == stage
            val label = when (stage) {
                Stage.SCAN -> "스캔"
                Stage.SWIPE -> "스와이프"
                Stage.TRASH -> "휴지통 검토"
                Stage.RECEIPT -> "완료"
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) p.accent.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(stage) }
                    .padding(vertical = 6.dp, horizontal = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (active) p.accent else if (enabled) p.card2 else p.card),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${index + 1}",
                        fontSize = 10.sp,
                        color = if (active) p.onAccent else p.ink2,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    label,
                    fontSize = 11.sp,
                    color = if (active) p.ink else p.ink2,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

package com.photoclean.app.ui.screens

import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.photoclean.app.AppState
import com.photoclean.app.model.Decision
import com.photoclean.app.model.GroupRole
import com.photoclean.app.model.MediaCandidate
import com.photoclean.app.model.MediaGroup
import com.photoclean.app.model.MediaItem
import com.photoclean.app.ui.components.Badge
import com.photoclean.app.ui.components.GhostButton
import com.photoclean.app.ui.components.MediaThumb
import com.photoclean.app.ui.components.PrimaryButton
import com.photoclean.app.ui.theme.LocalPalette
import com.photoclean.app.ui.theme.tint
import com.photoclean.app.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun SwipeReviewScreen(
    state: AppState,
    onDecide: (Decision, String?) -> Unit,
    onUndo: () -> Unit,
    onClearFilter: () -> Unit,
    onGoTrash: () -> Unit,
    onBackToScan: () -> Unit,
    onBulkTrashSelected: (List<String>) -> Unit,
    onOpenPro: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val queue = state.queue
    val current = state.current
    val reviewed = state.reviewedCount
    var showBulkPicker by remember { mutableStateOf(false) }

    BackHandler(onBack = onBackToScan)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // ---- 진행률 헤더 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(p.card2)
                ) {
                    val fraction = if (queue.isEmpty()) 0f else reviewed.toFloat() / queue.size
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(p.accent)
                    )
                }
                Spacer(Modifier.height(4.dp))
                val suffix = if (state.trashedBytes > 0L) " · ${Formatters.bytes(state.trashedBytes)}" else ""
                Text(
                    "$reviewed / ${queue.size}$suffix",
                    fontSize = 12.sp,
                    color = p.ink2,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (state.filterCategory != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "${state.filterCategory.label}만 · 전체로",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.accent.copy(alpha = 0.12f))
                        .clickable(onClick = onClearFilter)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (current == null) {
            // ---- 다 고른 뒤 끝 카드 ----
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(54.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text("다 골랐어요", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${Formatters.count(state.trashed.size)}개 · ${Formatters.bytes(state.trashedBytes)}를 검토 목록에 담았어요.\n아직 지운 건 없어요.",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = p.ink2,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                PrimaryButton(
                    text = "휴지통 검토하기  →",
                    onClick = onGoTrash,
                    enabled = state.trashed.isNotEmpty(),
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = "스캔 화면으로 돌아가기",
                    onClick = onBackToScan,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        } else {
            // ---- 카드 + 필름스트립 ----
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                key(current.item.id) {
                    SwipeCard(
                        candidate = current,
                        group = current.groupId?.let { state.analysis?.groups?.get(it) },
                        onDecide = { decision, id -> onDecide(decision, id) }
                    )
                }
            }

            val group = current.groupId?.let { state.analysis?.groups?.get(it) }
            if (group != null) {
                Spacer(Modifier.height(8.dp))
                GroupFilmstrip(group = group, currentId = current.item.id)
            }

            Spacer(Modifier.height(8.dp))

            // ---- 버리기 · 되돌리기 · 보관 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionButton(
                    label = "버리기",
                    icon = Icons.Rounded.Delete,
                    tint = p.danger,
                    container = p.dangerSoft,
                    onClick = { onDecide(Decision.TRASH, null) },
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(p.card)
                        .border(1.dp, p.line, CircleShape)
                        .clickable(enabled = state.history.isNotEmpty(), onClick = onUndo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "되돌리기",
                        tint = if (state.history.isNotEmpty()) p.ink else p.ink2.copy(alpha = 0.4f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                ActionButton(
                    label = "보관",
                    icon = Icons.Rounded.Check,
                    tint = p.accent,
                    container = p.accent.copy(alpha = 0.14f),
                    onClick = { onDecide(Decision.KEEP, null) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // ---- 고정 안전 문구 ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Security,
                contentDescription = null,
                tint = p.ink2,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                "아직 휴대폰에서 지워진 사진은 없어요 · '버리기'는 검토 목록에 담기만 해요",
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = p.ink2
            )
        }

        // ---- 이번 세션 요약 + Pro 일괄 선택 ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "담은 ${state.trashed.size}개 · ${Formatters.bytes(state.trashedBytes)} · 보관 ${state.keptCount}개 · 남은 후보 ${state.remainingCount}개",
                fontSize = 11.sp,
                color = p.ink2,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (state.isPro) "★ 일괄 선택" else "★ 일괄 선택 (Pro)",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = p.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(p.accent.copy(alpha = 0.12f))
                    .clickable {
                        if (state.isPro) showBulkPicker = true else onOpenPro()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }

    if (showBulkPicker) {
        val remaining = queue.filter { state.decisions[it.item.id] == null }
        BulkPickerDialog(
            items = remaining,
            onDismiss = { showBulkPicker = false },
            onConfirm = { ids -> onBulkTrashSelected(ids) }
        )
    }
}

// -----------------------------------------------------------------------------
// 스와이프 카드
// -----------------------------------------------------------------------------
@Composable
private fun SwipeCard(
    candidate: MediaCandidate,
    group: MediaGroup?,
    onDecide: (Decision, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val density = LocalDensity.current
    val flingThreshold = with(density) { 96.dp.toPx() }
    val maxDrag = with(density) { 360.dp.toPx() }
    var busy by remember { mutableStateOf(false) }
    var showVideo by remember { mutableStateOf(false) }

    val progress = (offsetX.value / flingThreshold).coerceIn(-1f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .graphicsLayer {
                translationX = offsetX.value
                rotationZ = (offsetX.value / maxDrag) * 12f
            }
            .pointerInput(candidate.item.id) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        if (busy) return@detectHorizontalDragGestures
                        change.consume()
                        scope.launch {
                            offsetX.snapTo((offsetX.value + dragAmount).coerceIn(-maxDrag, maxDrag))
                        }
                    },
                    onDragEnd = {
                        if (busy) return@detectHorizontalDragGestures
                        val dx = offsetX.value
                        when {
                            dx > flingThreshold -> {
                                busy = true
                                scope.launch {
                                    offsetX.animateTo(maxDrag * 1.4f, tween(150))
                                    onDecide(Decision.KEEP, candidate.item.id)
                                }
                            }
                            dx < -flingThreshold -> {
                                busy = true
                                scope.launch {
                                    offsetX.animateTo(-maxDrag * 1.4f, tween(150))
                                    onDecide(Decision.TRASH, candidate.item.id)
                                }
                            }
                            else -> scope.launch {
                                offsetX.animateTo(
                                    0f,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessLow
                                    )
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { offsetX.animateTo(0f, tween(180)) }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(p.card2)
                .border(1.dp, p.line, RoundedCornerShape(24.dp))
        ) {
            MediaThumb(candidate.item, Modifier.fillMaxSize(), ContentScale.Crop)

            // 글자 가독성을 위한 아래쪽 어두운 그라데이션
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.82f)
                        )
                    )
            )

            // 드래그 중 색조
            if (progress > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF12A97F).copy(alpha = progress * 0.28f))
                )
            }
            if (progress < 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(p.danger.copy(alpha = -progress * 0.28f))
                )
            }

            // 도장
            if (progress > 0.05f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 18.dp, top = 54.dp)
                        .graphicsLayer {
                            alpha = progress
                            rotationZ = -12f
                        }
                        .border(3.dp, p.accent2, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("보관", color = p.accent2, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            if (progress < -0.05f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 18.dp, top = 54.dp)
                        .graphicsLayer {
                            alpha = -progress
                            rotationZ = 12f
                        }
                        .border(3.dp, p.danger, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("버리기", color = p.danger, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            // 배지
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Badge(candidate.category.label, candidate.category.tint(p))
                if (group != null && candidate.groupRole == GroupRole.EXTRA) {
                    Badge("같은 순간 ${group.items.size}장", Color(0xFF1F2528).copy(alpha = 0.78f))
                }
                if (candidate.item.isVideo && candidate.item.durationMillis > 0L) {
                    Badge(
                        Formatters.duration(candidate.item.durationMillis),
                        Color(0xFF1F2528).copy(alpha = 0.78f)
                    )
                }
            }

            // 동영상 재생 미리보기
            if (candidate.item.isVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable { showVideo = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "동영상 미리보기",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            // 메타 정보
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    candidate.item.displayName,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "${Formatters.bytes(candidate.item.sizeBytes)} · ${candidate.item.resolutionLabel} · ${Formatters.date(candidate.item.dateTakenMillis)}",
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (candidate.why.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "왜 후보인가요 · ${candidate.why}",
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    if (showVideo) {
        VideoPreviewDialog(item = candidate.item, onDismiss = { showVideo = false })
    }
}

@Composable
private fun ActionButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = tint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun GroupFilmstrip(
    group: MediaGroup,
    currentId: String,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth()) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(group.items, key = { it.id }) { member ->
                val isCurrent = member.id == currentId
                val isKeeper = member.id == group.keeperId
                Box(
                    modifier = Modifier
                        .width(66.dp)
                        .height(58.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = if (isCurrent) 2.5.dp else 1.dp,
                            color = if (isCurrent) p.ink else if (isKeeper) p.accent else p.line,
                            shape = RoundedCornerShape(10.dp)
                        )
                ) {
                    MediaThumb(member, Modifier.fillMaxSize())
                    if (isKeeper) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(p.accent)
                        ) {
                            Text(
                                "지킬 1장",
                                color = p.onAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "이 그룹 ${group.items.size}장 · 테두리 표시된 1장은 지킬 사진으로 남겨뒀어요",
            fontSize = 11.5.sp,
            color = p.ink2
        )
    }
}

@Composable
private fun VideoPreviewDialog(item: MediaItem, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(p.card)
                .padding(14.dp)
        ) {
            Text(
                item.displayName,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${Formatters.bytes(item.sizeBytes)} · ${Formatters.duration(item.durationMillis)} · 삭제 전에 꼭 확인하세요",
                fontSize = 12.sp,
                color = p.ink2
            )
            Spacer(Modifier.height(10.dp))
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(item.uri)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            start()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
            )
            Spacer(Modifier.height(10.dp))
            GhostButton("닫기", onClick = onDismiss)
        }
    }
}

// -----------------------------------------------------------------------------
// Pro: 대용량 일괄 선택 (수동 체크 — 사전 체크 0개)
// -----------------------------------------------------------------------------
@Composable
private fun BulkPickerDialog(
    items: List<MediaCandidate>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    val p = LocalPalette.current
    val selected = remember { mutableStateListOf<String>() }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(p.card)
                .padding(16.dp)
        ) {
            Text("일괄 선택 (Pro)", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = p.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "직접 체크한 항목만 검토 목록에 담겨요. 미리 체크된 항목은 없어요. 담은 뒤에도 휴지통 검토 화면에서 한 번 더 확인해요.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = p.ink2
            )
            Spacer(Modifier.height(10.dp))
            if (items.isEmpty()) {
                Text("남은 후보가 없어요.", fontSize = 13.sp, color = p.ink2)
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { it.item.id }) { c ->
                        val checked = c.item.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.bg)
                                .clickable {
                                    if (checked) selected.remove(c.item.id) else selected.add(c.item.id)
                                }
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    if (on) {
                                        if (c.item.id !in selected) selected.add(c.item.id)
                                    } else {
                                        selected.remove(c.item.id)
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = p.accent,
                                    uncheckedColor = p.ink2
                                )
                            )
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            ) {
                                MediaThumb(c.item, Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.item.displayName,
                                    fontSize = 12.sp,
                                    color = p.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${c.category.label} · ${Formatters.bytes(c.item.sizeBytes)}",
                                    fontSize = 11.sp,
                                    color = p.ink2
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = if (selected.isEmpty()) "항목을 골라 주세요" else "선택한 ${selected.size}개 검토 목록에 담기",
                onClick = {
                    onConfirm(selected.toList())
                    onDismiss()
                },
                enabled = selected.isNotEmpty()
            )
            Spacer(Modifier.height(6.dp))
            GhostButton("닫기", onClick = onDismiss)
        }
    }
}

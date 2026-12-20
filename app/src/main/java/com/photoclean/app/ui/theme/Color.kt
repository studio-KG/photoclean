package com.photoclean.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.photoclean.app.model.CleanCategory

/**
 * 포토클린 팔레트 — 프로토타입(business/photoclean-mvp/index.html)의 색을 그대로 옮겼다.
 * 라이트: 따뜻한 종이색 배경 + 진한 초록 / 다크: 거의 검정 + 민트빛 초록.
 */
data class PhotoPalette(
    val bg: Color,
    val card: Color,
    val card2: Color,
    val ink: Color,
    val ink2: Color,
    val line: Color,
    val accent: Color,
    val accent2: Color,
    val onAccent: Color,
    val danger: Color,
    val dangerSoft: Color,
    val shot: Color,
    val blur: Color,
    val big: Color
)

val LightPalette = PhotoPalette(
    bg = Color(0xFFF2EFE8),
    card = Color(0xFFFFFDF8),
    card2 = Color(0xFFE9E3D7),
    ink = Color(0xFF191C1F),
    ink2 = Color(0xFF5F676F),
    line = Color(0xFFDDD6C7),
    accent = Color(0xFF0B7F63),
    accent2 = Color(0xFF12A97F),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFB23A30),
    dangerSoft = Color(0xFFF7E3DF),
    shot = Color(0xFF3F7FB8),
    blur = Color(0xFFB4783F),
    big = Color(0xFF9C5AA8)
)

val DarkPalette = PhotoPalette(
    bg = Color(0xFF0B0E0F),
    card = Color(0xFF15191B),
    card2 = Color(0xFF1F2528),
    ink = Color(0xFFF1F3F2),
    ink2 = Color(0xFF98A1A7),
    line = Color(0xFF2A3134),
    accent = Color(0xFF35D6A4),
    accent2 = Color(0xFF4EE7B6),
    onAccent = Color(0xFF04150F),
    danger = Color(0xFFFF7264),
    dangerSoft = Color(0xFF3A1E1B),
    shot = Color(0xFF6FA8DA),
    blur = Color(0xFFD9A066),
    big = Color(0xFFC08BD0)
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

fun CleanCategory.tint(palette: PhotoPalette): Color = when (this) {
    CleanCategory.DUPLICATE -> palette.accent
    CleanCategory.SCREENSHOT -> palette.shot
    CleanCategory.BLURRY -> palette.blur
    CleanCategory.LARGE -> palette.big
}

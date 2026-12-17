package xyz.mp3martin.defakto.ui.theme

import androidx.compose.ui.graphics.Color

// Brand colors
val Accent = Color(0xFFB45309)
val AccentLight = Color(0xFFD97706)
val Emerald = Color(0xFF10B981)
val EmeraldDark = Color(0xFF059669)

// Material scheme surfaces and text (exact values previously inline in Theme.kt)
val BackgroundDark = Color(0xFF0B0F14)
val Ink900 = Color(0xFF111827)
val BorderLight = Color(0xFFE5E7EB)
val SurfaceVariantDark = Color(0xFF1F2937)
val MutedDark = Color(0xFF9CA3AF)
val OutlineDark = Color(0xFF374151)
val ErrorDark = Color(0xFFF87171)
val BackgroundLight = Color(0xFFF9FAFB)
val SurfaceVariantLight = Color(0xFFF3F4F6)
val MutedLight = Color(0xFF6B7280)
val SurfaceContainerHighLight = Color(0xFFEDEFF2)
val SurfaceDimLight = Color(0xFFD1D5DB)
val ErrorLight = Color(0xFFDC2626)

// Semantic status colors (danger/error lives in the Material scheme error slot)
val StatusWarning = Color(0xFFF59E0B)

// Dark-mode foreground ink (same value as BorderLight, clearer name for text use)
val InkOnDark = BorderLight

// Final secondary button (Slate-Blue) and unselected chip tokens
val SecondaryFillDark = Color(0xFF264673)
val SecondaryFillLight = Color(0xFF3B6CB0)
val SecondaryBorderLightPrimary = Color(0xFF2B538C)
val SecondaryRimTop = Color(0xFF6B9EE8)
val SecondaryRimBottom = Color(0xFF4B79B8)
val ChipUnselectedFillDark = Color(0xFF1E2530)
val ChipUnselectedFillLight = Color(0xFFE6EAF0)
val ChipUnselectedBorderLight = Color(0xFFCBD3DF)

// Invoice PDF preview colors (always rendered on light paper, independent of theme)
val PreviewInk = Ink900
val PreviewMuted = MutedLight
val PreviewBorder = BorderLight
// PDF accent: shifted from #B45309 toward the brand amber, still 4.54:1 on white
// so it stays legible on paper and prints as a distinct dark gray.
val PdfAccent = Color(0xFFBD5A09)

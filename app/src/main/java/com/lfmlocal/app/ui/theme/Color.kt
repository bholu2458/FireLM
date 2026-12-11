package com.lfmlocal.app.ui.theme

import androidx.compose.ui.graphics.Color

// =======================================================================
// Monochromatic Minimalist Palette (Apple / Google / ChatGPT Tier)
// Exactly 3-4 centered tones: Deep Canvas, Soft Graphite, Crisp White, Muted Gray
// =======================================================================

// --- DARK PALETTE (Deep Velvet OLED Dark) ---
val DarkCanvas = Color(0xFF09090B)
val DarkSurface = Color(0xFF121216)
val DarkSurfaceElevated = Color(0xFF1B1B21)
val DarkSurfaceHighlight = Color(0xFF27272F)

val DarkBorder = Color(0xFF2A2A34)
val DarkBorderSubtle = Color(0xFF1E1E26)

val DarkTextPrimary = Color(0xFFF4F4F6)
val DarkTextSecondary = Color(0xFFA8A8B3)
val DarkTextMuted = Color(0xFF83838E)

val DarkAccent = Color(0xFFFFFFFF)
val DarkOnAccent = Color(0xFF09090B)
val DarkDestructive = Color(0xFFF87171)

// --- LIGHT PALETTE (Crisp Paper White / Cool Slate) ---
val LightCanvas = Color(0xFFFAFAFC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFF1F2F6)
val LightSurfaceHighlight = Color(0xFFE4E5EC)

val LightBorder = Color(0xFFD5D7E0)
val LightBorderSubtle = Color(0xFFE6E7EE)

val LightTextPrimary = Color(0xFF0B0B0F)
val LightTextSecondary = Color(0xFF42434D)
val LightTextMuted = Color(0xFF6B6D78)

val LightAccent = Color(0xFF0B0B0F)
val LightOnAccent = Color(0xFFFFFFFF)
val LightDestructive = Color(0xFFDC2626)

// Semantic Hardware & Status Signals
val StatusEmerald = Color(0xFF10B981)
val StatusAmber = Color(0xFFF59E0B)
val StatusCyan = Color(0xFF0EA5E9)

// 1. Canvas & Structural Surfaces (Legacy Aliases)
val MonochromeCanvas = DarkCanvas
val MonochromeSurface = DarkSurface
val MonochromeSurfaceElevated = DarkSurfaceElevated
val MonochromeSurfaceHighlight = DarkSurfaceHighlight

// 2. Hairline Separators & Borders
val MonochromeBorder = DarkBorder
val MonochromeBorderSubtle = DarkBorderSubtle

// 3. High-Legibility Monochromatic Typography
val MonochromeTextPrimary = DarkTextPrimary
val MonochromeTextSecondary = DarkTextSecondary
val MonochromeTextMuted = DarkTextMuted

// 4. Clean High-Contrast Accent (Apple Pure White & Inverted Dark)
val MonochromeWhite = Color(0xFFFFFFFF)
val MonochromeBlack = Color(0xFF000000)
val MonochromeDestructive = DarkDestructive

// =======================================================================
// Semantic References
// =======================================================================
val UserBubbleBg = DarkSurfaceElevated
val UserBubbleBorder = DarkBorderSubtle
val AssistantBubbleBg = Color.Transparent
val CodeBlockBg = Color(0xFF0F0F12)
val CodeBlockBorder = Color(0xFF202126)

// =======================================================================
// Backward-Compatibility Aliases
// =======================================================================
val CarbonCanvas = MonochromeCanvas
val ConsoleSlate = MonochromeSurface
val InsetField = MonochromeSurfaceElevated
val ConsoleHighlight = MonochromeSurfaceHighlight
val ConsoleBorder = MonochromeBorder
val ConsoleBorderSubtle = MonochromeBorderSubtle
val ConsoleBorderStrong = MonochromeBorder
val TextPrimary = MonochromeTextPrimary
val TextSecondary = MonochromeTextSecondary
val TextMuted = MonochromeTextMuted
val TextDisabled = MonochromeTextMuted

// Minimalist accent redirects
val SolarAmber = MonochromeTextPrimary
val SolarAmberDark = MonochromeTextSecondary
val SolarAmberContainer = MonochromeSurfaceElevated
val OnSolarAmber = MonochromeBlack
val PhosphorCyan = MonochromeTextPrimary
val PhosphorCyanDim = MonochromeTextSecondary
val PhosphorCyanContainer = MonochromeSurfaceElevated
val OnPhosphorCyan = MonochromeBlack
val MatrixEmerald = MonochromeTextPrimary
val MatrixEmeraldDark = MonochromeTextSecondary
val MatrixEmeraldContainer = MonochromeSurfaceElevated
val OnMatrixEmerald = MonochromeBlack
val SignalRose = MonochromeDestructive
val SignalRoseDark = MonochromeDestructive
val SignalRoseContainer = MonochromeSurfaceElevated
val OnSignalRose = MonochromeWhite
val WorkstationViolet = MonochromeTextSecondary
val WorkstationVioletContainer = MonochromeSurfaceElevated

val ObsidianCanvas = MonochromeCanvas
val ObsidianSurface = MonochromeSurface
val ObsidianSurfaceElevated = MonochromeSurfaceElevated
val ObsidianSurfaceHighlight = MonochromeSurfaceHighlight
val ObsidianBorder = MonochromeBorder
val ObsidianBorderSubtle = MonochromeBorderSubtle
val ElectricCyan = PhosphorCyan
val ElectricCyanDim = PhosphorCyanDim
val ElectricCyanContainer = PhosphorCyanContainer
val OnElectricCyan = OnPhosphorCyan
val HyperEmerald = MatrixEmerald
val HyperEmeraldDim = MatrixEmeraldDark
val HyperEmeraldContainer = MatrixEmeraldContainer
val AuraViolet = WorkstationViolet
val AuraVioletContainer = WorkstationVioletContainer
val SunsetAmber = SolarAmber
val RadiantRose = SignalRose
val UserBubbleTop = UserBubbleBg
val UserBubbleBottom = UserBubbleBg
val AssistantCardBackground = MonochromeSurface

package edu.zjnu.campus.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class ThemeMode(val key: String, val label: String) {
  SYSTEM("system", "跟随系统"),
  DARK("dark", "深色模式"),
  LIGHT("light", "浅色模式");

  companion object {
    fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
  }
}

@Immutable
data class CourseColorSpec(
  val bg: Color,
  val fg: Color,
  val bar: Color,
)

@Immutable
data class CampusPalette(
  val isDark: Boolean,
  val bg: Color,
  val surface: Color,
  val surface2: Color,
  val surface3: Color,
  val sheetBg: Color,
  val chromeBg: Color,
  val ink: Color,
  val ink2: Color,
  val muted: Color,
  val hairline: Color,
  val hairlineStrong: Color,
  val accent: Color,
  val accentOn: Color,
  val accentSoft: Color,
  val accentInk: Color,
  val danger: Color,
  val dangerSoft: Color,
  val ctaBarBg: Color,
  val ctaBarInk: Color,
  val toastBg: Color,
  val toastInk: Color,
  val coursePalette: List<CourseColorSpec>,
)

/**
 * Apple Fluid · Dark（OLED 纯黑画布 + 分组深灰卡片 + 克制松石绿点睛）
 */
val AppleFluidDarkPalette = CampusPalette(
  isDark = true,
  bg = Color(0xFF000000),
  surface = Color(0xFF1C1C1E),
  surface2 = Color(0xFF2C2C2E),
  surface3 = Color(0xFF3A3A3C),
  sheetBg = Color(0xFF1C1C1E),
  chromeBg = Color(0xE0121214),
  ink = Color(0xFFF5F5F7),
  ink2 = Color(0xFFAEAEB2),
  muted = Color(0xFF8E8E93),
  hairline = Color(0x17FFFFFF),
  hairlineStrong = Color(0x26FFFFFF),
  accent = Color(0xFF2DD4BF),
  accentOn = Color(0xFF042F2E),
  accentSoft = Color(0x262DD4BF),
  accentInk = Color(0xFF2DD4BF),
  danger = Color(0xFFFF453A),
  dangerSoft = Color(0x24FF453A),
  ctaBarBg = Color(0xF2242426),
  ctaBarInk = Color(0xFFF5F5F7),
  toastBg = Color(0xF526262A),
  toastInk = Color(0xFFF5F5F7),
  coursePalette = listOf(
    // 与 OLED 深黑 + 松石绿体系契合的不透明低饱和冷色系（零透底、无杂色冲突）
    CourseColorSpec(Color(0xFF162D2B), Color(0xFFCCFBF1), Color(0xFF2DD4BF)),
    CourseColorSpec(Color(0xFF162934), Color(0xFFD6F1FF), Color(0xFF38BDF8)),
    CourseColorSpec(Color(0xFF192D24), Color(0xFFD1FAE5), Color(0xFF34D399)),
    CourseColorSpec(Color(0xFF1C2636), Color(0xFFDCEAFE), Color(0xFF60A5FA)),
    CourseColorSpec(Color(0xFF222437), Color(0xFFE0E7FF), Color(0xFF818CF8)),
    CourseColorSpec(Color(0xFF27282D), Color(0xFFEAEAEF), Color(0xFF94A3B8)),
  ),
)

/**
 * Apple Fluid · Light（iOS 分组灰白画布 + 纯白圆角卡片 + 浙师深松石绿点睛）
 */
val AppleFluidLightPalette = CampusPalette(
  isDark = false,
  bg = Color(0xFFF2F2F7),
  surface = Color(0xFFFFFFFF),
  surface2 = Color(0xFFE5E5EA),
  surface3 = Color(0xFFFFFFFF),
  sheetBg = Color(0xFFF2F2F7),
  chromeBg = Color(0xE8F2F2F7),
  ink = Color(0xFF1C1C1E),
  ink2 = Color(0xFF48484A),
  muted = Color(0xFF8E8E93),
  hairline = Color(0x1C3C3C43),
  hairlineStrong = Color(0x2E3C3C43),
  accent = Color(0xFF0F766E),
  accentOn = Color(0xFFFFFFFF),
  accentSoft = Color(0x1C0F766E),
  accentInk = Color(0xFF0F766E),
  danger = Color(0xFFFF3B30),
  dangerSoft = Color(0x1AFF3B30),
  ctaBarBg = Color(0xF21C1C1E),
  ctaBarInk = Color(0xFFFFFFFF),
  toastBg = Color(0xF51C1C1E),
  toastInk = Color(0xFFFFFFFF),
  coursePalette = listOf(
    // 与浅灰分组画布 + 浙师深松石绿契合的不透明柔和冷色系
    CourseColorSpec(Color(0xFFE6F6F4), Color(0xFF0F5C56), Color(0xFF0F766E)),
    CourseColorSpec(Color(0xFFE8F4FC), Color(0xFF0C4A6E), Color(0xFF0284C7)),
    CourseColorSpec(Color(0xFFE7F6EE), Color(0xFF065F46), Color(0xFF059669)),
    CourseColorSpec(Color(0xFFEBF2FE), Color(0xFF1E40AF), Color(0xFF2563EB)),
    CourseColorSpec(Color(0xFFEEF0FD), Color(0xFF3730A3), Color(0xFF4F46E5)),
    CourseColorSpec(Color(0xFFF1F3F6), Color(0xFF334155), Color(0xFF64748B)),
  ),
)

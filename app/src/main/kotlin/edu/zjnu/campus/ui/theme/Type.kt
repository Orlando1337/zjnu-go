package edu.zjnu.campus.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 遵循 Apple / Emil Kowalski 排印规则：
 * - 大标题收紧负字距 (-0.5sp / -0.025em)
 * - 正文自然字距 + 舒适行高
 * - 小号标签微正字距提高可读性
 * - 数字样式开启 tabular-nums (tnum) 防止跳动
 */
val CampusTypography = Typography(
  headlineMedium = TextStyle(
    fontSize = 24.sp,
    lineHeight = 29.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = (-0.55).sp,
  ),
  titleLarge = TextStyle(
    fontSize = 21.sp,
    lineHeight = 26.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = (-0.45).sp,
  ),
  titleMedium = TextStyle(
    fontSize = 16.sp,
    lineHeight = 21.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = (-0.2).sp,
  ),
  titleSmall = TextStyle(
    fontSize = 14.5.sp,
    lineHeight = 19.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = (-0.1).sp,
  ),
  bodyLarge = TextStyle(
    fontSize = 15.sp,
    lineHeight = 22.sp,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
  ),
  bodyMedium = TextStyle(
    fontSize = 13.5.sp,
    lineHeight = 19.sp,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
  ),
  bodySmall = TextStyle(
    fontSize = 12.sp,
    lineHeight = 17.sp,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.1.sp,
  ),
  labelLarge = TextStyle(
    fontSize = 13.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.sp,
  ),
  labelMedium = TextStyle(
    fontSize = 11.5.sp,
    lineHeight = 15.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.15.sp,
  ),
  labelSmall = TextStyle(
    fontSize = 10.5.sp,
    lineHeight = 14.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.25.sp,
  ),
)

val TabularStyle = TextStyle(fontFeatureSettings = "tnum")

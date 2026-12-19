package edu.zjnu.campus.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.SportsBasketball
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material.icons.rounded.SportsVolleyball
import androidx.compose.material.icons.rounded.Stadium
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 极简 Apple SF Symbols 风格的羽毛球矢量图标（24dp，1.8dp 圆角描边），
 * 自动随 Icon `tint` 着色，完美适配 OLED 深色与浅色模式。
 */
val BadmintonIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "Badminton",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  ).apply {
    val stroke = SolidColor(Color.Black)
    // 球托（底部半圆）
    path(
      stroke = stroke,
      strokeLineWidth = 1.85f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    ) {
      moveTo(5.2f, 15.6f)
      lineTo(8.4f, 18.8f)
      arcTo(2.4f, 2.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5.2f, 15.6f)
      close()
    }
    // 羽毛外轮廓（右上展开）
    path(
      stroke = stroke,
      strokeLineWidth = 1.85f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    ) {
      moveTo(5.8f, 15.0f)
      lineTo(13.2f, 4.2f)
      lineTo(16.6f, 7.4f)
      lineTo(19.8f, 10.8f)
      lineTo(9.0f, 18.2f)
    }
    // 羽毛中骨与束腰环线
    path(
      stroke = stroke,
      strokeLineWidth = 1.65f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    ) {
      moveTo(7.4f, 16.6f)
      lineTo(16.6f, 7.4f)
      moveTo(8.2f, 11.7f)
      lineTo(12.3f, 15.8f)
    }
  }.build()
}

/**
 * 极简 Apple SF Symbols 风格的乒乓球拍 + 球矢量图标（24dp）。
 */
val TableTennisIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "TableTennis",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  ).apply {
    val stroke = SolidColor(Color.Black)
    // 球拍圆形拍面
    path(
      stroke = stroke,
      strokeLineWidth = 1.85f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    ) {
      moveTo(15.2f, 14.2f)
      arcTo(6.2f, 6.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 6.4f, 5.4f)
      arcTo(6.2f, 6.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 15.2f, 14.2f)
      close()
    }
    // 拍柄与底胶分割线
    path(
      stroke = stroke,
      strokeLineWidth = 1.85f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    ) {
      moveTo(14.8f, 13.8f)
      lineTo(19.6f, 18.6f)
      moveTo(12.8f, 15.2f)
      lineTo(15.2f, 12.8f)
    }
    // 乒乓球（右上角小圆）
    path(
      stroke = stroke,
      strokeLineWidth = 1.8f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    ) {
      moveTo(20.6f, 6.2f)
      arcTo(2.1f, 2.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 16.4f, 6.2f)
      arcTo(2.1f, 2.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 20.6f, 6.2f)
    }
  }.build()
}

fun sportIconForVenue(name: String): ImageVector = sportIconForCategory(sportCategoryLabel(name))

fun sportIconForCategory(category: String): ImageVector = when (category) {
  "羽毛球" -> BadmintonIcon
  "乒乓球" -> TableTennisIcon
  "网球" -> Icons.Rounded.SportsTennis
  "排球" -> Icons.Rounded.SportsVolleyball
  "篮球" -> Icons.Rounded.SportsBasketball
  "足球" -> Icons.Rounded.SportsSoccer
  "游泳" -> Icons.Rounded.Pool
  "健身" -> Icons.Rounded.FitnessCenter
  else -> Icons.Rounded.Stadium
}

fun sportCategoryLabel(name: String): String = when {
  "羽毛球" in name -> "羽毛球"
  "乒乓" in name -> "乒乓球"
  "网球" in name -> "网球"
  "排球" in name -> "排球"
  "篮球" in name -> "篮球"
  "足球" in name -> "足球"
  "游泳" in name -> "游泳"
  "健身" in name || "体能" in name -> "健身"
  else -> "其他"
}

private val SPORT_ORDER = listOf("羽毛球", "网球", "乒乓球", "排球", "篮球", "足球", "游泳", "健身", "其他")

fun sportCategorySortIndex(category: String): Int =
  SPORT_ORDER.indexOf(category).let { if (it >= 0) it else SPORT_ORDER.size }

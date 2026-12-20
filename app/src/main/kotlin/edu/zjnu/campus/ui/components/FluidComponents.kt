package edu.zjnu.campus.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.ui.theme.CampusTheme

/**
 * Emil Kowalski 推荐的 UI 缓动曲线（比系统默认更有“发力感”与物理反馈）：
 * - EaseOut: 进入/退出、按压反馈（绝不对 UI 用 ease-in）
 * - EaseInOut: 屏内位移（分段滑块）
 * - EaseSheet: 抽屉/底部弹窗曲线
 */
object EmilEasing {
  val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
  val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
  val EaseSheet = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
}

/**
 * Emil 核心交互手感：按下瞬间在 GPU 合成层 `scale(0.97)`（120ms 强 ease-out），
 * 无布局重排，触碰立刻有响应。
 */
fun Modifier.fluidClickable(
  enabled: Boolean = true,
  haptic: Boolean = false,
  pressedScale: Float = 0.97f,
  onClick: () -> Unit,
): Modifier = composed {
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val hapticFeedback = LocalHapticFeedback.current
  val scale by animateFloatAsState(
    targetValue = if (pressed && enabled) pressedScale else 1f,
    animationSpec = tween(durationMillis = 120, easing = EmilEasing.EaseOut),
    label = "pressScale",
  )
  this
    .graphicsLayer {
      scaleX = scale
      scaleY = scale
    }
    .clickable(
      interactionSource = interactionSource,
      indication = null,
      enabled = enabled,
      onClick = {
        if (haptic) {
          hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onClick()
      },
    )
}

@Composable
fun FluidCard(
  modifier: Modifier = Modifier,
  radius: Dp = 18.dp,
  backgroundColor: Color = CampusTheme.palette.surface,
  content: @Composable ColumnScope.() -> Unit,
) {
  val p = CampusTheme.palette
  val shape = RoundedCornerShape(radius)
  Column(
    modifier = modifier
      .clip(shape)
      .background(backgroundColor)
      .border(width = 0.5.dp, color = p.hairline, shape = shape),
    content = content,
  )
}

@Composable
fun FluidHeader(
  kicker: String = "",
  title: String,
  modifier: Modifier = Modifier,
  titleContent: (@Composable () -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
  bottomContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
  val p = CampusTheme.palette
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(p.chromeBg)
      .statusBarsPadding(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 18.dp, end = 16.dp, top = 10.dp, bottom = if (bottomContent == null) 12.dp else 8.dp),
      verticalAlignment = if (kicker.isNotBlank()) Alignment.Bottom else Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        if (kicker.isNotBlank()) {
          Text(
            text = kicker,
            style = MaterialTheme.typography.labelMedium,
            color = p.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(Modifier.height(2.dp))
        }
        if (titleContent != null) {
          titleContent()
        } else {
          Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = p.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = actions,
      )
    }
    if (bottomContent != null) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        content = bottomContent,
      )
    }
    HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
  }
}

@Composable
fun FluidCircleIconButton(
  icon: ImageVector,
  contentDescription: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  loading: Boolean = false,
) {
  val p = CampusTheme.palette
  Box(
    modifier = Modifier
      .size(36.dp)
      .clip(CircleShape)
      .background(p.surface)
      .border(0.5.dp, p.hairline, CircleShape)
      .fluidClickable(enabled = enabled && !loading, haptic = true, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    if (loading) {
      CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = p.accent,
      )
    } else {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = Modifier.size(18.dp),
        tint = if (enabled) p.ink2 else p.muted.copy(alpha = 0.5f),
      )
    }
  }
}

@Composable
fun FluidSegmentedControl(
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val p = CampusTheme.palette
  val trackShape = RoundedCornerShape(12.dp)
  val pillShape = RoundedCornerShape(9.5.dp)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxWidth()
      .height(36.dp)
      .clip(trackShape)
      .background(p.surface2)
      .border(0.5.dp, p.hairline, trackShape)
      .padding(3.dp),
  ) {
    val segWidth = maxWidth / options.size.coerceAtLeast(1)
    val offsetX by animateDpAsState(
      targetValue = segWidth * selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0)),
      animationSpec = tween(durationMillis = 220, easing = EmilEasing.EaseInOut),
      label = "segOffset",
    )

    // 滑动选中滑块（仅位置位移，保持圆角不畸变）
    Box(
      modifier = Modifier
        .offset(x = offsetX)
        .width(segWidth)
        .fillMaxHeight()
        .clip(pillShape)
        .background(p.surface3)
        .border(0.5.dp, p.hairline, pillShape),
    )

    Row(modifier = Modifier.fillMaxSize()) {
      options.forEachIndexed { idx, label ->
        val selected = idx == selectedIndex
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .fluidClickable(haptic = true, pressedScale = 0.98f) { onSelect(idx) },
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) p.ink else p.muted,
          )
        }
      }
    }
  }
}

@Composable
fun FluidPillChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  accentStyle: Boolean = false,
  leadingIcon: ImageVector? = null,
) {
  val p = CampusTheme.palette
  val shape = RoundedCornerShape(12.dp)
  val bg = when {
    selected && accentStyle -> p.accentSoft
    selected -> p.accent
    else -> p.surface
  }
  val fg = when {
    selected && accentStyle -> p.accentInk
    selected -> p.accentOn
    else -> p.ink2
  }
  val iconTint = when {
    selected && accentStyle -> p.accentInk
    selected -> p.accentOn
    else -> p.accentInk
  }
  Row(
    modifier = modifier
      .clip(shape)
      .background(bg)
      .then(if (!selected) Modifier.border(0.5.dp, p.hairline, shape) else Modifier)
      .fluidClickable(enabled = enabled, haptic = true, onClick = onClick)
      .padding(horizontal = if (leadingIcon != null) 11.dp else 13.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (leadingIcon != null) {
      Icon(
        imageVector = leadingIcon,
        contentDescription = null,
        modifier = Modifier.size(15.dp),
        tint = iconTint,
      )
    }
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      color = fg,
      maxLines = 1,
    )
  }
}

@Composable
fun FluidPrimaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  loading: Boolean = false,
  shape: Shape = RoundedCornerShape(14.dp),
) {
  val p = CampusTheme.palette
  Box(
    modifier = modifier
      .height(48.dp)
      .clip(shape)
      .background(if (enabled) p.accent else p.surface2)
      .fluidClickable(enabled = enabled && !loading, haptic = true, onClick = onClick)
      .padding(horizontal = 18.dp),
    contentAlignment = Alignment.Center,
  ) {
    if (loading) {
      CircularProgressIndicator(
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
        color = p.accentOn,
      )
    } else {
      Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.5.sp),
        fontWeight = FontWeight.SemiBold,
        color = if (enabled) p.accentOn else p.muted,
      )
    }
  }
}

@Composable
fun FluidSecondaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  textColor: Color? = null,
  shape: Shape = RoundedCornerShape(14.dp),
) {
  val p = CampusTheme.palette
  Box(
    modifier = modifier
      .height(48.dp)
      .clip(shape)
      .background(p.surface2)
      .border(0.5.dp, p.hairline, shape)
      .fluidClickable(enabled = enabled, haptic = true, onClick = onClick)
      .padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
      fontWeight = FontWeight.Medium,
      color = textColor ?: if (enabled) p.ink else p.muted,
    )
  }
}

@Composable
fun FluidSwitch(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true,
) {
  val p = CampusTheme.palette
  val thumbOffset by animateDpAsState(
    targetValue = if (checked) 20.dp else 2.dp,
    animationSpec = tween(durationMillis = 180, easing = EmilEasing.EaseOut),
    label = "switchThumb",
  )
  Box(
    modifier = Modifier
      .width(46.dp)
      .height(28.dp)
      .clip(CircleShape)
      .background(if (checked) p.accent else p.surface2)
      .border(0.5.dp, if (checked) Color.Transparent else p.hairlineStrong, CircleShape)
      .fluidClickable(enabled = enabled, haptic = true, pressedScale = 0.95f) {
        onCheckedChange(!checked)
      },
    contentAlignment = Alignment.CenterStart,
  ) {
    Box(
      modifier = Modifier
        .offset(x = thumbOffset)
        .size(24.dp)
        .clip(CircleShape)
        .background(Color.White),
    )
  }
}

@Composable
fun FluidSectionTitle(
  text: String,
  modifier: Modifier = Modifier,
) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelMedium,
    color = CampusTheme.palette.muted,
    modifier = modifier.padding(start = 6.dp, bottom = 6.dp),
  )
}

@Composable
fun FluidSettingRow(
  title: String,
  subtitle: String? = null,
  valueText: String? = null,
  valueColor: Color? = null,
  showChevron: Boolean = false,
  trailing: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
) {
  val p = CampusTheme.palette
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .then(if (onClick != null) Modifier.fluidClickable(haptic = true, pressedScale = 0.985f, onClick = onClick) else Modifier)
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp),
        color = p.ink,
      )
      if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = p.muted,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (trailing != null) {
      trailing()
    } else if (valueText != null || showChevron) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (valueText != null) {
          Text(
            text = valueText,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = valueColor ?: p.muted,
          )
        }
        if (showChevron) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = p.muted.copy(alpha = 0.7f),
          )
        }
      }
    }
  }
}

@Composable
fun FluidInsetDivider() {
  HorizontalDivider(
    modifier = Modifier.padding(start = 16.dp),
    thickness = 0.5.dp,
    color = CampusTheme.palette.hairline,
  )
}

@Composable
fun StatusDot(
  color: Color = CampusTheme.palette.accent,
  size: Dp = 7.dp,
) {
  Box(
    modifier = Modifier
      .size(size)
      .clip(CircleShape)
      .background(color),
  )
}

data class BottomTabSpec(
  val label: String,
  val icon: ImageVector,
)

/**
 * 底部导航栏：半透明原生层次 + 0.5dp 顶部微线。
 * 按 Emil 频率规则：高频 Tab 切换零滑动动画，仅保留极轻按压缩放反馈。
 */
@Composable
fun FluidBottomNav(
  tabs: List<BottomTabSpec>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val p = CampusTheme.palette
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(p.chromeBg)
      .navigationBarsPadding(),
  ) {
    HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
      tabs.forEachIndexed { idx, tab ->
        val selected = idx == selectedIndex
        Column(
          modifier = Modifier
            .weight(1f)
            .fluidClickable(haptic = true, pressedScale = 0.94f) { onSelect(idx) }
            .padding(vertical = 3.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            modifier = Modifier.size(22.dp),
            tint = if (selected) p.accentInk else p.muted,
          )
          Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) p.accentInk else p.muted,
          )
        }
      }
    }
  }
}

/**
 * Sonner 风格悬浮轻提示：同轴进出（底部进入 280ms，退出快 ~25% 210ms），从 scale(0.96) 而非 scale(0) 起步。
 */
@Composable
fun SonnerToast(
  message: String?,
  modifier: Modifier = Modifier,
) {
  val p = CampusTheme.palette
  AnimatedVisibility(
    visible = !message.isNullOrBlank(),
    modifier = modifier,
    enter = slideInVertically(
      animationSpec = tween(280, easing = EmilEasing.EaseOut),
      initialOffsetY = { it / 2 },
    ) + fadeIn(tween(220, easing = EmilEasing.EaseOut)) + scaleIn(
      animationSpec = tween(260, easing = EmilEasing.EaseOut),
      initialScale = 0.96f,
    ),
    exit = slideOutVertically(
      animationSpec = tween(210, easing = EmilEasing.EaseOut),
      targetOffsetY = { it / 2 },
    ) + fadeOut(tween(180, easing = EmilEasing.EaseOut)) + scaleOut(
      animationSpec = tween(200, easing = EmilEasing.EaseOut),
      targetScale = 0.97f,
    ),
  ) {
    val text = message.orEmpty()
    val isError = "失败" in text || "过期" in text || "异常" in text || "无效" in text || "阻止" in text
    val shape = RoundedCornerShape(14.dp)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .clip(shape)
        .background(p.toastBg)
        .border(0.5.dp, p.hairlineStrong, shape)
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (isError) {
        StatusDot(color = p.danger, size = 8.dp)
      } else {
        Icon(
          imageVector = Icons.Default.Check,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
          tint = p.accent,
        )
      }
      Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = p.toastInk,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidPullToRefreshBox(
  isRefreshing: Boolean,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
  val p = CampusTheme.palette
  val state = rememberPullToRefreshState()
  PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    state = state,
    modifier = modifier,
    indicator = {
      PullToRefreshDefaults.Indicator(
        state = state,
        isRefreshing = isRefreshing,
        modifier = Modifier.align(Alignment.TopCenter),
        containerColor = p.surface3,
        color = p.accent,
      )
    },
    content = content,
  )
}

@Composable
fun FluidSkeletonBox(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(8.dp),
) {
  val p = CampusTheme.palette
  val transition = rememberInfiniteTransition(label = "skeleton")
  val alpha by transition.animateFloat(
    initialValue = 0.45f,
    targetValue = 0.9f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 850, easing = EmilEasing.EaseInOut),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "skeletonAlpha",
  )
  Box(
    modifier = modifier
      .clip(shape)
      .background(p.surface2.copy(alpha = alpha)),
  )
}

@Composable
fun FluidListSkeleton(
  cardCount: Int = 3,
  showSummary: Boolean = true,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (showSummary) {
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FluidSkeletonBox(modifier = Modifier.fillMaxWidth(0.55f).height(12.dp))
            FluidSkeletonBox(modifier = Modifier.fillMaxWidth(0.4f).height(26.dp))
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FluidSkeletonBox(modifier = Modifier.fillMaxWidth(0.55f).height(12.dp))
            FluidSkeletonBox(modifier = Modifier.fillMaxWidth(0.5f).height(26.dp))
          }
        }
      }
    }
    repeat(cardCount) { idx ->
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            FluidSkeletonBox(modifier = Modifier.fillMaxWidth(if (idx % 2 == 0) 0.56f else 0.44f).height(16.dp))
            FluidSkeletonBox(modifier = Modifier.width(56.dp).height(22.dp), shape = RoundedCornerShape(99.dp))
          }
          FluidSkeletonBox(modifier = Modifier.fillMaxWidth(0.75f).height(12.dp))
          FluidSkeletonBox(modifier = Modifier.fillMaxWidth(0.48f).height(12.dp))
        }
      }
    }
  }
}

@Composable
fun FluidSessionExpiredBanner(
  visible: Boolean,
  onReloginClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val p = CampusTheme.palette
  AnimatedVisibility(
    visible = visible,
    modifier = modifier,
    enter = expandVertically(tween(220, easing = EmilEasing.EaseOut)) + fadeIn(tween(180)),
    exit = shrinkVertically(tween(180, easing = EmilEasing.EaseOut)) + fadeOut(tween(150)),
  ) {
    Column(modifier = Modifier.fillMaxWidth().background(p.surface2)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatusDot(color = p.danger, size = 7.dp)
          Text(
            text = "登录已过期，当前显示离线缓存",
            style = MaterialTheme.typography.bodySmall,
            color = p.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(p.accentSoft)
            .fluidClickable(haptic = true, onClick = onReloginClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
          Text(
            text = "重新登录",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = p.accentInk,
          )
        }
      }
      HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
    }
  }
}

@Composable
fun FluidExpiredCard(
  title: String,
  message: String,
  onReloginClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val p = CampusTheme.palette
  Box(modifier = modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
    FluidCard(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        StatusDot(color = p.danger, size = 9.dp)
        Text(title, style = MaterialTheme.typography.titleMedium, color = p.ink)
        Text(
          text = message,
          style = MaterialTheme.typography.bodySmall,
          color = p.muted,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        FluidPrimaryButton(
          text = "重新登录",
          onClick = onReloginClick,
          modifier = Modifier.fillMaxWidth(0.7f),
        )
      }
    }
  }
}

package edu.zjnu.campus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.data.model.SelectedBookingCell
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.components.EmilEasing
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidCircleIconButton
import edu.zjnu.campus.ui.components.FluidHeader
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidPillChip
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidSecondaryButton
import edu.zjnu.campus.ui.components.FluidSwitch
import edu.zjnu.campus.ui.components.StatusDot
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VenuesScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette

  if (!ui.isLoggedIn && ui.venues.isEmpty()) {
    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
      FluidHeader(kicker = "体育场馆实时看板", title = "场地预约")
      Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(p.accentSoft),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Default.SportsTennis, null, Modifier.size(26.dp), tint = p.accentInk)
          }
          Text("体育场馆空闲看板", style = MaterialTheme.typography.titleMedium, color = p.ink)
          Text(
            text = "先在「账号」页登录统一身份认证，即可实时查看全校 7 个场馆空闲情况并手动确认预约。",
            style = MaterialTheme.typography.bodyMedium,
            color = p.muted,
            textAlign = TextAlign.Center,
          )
          Spacer(Modifier.height(4.dp))
          FluidPrimaryButton(
            text = "前往账号登录",
            onClick = { vm.selectTab(AppTab.ACCOUNT) },
            modifier = Modifier.fillMaxWidth(0.7f),
          )
        }
      }
    }
    return
  }

  Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
    Column(modifier = Modifier.fillMaxSize()) {
      FluidHeader(
        kicker = "体育场馆实时看板",
        title = "场地预约",
        actions = {
          FluidCircleIconButton(
            icon = Icons.Default.Refresh,
            contentDescription = "刷新空闲",
            loading = ui.isLoadingVenues,
            onClick = { vm.refreshCurrentVenue() },
          )
        },
        bottomContent = if (ui.venues.isNotEmpty()) {
          {
            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(ui.venues, key = { it.id }) { venue ->
                FluidPillChip(
                  label = venue.name,
                  selected = ui.selectedVenue?.id == venue.id,
                  onClick = { vm.selectVenue(venue) },
                )
              }
            }
          }
        } else null,
      )

      val day = ui.daySchedule
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        when {
          ui.isLoadingVenues && day == null -> {
            CircularProgressIndicator(
              modifier = Modifier.align(Alignment.Center).size(26.dp),
              strokeWidth = 2.5.dp,
              color = p.accent,
            )
          }
          day == null -> {
            Column(
              modifier = Modifier.align(Alignment.Center).padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text("暂无场馆数据", style = MaterialTheme.typography.bodyMedium, color = p.muted)
              FluidSecondaryButton(text = "重新加载场馆", onClick = { vm.loadVenues() })
            }
          }
          else -> {
            val freeSlots = day.slots.filter { it.freeCourts.isNotEmpty() }
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = if (ui.selectedCells.isNotEmpty()) 96.dp else 20.dp,
              ),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              // 日期切换与限额条
              item {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.venueDates.forEach { d ->
                      FluidPillChip(
                        label = "${d.shortLabel} ${d.week}",
                        selected = ui.selectedDate?.date == d.date,
                        accentStyle = true,
                        onClick = { vm.selectVenueDate(d) },
                      )
                    }
                  }
                  Text(
                    text = "限 ${day.maxCourts} 片 · ${day.maxSlotsPerCourt} 时段",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = p.muted,
                  )
                }
              }

              if (day.errorMessage != null) {
                item {
                  FluidCard(modifier = Modifier.fillMaxWidth(), backgroundColor = p.dangerSoft) {
                    Text(
                      text = "${day.venue.name}（${day.date.date}）：${day.errorMessage}",
                      modifier = Modifier.padding(16.dp),
                      style = MaterialTheme.typography.bodyMedium,
                      color = p.danger,
                    )
                  }
                }
              } else if (freeSlots.isEmpty()) {
                item {
                  FluidCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Text("该日期暂无空闲时段", style = MaterialTheme.typography.titleSmall, color = p.ink)
                      Text("当前所有场次均已约满或已过时段", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                  }
                }
              } else {
                itemsIndexed(freeSlots, key = { idx, it -> "${idx}_${it.timeRange}" }) { _, slot ->
                  FluidCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                      ) {
                        Text(
                          text = slot.timeRange,
                          style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                          color = p.ink,
                        )
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                          StatusDot(color = p.accent, size = 6.dp)
                          Text(
                            text = "${slot.freeCourts.size} 片空闲",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = p.accentInk,
                          )
                        }
                      }

                      FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        slot.freeCourts.forEach { cell ->
                          val isSelected = ui.selectedCells.any { it.cell.priceId == cell.priceId }
                          val label = buildString {
                            append(cell.seatNumber)
                            if (cell.fieldType == "2") append(" (余${cell.leftNum})")
                            append(" ¥${cell.timePrice}")
                          }
                          val chipShape = RoundedCornerShape(11.dp)
                          Box(
                            modifier = Modifier
                              .clip(chipShape)
                              .background(if (isSelected) p.accent else p.surface2)
                              .then(if (!isSelected) Modifier.border(0.5.dp, p.hairline, chipShape) else Modifier)
                              .fluidClickable(haptic = true) {
                                vm.toggleCourtSelection(
                                  SelectedBookingCell(
                                    venue = day.venue,
                                    date = day.date.date,
                                    timeRange = slot.timeRange,
                                    cell = cell,
                                  )
                                )
                              }
                              .padding(horizontal = 12.dp, vertical = 7.dp),
                          ) {
                            Text(
                              text = label,
                              style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.5.sp,
                                fontFeatureSettings = "tnum",
                              ),
                              fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                              color = if (isSelected) p.accentOn else p.ink,
                            )
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    // 底部悬浮已选操作条（Emil 240ms ease-out + scale(0.96 -> 1)）
    AnimatedVisibility(
      visible = ui.selectedCells.isNotEmpty(),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(horizontal = 14.dp, vertical = 12.dp),
      enter = slideInVertically(tween(240, easing = EmilEasing.EaseOut)) { it / 2 } +
        fadeIn(tween(200, easing = EmilEasing.EaseOut)) +
        scaleIn(tween(240, easing = EmilEasing.EaseOut), initialScale = 0.96f),
      exit = slideOutVertically(tween(190, easing = EmilEasing.EaseOut)) { it / 2 } +
        fadeOut(tween(160, easing = EmilEasing.EaseOut)) +
        scaleOut(tween(190, easing = EmilEasing.EaseOut), targetScale = 0.97f),
    ) {
      val shape = RoundedCornerShape(16.dp)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(shape)
          .background(p.ctaBarBg)
          .border(0.5.dp, p.hairlineStrong, shape)
          .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
          Text(
            text = "已选 ${ui.selectedCells.size} 项场地",
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = p.ctaBarInk,
          )
          Text(
            text = ui.selectedCells.joinToString("、") { "${it.timeRange} ${it.cell.seatNumber}" },
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = p.ctaBarInk.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(p.accent)
            .fluidClickable(haptic = true) { vm.openOrderPreview() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
          Text(
            text = "核对预约",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = p.accentOn,
          )
        }
      }
    }
  }

  // 手动预约确认单 BottomSheet（默认 Dry-Run 预览，人工确认后单次提交）
  ui.orderPreview?.let { preview ->
    var dryRunOnly by remember(preview) { mutableStateOf(true) }
    ModalBottomSheet(
      onDismissRequest = { if (!ui.isSubmittingOrder) vm.dismissOrderPreview() },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = p.sheetBg,
      contentColor = p.ink,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("人工核对 · 单笔提交", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Text("确认场馆预约", style = MaterialTheme.typography.titleLarge, color = p.ink)
        }

        FluidCard(modifier = Modifier.fillMaxWidth()) {
          val first = ui.selectedCells.firstOrNull()
          if (first != null) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("场馆", style = MaterialTheme.typography.bodyMedium, color = p.muted)
              Text(first.venue.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = p.ink)
            }
            FluidInsetDivider()
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("日期", style = MaterialTheme.typography.bodyMedium, color = p.muted)
              Text(first.date, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium, color = p.ink)
            }
            FluidInsetDivider()
          }
          ui.selectedCells.forEach { s ->
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("${s.timeRange} · ${s.cell.seatNumber}", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = p.ink)
              Text("¥${s.cell.timePrice}", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = p.ink2)
            }
            FluidInsetDivider()
          }
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("合计金额", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = p.ink)
            Text("¥${preview.totalPrice}", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = p.accentInk)
          }
        }

        if (preview.warnings.isNotEmpty()) {
          FluidCard(modifier = Modifier.fillMaxWidth(), backgroundColor = p.dangerSoft) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              preview.warnings.forEach { w ->
                Text(w, style = MaterialTheme.typography.bodySmall, color = p.danger)
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text("仅 Dry-Run 预览", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = p.ink)
            Text("仅核对请求体，不真实提交订单", style = MaterialTheme.typography.bodySmall, color = p.muted)
          }
          FluidSwitch(checked = dryRunOnly, onCheckedChange = { dryRunOnly = it })
        }

        if (dryRunOnly) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 150.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(p.surface2)
              .border(0.5.dp, p.hairline, RoundedCornerShape(12.dp))
              .verticalScroll(rememberScrollState())
              .padding(12.dp),
          ) {
            Text(
              text = preview.jsonBody,
              fontFamily = FontFamily.Monospace,
              fontSize = 11.sp,
              lineHeight = 15.sp,
              color = p.ink2,
            )
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FluidSecondaryButton(
            text = "取消",
            onClick = { vm.dismissOrderPreview() },
            enabled = !ui.isSubmittingOrder,
            modifier = Modifier.weight(1f),
          )
          if (dryRunOnly) {
            FluidPrimaryButton(
              text = "关闭预览",
              onClick = { vm.dismissOrderPreview() },
              modifier = Modifier.weight(1.3f),
            )
          } else {
            FluidPrimaryButton(
              text = "确认提交单笔预约",
              loading = ui.isSubmittingOrder,
              enabled = preview.warnings.isEmpty(),
              onClick = { vm.confirmAndSubmitOrder() },
              modifier = Modifier.weight(1.3f),
            )
          }
        }
      }
    }
  }
}

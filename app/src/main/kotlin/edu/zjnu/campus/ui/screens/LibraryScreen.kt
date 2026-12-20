package edu.zjnu.campus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.data.model.LibraryAreaNode
import edu.zjnu.campus.data.model.LibraryDryRunPreview
import edu.zjnu.campus.data.model.LibrarySeatBooking
import edu.zjnu.campus.data.model.LibrarySeatItem
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidCircleIconButton
import edu.zjnu.campus.ui.components.FluidExpiredCard
import edu.zjnu.campus.ui.components.FluidHeader
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidListSkeleton
import edu.zjnu.campus.ui.components.FluidPillChip
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidPullToRefreshBox
import edu.zjnu.campus.ui.components.FluidSecondaryButton
import edu.zjnu.campus.ui.components.FluidSegmentedControl
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  var cancelTarget by remember { mutableStateOf<LibrarySeatBooking?>(null) }

  Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
    FluidHeader(
      title = "空间",
      actions = {
        FluidCircleIconButton(
          icon = Icons.Default.Refresh,
          contentDescription = if (ui.showMyLibraryTab) "刷新我的座位" else "刷新座位状态",
          loading = if (ui.showMyLibraryTab) ui.isLoadingLibraryOrders else ui.isLoadingLibrary,
          onClick = { vm.refreshCurrentLibrary() },
        )
      },
      bottomContent = {
        FluidSegmentedControl(
          options = listOf("找座位", "我的座位"),
          selectedIndex = if (ui.showMyLibraryTab) 1 else 0,
          onSelect = { idx -> vm.setLibrarySubTab(showBookings = idx == 1) },
        )
      },
    )

    FluidPullToRefreshBox(
      isRefreshing = if (ui.showMyLibraryTab) ui.isLoadingLibraryOrders else ui.isLoadingLibrary,
      onRefresh = { vm.refreshCurrentLibrary() },
      modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
      AnimatedContent(
        targetState = ui.showMyLibraryTab,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        label = "librarySubTab",
      ) { showBookings ->
        if (showBookings) {
          MyLibraryBookingsSection(
            bookings = ui.myLibraryBookings,
            isLoading = ui.isLoadingLibraryOrders,
            isSessionExpired = ui.isSessionExpired,
            onBrowseSeats = { vm.setLibrarySubTab(showBookings = false) },
            onCancelClick = { cancelTarget = it },
            onRelogin = { vm.openRelogin() },
          )
        } else {
          LibrarySeatsSection(ui = ui, vm = vm)
        }
      }
    }
  }

  // 确认预约 BottomSheet（人工核对后单笔提交）
  ui.libraryPreview?.let { preview ->
    LibraryConfirmSheet(
      preview = preview,
      isSubmitting = ui.isSubmittingLibraryOrder,
      onConfirm = { vm.confirmAndSubmitLibrarySeat() },
      onDismiss = { if (!ui.isSubmittingLibraryOrder) vm.dismissLibraryPreview() },
    )
  }

  // 取消座位预约二次确认 BottomSheet
  cancelTarget?.let { rec ->
    LibraryCancelConfirmSheet(
      booking = rec,
      isCanceling = ui.isCancelingLibraryOrder,
      onConfirm = {
        vm.cancelLibraryBooking(rec) {
          cancelTarget = null
        }
      },
      onDismiss = { if (!ui.isCancelingLibraryOrder) cancelTarget = null },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibrarySeatsSection(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette

  if (ui.isSessionExpired && ui.libraryTree.isEmpty()) {
    FluidExpiredCard(
      title = "登录已过期",
      message = "图书馆座位需要联网实时查询，重新登录后即可查看并选座。",
      onReloginClick = { vm.openRelogin() },
    )
    return
  }

  if (ui.isLoadingLibrary && ui.libraryTree.isEmpty()) {
    FluidListSkeleton(cardCount = 3, showSummary = false)
    return
  }

  if (ui.libraryTree.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(p.accentSoft),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Default.LocalLibrary, null, Modifier.size(26.dp), tint = p.accentInk)
        }
        Text("图书馆空间状态", style = MaterialTheme.typography.titleMedium, color = p.ink)
        Text(
          text = "查询各阅览室实时余座，人工选座确认后单笔预约。",
          style = MaterialTheme.typography.bodySmall,
          color = p.muted,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        FluidPrimaryButton(
          text = "加载空间与座位",
          loading = ui.isLoadingLibrary,
          onClick = { vm.loadLibraryHome() },
          modifier = Modifier.fillMaxWidth(0.7f),
        )
      }
    }
    return
  }

  val activeBuilding = ui.selectedLibraryBuilding ?: ui.libraryTree.first()
  val hasFloorLevel = activeBuilding.children.any { it.children.isNotEmpty() }
  val floors = if (hasFloorLevel) activeBuilding.children else emptyList()
  val activeFloor = if (hasFloorLevel) ui.selectedLibraryFloor ?: floors.firstOrNull() else null
  val areas = if (hasFloorLevel) activeFloor?.children.orEmpty() else activeBuilding.children
  val activeArea = ui.selectedLibraryArea ?: areas.firstOrNull()
  val dateChoices = ui.libraryAreaDates.ifEmpty { ui.libraryDates }
  val segments = ui.selectedLibraryDate?.segments.orEmpty()

  val freeCount = remember(ui.librarySeats) { ui.librarySeats.count { it.isFree } }
  val displayedSeats = remember(ui.librarySeats, ui.libraryFreeOnly) {
    if (ui.libraryFreeOnly) ui.librarySeats.filter { it.isFree } else ui.librarySeats
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. 第一级：馆舍选择
    item(key = "building_row") {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ui.libraryTree, key = { it.id }) { building ->
          FluidPillChip(
            label = formatAreaLabel(building),
            leadingIcon = Icons.Default.LocalLibrary,
            selected = activeBuilding.id == building.id,
            onClick = { vm.selectLibraryBuilding(building) },
          )
        }
      }
    }

    // 2. 第二/三级：楼层 -> 区域 + 日期/时段
    item(key = "space_selector_card") {
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          if (hasFloorLevel && floors.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("选择楼层", style = MaterialTheme.typography.labelMedium, color = p.muted)
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                floors.forEach { floor ->
                  FluidPillChip(
                    label = formatAreaLabel(floor),
                    selected = activeFloor?.id == floor.id,
                    accentStyle = true,
                    onClick = { vm.selectLibraryFloor(floor) },
                  )
                }
              }
            }
            HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
          }

          if (areas.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("选择阅览区域", style = MaterialTheme.typography.labelMedium, color = p.muted)
                Text(
                  text = "${areas.size} 个区域",
                  style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                  color = p.muted,
                )
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                areas.forEach { area ->
                  FluidPillChip(
                    label = formatAreaLabel(area),
                    selected = activeArea?.id == area.id,
                    accentStyle = true,
                    onClick = { vm.selectLibraryArea(area) },
                  )
                }
              }
            }
          }

          if (dateChoices.isNotEmpty() || segments.isNotEmpty()) {
            HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
            if (dateChoices.isNotEmpty()) {
              LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(dateChoices, key = { it.day }) { d ->
                  val label = if (d.tipLabel.isNotBlank()) "${d.shortLabel} ${d.tipLabel}" else d.shortLabel
                  FluidPillChip(
                    label = label,
                    selected = ui.selectedLibraryDate?.day == d.day,
                    onClick = { vm.selectLibraryDate(d) },
                  )
                }
              }
            }
            if (segments.isNotEmpty()) {
              LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(segments, key = { it.id }) { seg ->
                  FluidPillChip(
                    label = seg.label,
                    selected = ui.selectedLibrarySegment?.id == seg.id,
                    accentStyle = true,
                    onClick = { vm.selectLibrarySegment(seg) },
                  )
                }
              }
            }
          }
        }
      }
    }

    // 3. 座位状态列表
    item(key = "seats_card") {
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column {
              Text(
                text = activeArea?.name ?: "座位列表",
                style = MaterialTheme.typography.titleSmall,
                color = p.ink,
              )
              Text(
                text = "空闲 $freeCount / 共 ${ui.librarySeats.size} 座 · 点击空闲座预约",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = p.muted,
              )
            }
            FluidPillChip(
              label = if (ui.libraryFreeOnly) "仅看空闲" else "全部座位",
              selected = ui.libraryFreeOnly,
              accentStyle = true,
              onClick = { vm.toggleLibraryFreeOnly(!ui.libraryFreeOnly) },
            )
          }

          HorizontalDivider(thickness = 0.5.dp, color = p.hairline)

          when {
            ui.isLoadingLibrary -> {
              Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(
                  modifier = Modifier.size(22.dp),
                  strokeWidth = 2.dp,
                  color = p.accent,
                )
              }
            }
            displayedSeats.isEmpty() -> {
              Text(
                text = when {
                  ui.librarySeats.isEmpty() && ui.librarySeatNotice.isNotBlank() -> ui.librarySeatNotice
                  ui.librarySeats.isEmpty() -> "该时段暂无座位数据"
                  else -> "当前时段暂无空闲座位，可切「全部座位」查看状态。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
              )
            }
            else -> {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                displayedSeats.forEach { seat ->
                  SeatChip(
                    seat = seat,
                    onClick = {
                      if (seat.isFree) {
                        vm.openLibrarySeatDryRun(seat)
                      }
                    },
                  )
                }
              }
            }
          }
        }
      }
    }

    // 底部规则提示
    ui.libraryConfig?.let { cfg ->
      if (cfg.newOpenTime.isNotBlank() || cfg.startTime.isNotBlank()) {
        item(key = "library_rules_footer") {
          val ruleLine = buildList {
            if (cfg.newOpenTime.isNotBlank()) add("每日 ${cfg.newOpenTime} 开放次日预约")
            if (cfg.startTime.isNotBlank() && cfg.endTime.isNotBlank()) add("开放 ${cfg.startTime}–${cfg.endTime}")
            if (cfg.cancelLimitMin < 0) add("开始后 ${-cfg.cancelLimitMin} 分钟内签到")
          }.joinToString(" · ")
          Text(
            text = ruleLine,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = p.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SeatChip(
  seat: LibrarySeatItem,
  onClick: () -> Unit,
) {
  val p = CampusTheme.palette
  val shape = RoundedCornerShape(10.dp)
  val bg = if (seat.isFree) p.accentSoft else p.surface2
  val fg = if (seat.isFree) p.accentInk else p.muted
  Box(
    modifier = Modifier
      .clip(shape)
      .background(bg)
      .border(0.5.dp, if (seat.isFree) p.accent.copy(alpha = 0.25f) else p.hairline, shape)
      .then(if (seat.isFree) Modifier.fluidClickable(haptic = true, onClick = onClick) else Modifier)
      .padding(horizontal = 11.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = if (seat.isFree) seat.name else "${seat.name} · ${seat.statusLabel}",
      style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
      fontWeight = if (seat.isFree) FontWeight.SemiBold else FontWeight.Normal,
      color = fg,
      maxLines = 1,
    )
  }
}

@Composable
private fun MyLibraryBookingsSection(
  bookings: List<LibrarySeatBooking>,
  isLoading: Boolean,
  isSessionExpired: Boolean,
  onBrowseSeats: () -> Unit,
  onCancelClick: (LibrarySeatBooking) -> Unit,
  onRelogin: () -> Unit,
) {
  val p = CampusTheme.palette

  if (isSessionExpired && bookings.isEmpty()) {
    FluidExpiredCard(
      title = "登录已过期",
      message = "重新登录后即可查看你的图书馆座位预约记录。",
      onReloginClick = onRelogin,
    )
    return
  }

  if (isLoading && bookings.isEmpty()) {
    FluidListSkeleton(cardCount = 2, showSummary = true)
    return
  }

  val activeCount = bookings.count { it.canCancelPreview }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "lib_summary") {
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.weight(1f).padding(16.dp)) {
            Text("当前有效座位", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Spacer(Modifier.height(4.dp))
            Text(
              text = "$activeCount",
              style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
              color = if (activeCount > 0) p.accentInk else p.ink,
            )
          }
          Box(
            modifier = Modifier
              .width(0.5.dp)
              .height(64.dp)
              .align(Alignment.CenterVertically)
              .background(p.hairline),
          )
          Column(modifier = Modifier.weight(1f).padding(16.dp)) {
            Text("全部记录", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Spacer(Modifier.height(4.dp))
            Text(
              text = "${bookings.size}",
              style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
              color = p.ink,
            )
          }
        }
      }
    }

    if (bookings.isEmpty()) {
      item(key = "lib_empty") {
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("暂无座位预约记录", style = MaterialTheme.typography.titleSmall, color = p.ink)
            Text("切换到「找座位」查看各阅览室当前空闲情况。", style = MaterialTheme.typography.bodySmall, color = p.muted)
            Spacer(Modifier.height(6.dp))
            FluidPrimaryButton(
              text = "查看空闲座位",
              onClick = onBrowseSeats,
              modifier = Modifier.fillMaxWidth(0.68f),
            )
          }
        }
      }
    } else {
      itemsIndexed(bookings, key = { idx, it -> "${idx}_${it.id}" }) { _, rec ->
        val isLive = rec.canCancelPreview
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                  text = rec.spaceName,
                  style = MaterialTheme.typography.titleMedium,
                  color = p.ink,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (rec.seatName.isNotBlank()) {
                  Text(
                    text = "座位 ${rec.seatName}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = p.muted,
                  )
                }
              }
              Box(
                modifier = Modifier
                  .clip(CircleShape)
                  .background(if (isLive) p.accentSoft else p.surface2)
                  .padding(horizontal = 10.dp, vertical = 4.dp),
              ) {
                Text(
                  text = rec.statusName,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = if (isLive) p.accentInk else p.muted,
                )
              }
            }

            HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${rec.day} ${rec.startTime}–${rec.endTime}".trim(),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = p.ink2,
              )
              if (rec.canCancelPreview) {
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.dangerSoft)
                    .border(0.5.dp, p.danger.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                    .fluidClickable(haptic = true) { onCancelClick(rec) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                  Text(
                    text = "取消预约",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = p.danger,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryConfirmSheet(
  preview: LibraryDryRunPreview,
  isSubmitting: Boolean,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val p = CampusTheme.palette

  ModalBottomSheet(
    onDismissRequest = { if (!isSubmitting) onDismiss() },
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
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.accentSoft),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.LocalLibrary,
            contentDescription = null,
            modifier = Modifier.size(21.dp),
            tint = p.accentInk,
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text("人工核对 · 单笔提交", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Text(preview.title, style = MaterialTheme.typography.titleLarge, color = p.ink)
        }
      }

      FluidCard(modifier = Modifier.fillMaxWidth()) {
        preview.summaryRows.forEachIndexed { idx, (k, v) ->
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(k, style = MaterialTheme.typography.bodyMedium, color = p.muted)
            Text(
              text = v,
              style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
              fontWeight = FontWeight.Medium,
              color = p.ink,
              textAlign = TextAlign.End,
              modifier = Modifier.padding(start = 12.dp),
            )
          }
          if (idx < preview.summaryRows.lastIndex) FluidInsetDivider()
        }
      }

      Text(
        text = preview.noteText,
        style = MaterialTheme.typography.bodySmall,
        color = p.muted,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FluidSecondaryButton(
          text = "取消",
          onClick = onDismiss,
          enabled = !isSubmitting,
          modifier = Modifier.weight(1f),
        )
        FluidPrimaryButton(
          text = "确认预约",
          loading = isSubmitting,
          enabled = preview.seatId.isNotBlank() && preview.segmentId.isNotBlank(),
          onClick = onConfirm,
          modifier = Modifier.weight(1.3f),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryCancelConfirmSheet(
  booking: LibrarySeatBooking,
  isCanceling: Boolean,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val p = CampusTheme.palette
  ModalBottomSheet(
    onDismissRequest = { if (!isCanceling) onDismiss() },
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = p.sheetBg,
    contentColor = p.ink,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.dangerSoft),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.LocalLibrary,
            contentDescription = null,
            modifier = Modifier.size(21.dp),
            tint = p.danger,
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text("取消操作不可撤销", style = MaterialTheme.typography.labelMedium, color = p.danger)
          Text("确认取消该座位预约？", style = MaterialTheme.typography.titleLarge, color = p.ink)
        }
      }

      FluidCard(modifier = Modifier.fillMaxWidth()) {
        val infoRows = buildList {
          add("空间区域" to booking.spaceName)
          if (booking.seatName.isNotBlank()) add("座位编号" to booking.seatName)
          val timeText = "${booking.day} ${booking.startTime}–${booking.endTime}".trim()
          if (timeText.isNotBlank()) add("预约时段" to timeText)
          if (booking.statusName.isNotBlank()) add("当前状态" to booking.statusName)
        }
        infoRows.forEachIndexed { idx, (k, v) ->
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(k, style = MaterialTheme.typography.bodyMedium, color = p.muted)
            Text(
              text = v,
              style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
              fontWeight = FontWeight.Medium,
              color = p.ink,
              textAlign = TextAlign.End,
              modifier = Modifier.padding(start = 14.dp),
            )
          }
          if (idx < infoRows.lastIndex) FluidInsetDivider()
        }
      }

      Text(
        text = "确认后将向图书馆系统提交取消申请并释放该座位，能否取消以学校签到/取消时限为准。",
        style = MaterialTheme.typography.bodySmall,
        color = p.muted,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FluidSecondaryButton(
          text = "暂不取消",
          onClick = onDismiss,
          enabled = !isCanceling,
          modifier = Modifier.weight(1f),
        )
        Box(
          modifier = Modifier
            .weight(1.3f)
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCanceling) p.surface2 else p.danger)
            .fluidClickable(enabled = !isCanceling, haptic = true, onClick = onConfirm),
          contentAlignment = Alignment.Center,
        ) {
          if (isCanceling) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = p.danger,
            )
          } else {
            Text(
              text = "确认取消",
              style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.5.sp),
              fontWeight = FontWeight.SemiBold,
              color = Color.White,
            )
          }
        }
      }
    }
  }
}

private fun formatAreaLabel(node: LibraryAreaNode): String {
  val free = node.freeCount
  val total = node.totalCount
  return if (free != null && total != null && total > 0) {
    "${node.name} $free/$total"
  } else if (free != null) {
    "${node.name} 余$free"
  } else {
    node.name
  }
}

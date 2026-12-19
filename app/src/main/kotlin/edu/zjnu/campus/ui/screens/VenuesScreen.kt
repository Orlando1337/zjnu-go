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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.data.TycgRepository
import edu.zjnu.campus.data.model.MyBookingRecord
import edu.zjnu.campus.data.model.SelectedBookingCell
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
import edu.zjnu.campus.ui.components.FluidSegmentedControl
import edu.zjnu.campus.ui.components.FluidSwitch
import edu.zjnu.campus.ui.components.StatusDot
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.components.sportCategoryLabel
import edu.zjnu.campus.ui.components.sportCategorySortIndex
import edu.zjnu.campus.ui.components.sportIconForCategory
import edu.zjnu.campus.ui.components.sportIconForVenue
import edu.zjnu.campus.ui.theme.CampusTheme

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VenuesScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  var cancelTarget by remember { mutableStateOf<MyBookingRecord?>(null) }

  Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
    Column(modifier = Modifier.fillMaxSize()) {
      FluidHeader(
        kicker = if (ui.showMyBookingsTab) "订单与退场管理" else "浙江师范大学体育场馆",
        title = "场馆",
        actions = {
          FluidCircleIconButton(
            icon = Icons.Default.Refresh,
            contentDescription = if (ui.showMyBookingsTab) "刷新预约记录" else "刷新空闲场地",
            loading = if (ui.showMyBookingsTab) ui.isLoadingOrders else ui.isLoadingVenues,
            onClick = {
              if (ui.showMyBookingsTab) vm.loadMyBookings() else vm.refreshCurrentVenue()
            },
          )
        },
        bottomContent = {
          FluidSegmentedControl(
            options = listOf("空闲场地", "我的预约"),
            selectedIndex = if (ui.showMyBookingsTab) 1 else 0,
            onSelect = { idx -> vm.setVenuesSubTab(showBookings = idx == 1) },
          )
        },
      )

      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (ui.showMyBookingsTab) {
          MyBookingsSection(
            ui = ui,
            onBrowseVenues = { vm.setVenuesSubTab(showBookings = false) },
            onRequestCancel = { cancelTarget = it },
          )
        } else {
          VenueAvailabilitySection(
            ui = ui,
            vm = vm,
          )
        }
      }
    }

    // 底部悬浮已选操作条（仅空闲场地视图下展示，无价格字段）
    AnimatedVisibility(
      visible = !ui.showMyBookingsTab && ui.selectedCells.isNotEmpty(),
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
      val firstVenueName = ui.selectedCells.firstOrNull()?.venue?.name.orEmpty()
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(shape)
          .background(p.ctaBarBg)
          .border(0.5.dp, p.hairlineStrong, shape)
          .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier = Modifier
              .size(34.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(p.accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = sportIconForVenue(firstVenueName),
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = p.accent,
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = firstVenueName.ifBlank { "已选 ${ui.selectedCells.size} 项场地" },
              style = MaterialTheme.typography.titleSmall,
              color = p.ctaBarInk,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = ui.selectedCells.joinToString("、") {
                "${it.timeRange} ${TycgRepository.formatCourtNumber(it.cell.seatNumber)}"
              },
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
              color = p.ctaBarInk.copy(alpha = 0.72f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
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

  // 手动预约确认单 BottomSheet（仅展示场馆名、日期、时段与几号场；免费场次不展示 0 元价格）
  ui.orderPreview?.let { preview ->
    var dryRunOnly by remember(preview) { mutableStateOf(true) }
    val hasPositivePrice = (preview.totalPrice.toDoubleOrNull() ?: 0.0) > 0.0
    val first = ui.selectedCells.firstOrNull()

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
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (first != null) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.accentSoft),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = sportIconForVenue(first.venue.name),
                contentDescription = null,
                modifier = Modifier.size(21.dp),
                tint = p.accentInk,
              )
            }
          }
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("人工核对 · 单笔提交", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Text("确认场地预约", style = MaterialTheme.typography.titleLarge, color = p.ink)
          }
        }

        FluidCard(modifier = Modifier.fillMaxWidth()) {
          if (first != null) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("场地名称", style = MaterialTheme.typography.bodyMedium, color = p.muted)
              Text(
                text = first.venue.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = p.ink,
                textAlign = TextAlign.End,
                modifier = Modifier.padding(start = 12.dp),
              )
            }
            FluidInsetDivider()
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("预约日期", style = MaterialTheme.typography.bodyMedium, color = p.muted)
              Text(
                text = first.date,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = p.ink,
              )
            }
            FluidInsetDivider()
          }

          ui.selectedCells.forEachIndexed { idx, s ->
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = s.timeRange,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = p.ink,
              )
              Text(
                text = TycgRepository.formatCourtNumber(s.cell.seatNumber),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = p.accentInk,
              )
            }
            if (idx < ui.selectedCells.lastIndex || hasPositivePrice) {
              FluidInsetDivider()
            }
          }

          if (hasPositivePrice) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("合计金额", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = p.ink)
              Text("¥${preview.totalPrice}", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = p.accentInk)
            }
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
              text = "确认预约",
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

  // 退场地 / 取消预约二次确认 BottomSheet
  cancelTarget?.let { rec ->
    val isPendingOrder = rec.orderStatus == 2
    ModalBottomSheet(
      onDismissRequest = { if (!ui.isCancelingOrder) cancelTarget = null },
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
              imageVector = sportIconForVenue(rec.title),
              contentDescription = null,
              modifier = Modifier.size(21.dp),
              tint = p.danger,
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("退场操作不可撤销", style = MaterialTheme.typography.labelMedium, color = p.danger)
            Text(
              text = if (isPendingOrder) "确认取消该预约订单？" else "确认退掉该场地？",
              style = MaterialTheme.typography.titleLarge,
              color = p.ink,
            )
          }
        }

        FluidCard(modifier = Modifier.fillMaxWidth()) {
          val infoRows = buildList {
            add("场地名称" to rec.title)
            if (rec.courtField.isNotBlank()) add("场次信息" to rec.courtField)
            if (rec.timeText.isNotBlank()) add("预约时间" to rec.timeText)
            if (rec.statusText.isNotBlank()) add("当前状态" to rec.statusText)
            if (rec.orderItemId.isNotBlank()) add("订单编号" to rec.orderItemId)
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
          text = "确认后将向场馆系统提交退场申请并释放该时段名额，能否退场以学校开场前规定时限为准。",
          style = MaterialTheme.typography.bodySmall,
          color = p.muted,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FluidSecondaryButton(
            text = "暂不退场",
            onClick = { cancelTarget = null },
            enabled = !ui.isCancelingOrder,
            modifier = Modifier.weight(1f),
          )
          Box(
            modifier = Modifier
              .weight(1.3f)
              .height(48.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(if (ui.isCancelingOrder) p.surface2 else p.danger)
              .fluidClickable(enabled = !ui.isCancelingOrder, haptic = true) {
                vm.cancelBooking(rec) {
                  cancelTarget = null
                }
              },
            contentAlignment = Alignment.Center,
          ) {
            if (ui.isCancelingOrder) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = p.danger,
              )
            } else {
              Text(
                text = if (isPendingOrder) "确认取消" else "确认退场地",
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VenueAvailabilitySection(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  val day = ui.daySchedule

  when {
    ui.isLoadingVenues && day == null -> {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
          modifier = Modifier.size(26.dp),
          strokeWidth = 2.5.dp,
          color = p.accent,
        )
      }
    }
    day == null -> {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text("暂无场馆数据", style = MaterialTheme.typography.bodyMedium, color = p.muted)
          FluidSecondaryButton(text = "重新加载场馆", onClick = { vm.loadVenues() })
        }
      }
    }
    else -> {
      val venuesBySport = remember(ui.venues) {
        ui.venues
          .groupBy { sportCategoryLabel(it.name) }
          .entries
          .sortedBy { sportCategorySortIndex(it.key) }
      }
      val activeSport = remember(ui.selectedVenue, day.venue, venuesBySport) {
        val curName = (ui.selectedVenue ?: day.venue).name
        sportCategoryLabel(curName)
      }
      val matchingVenues = remember(venuesBySport, activeSport) {
        venuesBySport.firstOrNull { it.key == activeSport }?.value.orEmpty()
      }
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
        // 1. 第一级：运动种类选择（羽毛球 / 网球 / 乒乓球 / 排球…）
        if (venuesBySport.isNotEmpty()) {
          item(key = "sport_category_selector") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(venuesBySport, key = { it.key }) { (category, _) ->
                FluidPillChip(
                  label = category,
                  leadingIcon = sportIconForCategory(category),
                  selected = category == activeSport,
                  onClick = { vm.selectSportCategory(category) },
                )
              }
            }
          }
        }

        // 2. 第二级：选择该运动对应的具体场馆 + 日期切换（无价格展示）
        item(key = "venue_banner") {
          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = sportIconForCategory(activeSport),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = p.accentInk,
                  )
                  Text(
                    text = "选择${activeSport}场馆",
                    style = MaterialTheme.typography.titleSmall,
                    color = p.ink,
                  )
                }
                Text(
                  text = "${matchingVenues.size} 个场馆",
                  style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                  color = p.muted,
                )
              }

              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                matchingVenues.forEach { venue ->
                  FluidPillChip(
                    label = venue.name,
                    selected = ui.selectedVenue?.id == venue.id,
                    accentStyle = true,
                    onClick = { vm.selectVenue(venue) },
                  )
                }
              }

              HorizontalDivider(thickness = 0.5.dp, color = p.hairline)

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
                      onClick = { vm.selectVenueDate(d) },
                    )
                  }
                }
                Text(
                  text = "共 ${day.totalFields} 片 · 限 ${day.maxCourts} 片 ${day.maxSlotsPerCourt} 时段",
                  style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                  color = p.muted,
                  textAlign = TextAlign.End,
                  modifier = Modifier.padding(start = 8.dp),
                )
              }
            }
          }
        }

        // 3. 空闲时段与几号场列表（不含价格）
        if (day.errorMessage != null) {
          item(key = "venue_error") {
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
          item(key = "venue_empty") {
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
                    val courtLabel = buildString {
                      append(TycgRepository.formatCourtNumber(cell.seatNumber))
                      if (cell.fieldType == "2") append(" · 余${cell.leftNum}")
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
                        .padding(horizontal = 13.dp, vertical = 7.5.dp),
                    ) {
                      Text(
                        text = courtLabel,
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

@Composable
private fun MyBookingsSection(
  ui: CampusUiState,
  onBrowseVenues: () -> Unit,
  onRequestCancel: (MyBookingRecord) -> Unit,
) {
  val p = CampusTheme.palette

  if (ui.isLoadingOrders && ui.myBookings.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      CircularProgressIndicator(
        modifier = Modifier.size(26.dp),
        strokeWidth = 2.5.dp,
        color = p.accent,
      )
    }
    return
  }

  val activeCount = ui.myBookings.count { it.canCancel || ("待" in it.statusText || "已预约" in it.statusText || "成功" in it.statusText || "已支付" in it.statusText) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "orders_summary") {
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.weight(1f).padding(16.dp)) {
            Text("当前有效预约", style = MaterialTheme.typography.labelMedium, color = p.muted)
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
              text = "${ui.myBookings.size}",
              style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
              color = p.ink,
            )
          }
        }
      }
    }

    if (ui.myBookings.isEmpty()) {
      item(key = "orders_empty") {
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("暂无场地预约记录", style = MaterialTheme.typography.titleSmall, color = p.ink)
            Text("切换到「空闲场地」看看今明两天还有哪些空场吧。", style = MaterialTheme.typography.bodySmall, color = p.muted)
            Spacer(Modifier.height(6.dp))
            FluidPrimaryButton(
              text = "查看空闲场地",
              onClick = onBrowseVenues,
              modifier = Modifier.fillMaxWidth(0.68f),
            )
          }
        }
      }
    } else {
      itemsIndexed(
        ui.myBookings,
        key = { idx, rec -> "${idx}_${rec.id}_${rec.orderItemId}_${rec.title}" },
      ) { _, rec ->
        val isLive = rec.canCancel || ("待" in rec.statusText || "已预约" in rec.statusText || "已支付" in rec.statusText || "成功" in rec.statusText)
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isLive) p.accentSoft else p.surface2),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = sportIconForVenue(rec.title),
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = if (isLive) p.accentInk else p.muted,
                  )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = rec.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (rec.venueName.isNotBlank() && rec.venueName != rec.title) {
                    Text(
                      text = rec.venueName,
                      style = MaterialTheme.typography.bodySmall,
                      color = p.muted,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }

              if (rec.statusText.isNotBlank()) {
                Box(
                  modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isLive) p.accentSoft else p.surface2)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                  Text(
                    text = rec.statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isLive) p.accentInk else p.muted,
                  )
                }
              }
            }

            if (rec.courtField.isNotBlank() || rec.timeText.isNotBlank() || rec.courtNo.isNotBlank() || rec.date.isNotBlank()) {
              HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (rec.courtField.isNotBlank()) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                  ) {
                    Text("场次", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    Text(
                      text = rec.courtField,
                      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                      fontWeight = FontWeight.Medium,
                      color = p.ink,
                      textAlign = TextAlign.End,
                      modifier = Modifier.padding(start = 12.dp),
                    )
                  }
                }
                if (rec.timeText.isNotBlank()) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text("时段", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    Text(
                      text = rec.timeText,
                      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                      fontWeight = FontWeight.Medium,
                      color = p.ink,
                    )
                  }
                }
                if (rec.courtNo.isNotBlank()) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text("入场码", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    Text(
                      text = rec.courtNo,
                      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                      fontWeight = FontWeight.SemiBold,
                      color = p.accentInk,
                    )
                  }
                }
                if (rec.date.isNotBlank()) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text("下单时间", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    Text(
                      text = rec.date,
                      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                      color = p.muted,
                    )
                  }
                }
              }
            }

            if (rec.canCancel) {
              HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.dangerSoft)
                    .fluidClickable(haptic = true) { onRequestCancel(rec) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                  Text(
                    text = if (rec.orderStatus == 2) "取消订单" else "退场地",
                    style = MaterialTheme.typography.labelLarge,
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

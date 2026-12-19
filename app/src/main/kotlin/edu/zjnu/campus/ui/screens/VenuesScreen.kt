package edu.zjnu.campus.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.data.model.SelectedBookingCell
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VenuesScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  if (!ui.isLoggedIn && ui.venues.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.SportsTennis, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text("体育场馆空闲看板", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("请先在「账号」页完成统一身份认证登录，即可实时查看全校 7 个场馆空闲情况并手动预约。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { vm.selectTab(AppTab.ACCOUNT) }) { Text("前往登录") }
      }
    }
    return
  }

  Column(modifier = Modifier.fillMaxSize()) {
    // 场馆选择条 + 日期选择条
    Surface(tonalElevation = 2.dp) {
      Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("浙师大体育场馆", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          IconButton(onClick = { vm.refreshCurrentVenue() }, enabled = !ui.isLoadingVenues) {
            if (ui.isLoadingVenues) {
              CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Default.Refresh, contentDescription = "刷新空闲")
            }
          }
        }

        LazyRow(
          contentPadding = PaddingValues(horizontal = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(ui.venues, key = { it.id }) { venue ->
            FilterChip(
              selected = ui.selectedVenue?.id == venue.id,
              onClick = { vm.selectVenue(venue) },
              label = { Text(venue.name) },
            )
          }
        }

        if (ui.venueDates.isNotEmpty()) {
          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ui.venueDates.forEach { d ->
              FilterChip(
                selected = ui.selectedDate?.date == d.date,
                onClick = { vm.selectVenueDate(d) },
                label = { Text("${d.shortLabel} ${d.week}") },
              )
            }
          }
        }
      }
    }

    val day = ui.daySchedule
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when {
        ui.isLoadingVenues && day == null -> {
          CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
        day == null -> {
          Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("暂无场馆数据")
            OutlinedButton(onClick = { vm.loadVenues() }) { Text("加载场馆列表") }
          }
        }
        day.errorMessage != null -> {
          Card(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
          ) {
            Text(
              text = "${day.venue.name}（${day.date.date}）：${day.errorMessage}",
              modifier = Modifier.padding(16.dp),
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
        else -> {
          val freeSlots = day.slots.filter { it.freeCourts.isNotEmpty() }
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            item {
              Text(
                text = "共 ${day.totalFields} 片场地 · 限约 ${day.maxCourts} 片/单场 ${day.maxSlotsPerCourt} 时段 · 空闲时段 ${freeSlots.size}/${day.slots.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (freeSlots.isEmpty()) {
              item {
                Card(modifier = Modifier.fillMaxWidth()) {
                  Text(
                    text = "该日期当前无空闲时段（均已约满或已过时段）",
                    modifier = Modifier.padding(16.dp),
                  )
                }
              }
            } else {
              itemsIndexed(freeSlots, key = { idx, it -> "${idx}_${it.timeRange}" }) { _, slot ->
                Card(modifier = Modifier.fillMaxWidth()) {
                  Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(slot.timeRange, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                      Text(
                        "${slot.freeCourts.size} 片空闲",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                    FlowRow(
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      slot.freeCourts.forEach { cell ->
                        val isSelected = ui.selectedCells.any { it.cell.priceId == cell.priceId }
                        val label = buildString {
                          append(cell.seatNumber)
                          if (cell.fieldType == "2") append("(余${cell.leftNum})")
                          append(" ¥${cell.timePrice}")
                        }
                        FilterChip(
                          selected = isSelected,
                          onClick = {
                            vm.toggleCourtSelection(
                              SelectedBookingCell(
                                venue = day.venue,
                                date = day.date.date,
                                timeRange = slot.timeRange,
                                cell = cell,
                              )
                            )
                          },
                          label = { Text(label, fontSize = 12.sp) },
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

    // 底部手动选场操作栏
    if (ui.selectedCells.isNotEmpty()) {
      Surface(tonalElevation = 6.dp, shadowElevation = 4.dp) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("已选 ${ui.selectedCells.size} 项", fontWeight = FontWeight.Bold)
            Text(
              text = ui.selectedCells.joinToString("、") { "${it.timeRange} ${it.cell.seatNumber}" },
              style = MaterialTheme.typography.bodySmall,
              maxLines = 1,
            )
          }
          Button(onClick = { vm.openOrderPreview() }) {
            Text("查看确认单")
          }
        }
      }
    }
  }

  // 手动确认单对话框（默认支持 Dry-Run 请求预览，人工确认后单次提交）
  ui.orderPreview?.let { preview ->
    var dryRunOnly by remember(preview) { mutableStateOf(true) }
    AlertDialog(
      onDismissRequest = { if (!ui.isSubmittingOrder) vm.dismissOrderPreview() },
      title = { Text("手动预约确认单", fontWeight = FontWeight.Bold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val first = ui.selectedCells.firstOrNull()
          if (first != null) {
            Text("场馆：${first.venue.name}")
            Text("日期：${first.date}")
          }
          ui.selectedCells.forEach { s ->
            Text("• ${s.timeRange} | 场地 ${s.cell.seatNumber} | ¥${s.cell.timePrice}")
          }
          Text("合计：¥${preview.totalPrice}", fontWeight = FontWeight.Bold)

          if (preview.warnings.isNotEmpty()) {
            preview.warnings.forEach { w ->
              Text("⚠ $w", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("仅 Dry-Run 预览（不提交）", style = MaterialTheme.typography.bodySmall)
            Switch(checked = dryRunOnly, onCheckedChange = { dryRunOnly = it })
          }

          if (dryRunOnly) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant,
              shape = MaterialTheme.shapes.small,
            ) {
              Text(
                text = preview.jsonBody,
                modifier = Modifier.padding(8.dp),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
              )
            }
          }
        }
      },
      confirmButton = {
        if (dryRunOnly) {
          TextButton(onClick = { vm.dismissOrderPreview() }) { Text("关闭预览") }
        } else {
          Button(
            onClick = { vm.confirmAndSubmitOrder() },
            enabled = !ui.isSubmittingOrder && preview.warnings.isEmpty(),
          ) {
            Text(if (ui.isSubmittingOrder) "提交中…" else "确认提交单笔预约")
          }
        }
      },
      dismissButton = {
        if (!dryRunOnly) {
          TextButton(onClick = { vm.dismissOrderPreview() }, enabled = !ui.isSubmittingOrder) {
            Text("取消")
          }
        }
      },
    )
  }
}

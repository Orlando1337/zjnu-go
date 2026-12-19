package edu.zjnu.campus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidCircleIconButton
import edu.zjnu.campus.ui.components.FluidHeader
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.theme.CampusTheme

@Composable
fun OrdersScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette

  Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
    FluidHeader(
      kicker = "场馆订单记录",
      title = "我的预约",
      actions = {
        if (ui.isLoggedIn) {
          FluidCircleIconButton(
            icon = Icons.Default.Refresh,
            contentDescription = "刷新预约记录",
            loading = ui.isLoadingOrders,
            onClick = { vm.loadMyBookings() },
          )
        }
      },
    )

    if (!ui.isLoggedIn && ui.myBookings.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(p.accentSoft),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Default.ConfirmationNumber, null, Modifier.size(26.dp), tint = p.accentInk)
          }
          Text("我的场地预约", style = MaterialTheme.typography.titleMedium, color = p.ink)
          Text(
            text = "请先在「账号」页登录统一身份认证以查看预约记录。",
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
      return
    }

    val activeCount = ui.myBookings.count { rec ->
      val s = rec.statusText
      "待" in s || "已预约" in s || "成功" in s || "进行" in s
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f).padding(16.dp)) {
              Text("待入场 / 有效", style = MaterialTheme.typography.labelMedium, color = p.muted)
              Spacer(Modifier.height(4.dp))
              Text(
                text = "$activeCount",
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = p.ink,
              )
            }
            Box(
              modifier = Modifier
                .width(0.5.dp)
                .height(68.dp)
                .align(Alignment.CenterVertically)
                .background(p.hairline),
            )
            Column(modifier = Modifier.weight(1f).padding(16.dp)) {
              Text("预约记录", style = MaterialTheme.typography.labelMedium, color = p.muted)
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

      if (ui.myBookings.isEmpty() && !ui.isLoadingOrders) {
        item {
          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text("暂无场地预约记录", style = MaterialTheme.typography.titleSmall, color = p.ink)
              Text("去场馆看板看看今天和明天还有哪些空场吧。", style = MaterialTheme.typography.bodySmall, color = p.muted)
              Spacer(Modifier.height(6.dp))
              FluidPrimaryButton(
                text = "查看空闲场馆",
                onClick = { vm.selectTab(AppTab.VENUES) },
                modifier = Modifier.fillMaxWidth(0.68f),
              )
            }
          }
        }
      } else {
        itemsIndexed(ui.myBookings) { _, rec ->
          val isLive = "待" in rec.statusText || "已预约" in rec.statusText || "成功" in rec.statusText
          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                  Text(rec.title, style = MaterialTheme.typography.titleMedium, color = p.ink)
                  if (rec.date.isNotBlank() && rec.timeText.isBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(rec.date, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = p.muted)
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

              if (rec.date.isNotBlank() || rec.timeText.isNotBlank()) {
                HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = rec.date.ifBlank { "预约时段" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = p.muted,
                  )
                  if (rec.timeText.isNotBlank()) {
                    Text(
                      text = rec.timeText,
                      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                      fontWeight = FontWeight.Medium,
                      color = p.ink,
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

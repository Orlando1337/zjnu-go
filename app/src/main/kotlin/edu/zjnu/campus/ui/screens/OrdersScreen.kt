package edu.zjnu.campus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel

@Composable
fun OrdersScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  if (!ui.isLoggedIn && ui.myBookings.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.ConfirmationNumber, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text("我的场地预约", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("请先在「账号」页登录统一身份认证以查看预约记录。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { vm.selectTab(AppTab.ACCOUNT) }) { Text("前往登录") }
      }
    }
    return
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Surface(tonalElevation = 2.dp) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("我的预约记录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = { vm.loadMyBookings() }, enabled = !ui.isLoadingOrders) {
          if (ui.isLoadingOrders) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Default.Refresh, contentDescription = "刷新预约记录")
          }
        }
      }
    }

    if (ui.myBookings.isEmpty() && !ui.isLoadingOrders) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("暂无场地预约记录", color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        itemsIndexed(ui.myBookings) { idx, rec ->
          Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("${idx + 1}. ${rec.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              if (rec.date.isNotBlank()) Text("日期：${rec.date}", style = MaterialTheme.typography.bodySmall)
              if (rec.timeText.isNotBlank()) Text("时段：${rec.timeText}", style = MaterialTheme.typography.bodySmall)
              if (rec.statusText.isNotBlank()) {
                Text("状态：${rec.statusText}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              }
            }
          }
        }
      }
    }
  }
}

package edu.zjnu.campus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidHeader
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidPillChip
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidSecondaryButton
import edu.zjnu.campus.ui.components.FluidSectionTitle
import edu.zjnu.campus.ui.components.FluidSettingRow
import edu.zjnu.campus.ui.components.FluidSwitch
import edu.zjnu.campus.ui.components.StatusDot
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme
import edu.zjnu.campus.ui.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  var showThemeSheet by remember { mutableStateOf(false) }
  var showTermDateSheet by remember { mutableStateOf(false) }
  var showUpdateSourceSheet by remember { mutableStateOf(false) }

  val textFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = p.accent,
    unfocusedBorderColor = p.hairlineStrong,
    focusedContainerColor = p.surface2,
    unfocusedContainerColor = p.surface2,
    focusedTextColor = p.ink,
    unfocusedTextColor = p.ink,
    focusedLabelColor = p.accentInk,
    unfocusedLabelColor = p.muted,
    cursorColor = p.accent,
  )

  Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
    FluidHeader(kicker = "个人账号与系统设置", title = "账号")

    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      // 1. 账号状态卡片（已登录 / 未登录）
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              StatusDot(color = if (ui.isLoggedIn) p.accent else p.muted, size = 8.dp)
              Text(
                text = if (ui.isLoggedIn) "已登录" else "未登录",
                style = MaterialTheme.typography.titleMedium,
                color = p.ink,
              )
            }
            Spacer(Modifier.height(4.dp))
            Text(
              text = "统一身份认证 · 可信设备 ****${ui.deviceBfpTail}",
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
              color = p.muted,
            )
          }
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(10.dp))
              .background(p.surface2)
              .border(0.5.dp, p.hairline, RoundedCornerShape(10.dp))
              .fluidClickable(enabled = !ui.isAuthLoading, haptic = true) {
                vm.checkSessionSilently(showToast = true)
              }
              .padding(horizontal = 14.dp, vertical = 8.dp),
          ) {
            Text(
              text = if (ui.isAuthLoading) "检测中" else "检测状态",
              style = MaterialTheme.typography.labelLarge,
              color = p.ink,
            )
          }
        }
      }

      // 2. 分组设置：外观与课表
      Column {
        FluidSectionTitle("外观与课表")
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          FluidSettingRow(
            title = "外观主题",
            valueText = ui.themeMode.label,
            showChevron = true,
            onClick = { showThemeSheet = true },
          )
          FluidInsetDivider()
          FluidSettingRow(
            title = "后台自动同步课表",
            subtitle = "每 12 小时联网拉取最新课表",
            trailing = {
              FluidSwitch(
                checked = ui.autoSyncEnabled,
                onCheckedChange = { vm.toggleAutoSync(it) },
              )
            },
          )
          FluidInsetDivider()
          FluidSettingRow(
            title = "第 1 周周一日期",
            valueText = ui.termStartDate,
            showChevron = true,
            onClick = { showTermDateSheet = true },
          )
        }
      }

      // 3. 分组设置：应用云更新
      Column {
        FluidSectionTitle("应用更新")
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          val sourceSummary = buildString {
            append(ui.updateSource.ifBlank { "未配置更新源" })
            val mirrorHost = ui.updateMirrorPrefix
              .removePrefix("https://")
              .removePrefix("http://")
              .trimEnd('/')
            if (mirrorHost.isNotEmpty()) append(" · $mirrorHost") else append(" · 直连")
          }
          FluidSettingRow(
            title = if (ui.isCheckingUpdate) "正在检查更新…" else "检查云更新",
            subtitle = sourceSummary,
            valueText = "v${ui.currentVersionName}",
            valueColor = p.accentInk,
            onClick = { if (!ui.isCheckingUpdate) vm.checkForUpdate(silent = false) },
          )
          FluidInsetDivider()
          FluidSettingRow(
            title = "启动时自动检查更新",
            trailing = {
              FluidSwitch(
                checked = ui.autoCheckUpdate,
                onCheckedChange = { vm.toggleAutoCheckUpdate(it) },
              )
            },
          )
          FluidInsetDivider()
          FluidSettingRow(
            title = "更新源与镜像设置",
            valueText = "配置",
            showChevron = true,
            onClick = { showUpdateSourceSheet = true },
          )
        }
      }

      // 4. 退出账号操作（退出后返回全屏登录页）
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .fluidClickable(haptic = true, pressedScale = 0.985f) { vm.logout(resetDeviceBfp = false) }
            .padding(vertical = 14.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "退出登录",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = p.ink,
          )
        }
        FluidInsetDivider()
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .fluidClickable(haptic = true, pressedScale = 0.985f) { vm.logout(resetDeviceBfp = true) }
            .padding(vertical = 14.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "退出并重置设备标识",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = p.danger,
          )
        }
      }

      Text(
        text = "浙师大助手 v${ui.currentVersionName} (${ui.currentVersionCode})",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
      )
    }
  }

  // 外观主题选择 Sheet
  if (showThemeSheet) {
    ModalBottomSheet(
      onDismissRequest = { showThemeSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = p.sheetBg,
      contentColor = p.ink,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("外观主题", style = MaterialTheme.typography.titleLarge, color = p.ink)
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          ThemeMode.entries.forEachIndexed { idx, mode ->
            val selected = ui.themeMode == mode
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .fluidClickable(haptic = true) {
                  vm.setThemeMode(mode)
                  showThemeSheet = false
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = mode.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) p.accentInk else p.ink,
              )
              if (selected) {
                Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = p.accentInk)
              }
            }
            if (idx < ThemeMode.entries.lastIndex) FluidInsetDivider()
          }
        }
      }
    }
  }

  // 开学日期编辑 Sheet
  if (showTermDateSheet) {
    var dateDraft by remember(ui.termStartDate) { mutableStateOf(ui.termStartDate) }
    ModalBottomSheet(
      onDismissRequest = { showTermDateSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = p.sheetBg,
      contentColor = p.ink,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("课表周次基准", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Text("设置第 1 周周一日期", style = MaterialTheme.typography.titleLarge, color = p.ink)
        }
        OutlinedTextField(
          value = dateDraft,
          onValueChange = { dateDraft = it },
          label = { Text("格式 YYYY-MM-DD") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          colors = textFieldColors,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FluidSecondaryButton(text = "取消", onClick = { showTermDateSheet = false }, modifier = Modifier.weight(1f))
          FluidPrimaryButton(
            text = "保存",
            onClick = {
              vm.updateTermStartDate(dateDraft)
              showTermDateSheet = false
            },
            modifier = Modifier.weight(1.3f),
          )
        }
      }
    }
  }

  // 云更新源设置 Sheet
  if (showUpdateSourceSheet) {
    var sourceDraft by remember(ui.updateSource) { mutableStateOf(ui.updateSource) }
    var mirrorDraft by remember(ui.updateMirrorPrefix) { mutableStateOf(ui.updateMirrorPrefix) }
    ModalBottomSheet(
      onDismissRequest = { showUpdateSourceSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = p.sheetBg,
      contentColor = p.ink,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("GitHub Releases / 自定义 Manifest", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Text("更新源与镜像设置", style = MaterialTheme.typography.titleLarge, color = p.ink)
        }
        OutlinedTextField(
          value = sourceDraft,
          onValueChange = { sourceDraft = it },
          label = { Text("仓库 (owner/repo) 或 version.json URL") },
          placeholder = { Text("Orlando1337/zjnu-go") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          colors = textFieldColors,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = mirrorDraft,
          onValueChange = { mirrorDraft = it },
          label = { Text("加速镜像前缀（留空直连）") },
          placeholder = { Text("https://gh-proxy.com/") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          colors = textFieldColors,
          modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidPillChip(
            label = "gh-proxy.com 加速",
            selected = mirrorDraft.trim().startsWith("https://gh-proxy.com"),
            accentStyle = true,
            onClick = { mirrorDraft = "https://gh-proxy.com/" },
          )
          FluidPillChip(
            label = "直连 GitHub",
            selected = mirrorDraft.trim().isEmpty(),
            accentStyle = true,
            onClick = { mirrorDraft = "" },
          )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FluidSecondaryButton(text = "取消", onClick = { showUpdateSourceSheet = false }, modifier = Modifier.weight(1f))
          FluidPrimaryButton(
            text = "保存设置",
            onClick = {
              vm.saveUpdateSettings(sourceDraft, mirrorDraft)
              showUpdateSourceSheet = false
            },
            modifier = Modifier.weight(1.3f),
          )
        }
      }
    }
  }
}

package edu.zjnu.campus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import edu.zjnu.campus.data.model.UpdateCheckResult
import edu.zjnu.campus.data.model.UpdateDownloadState
import edu.zjnu.campus.ui.components.BottomTabSpec
import edu.zjnu.campus.ui.components.FluidBottomNav
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidSecondaryButton
import edu.zjnu.campus.ui.components.FluidSessionExpiredBanner
import edu.zjnu.campus.ui.components.SonnerToast
import edu.zjnu.campus.ui.screens.AccountScreen
import edu.zjnu.campus.ui.screens.GradesScreen
import edu.zjnu.campus.ui.screens.LibraryScreen
import edu.zjnu.campus.ui.screens.LoginScreen
import edu.zjnu.campus.ui.screens.ScheduleScreen
import edu.zjnu.campus.ui.screens.VenuesScreen
import edu.zjnu.campus.ui.theme.CampusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CampusApp(vm: CampusViewModel = viewModel()) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val p = CampusTheme.palette

  LaunchedEffect(ui.snackbarMessage) {
    if (!ui.snackbarMessage.isNullOrBlank()) {
      delay(2600L)
      vm.clearSnackbar()
    }
  }

  val tabSpecs = remember {
    listOf(
      BottomTabSpec(AppTab.SCHEDULE.label, Icons.Default.CalendarMonth),
      BottomTabSpec(AppTab.GRADES.label, Icons.Default.School),
      BottomTabSpec(AppTab.VENUES.label, Icons.Default.SportsTennis),
      BottomTabSpec(AppTab.LIBRARY.label, Icons.Default.LocalLibrary),
      BottomTabSpec(AppTab.ACCOUNT.label, Icons.Default.Person),
    )
  }

  Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
    if (!ui.isLoggedIn) {
      // 新用户或主动退出时进入全屏统一身份认证登录门禁
      LoginScreen(ui = ui, vm = vm, dismissible = false)
    } else {
      Column(modifier = Modifier.fillMaxSize()) {
        // 主内容区（底部同级 Tab 瞬切，保证高频切换跟手）
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              when (ui.currentTab) {
                AppTab.SCHEDULE -> ScheduleScreen(ui = ui, vm = vm)
                AppTab.GRADES -> GradesScreen(ui = ui, vm = vm)
                AppTab.VENUES -> VenuesScreen(ui = ui, vm = vm)
                AppTab.LIBRARY -> LibraryScreen(ui = ui, vm = vm)
                AppTab.ACCOUNT -> AccountScreen(ui = ui, vm = vm)
              }
            }
            FluidSessionExpiredBanner(
              visible = ui.isSessionExpired && ui.currentTab != AppTab.ACCOUNT,
              onReloginClick = { vm.openRelogin() },
            )
          }
        }

        FluidBottomNav(
          tabs = tabSpecs,
          selectedIndex = AppTab.entries.indexOf(ui.currentTab).coerceAtLeast(0),
          onSelect = { idx -> vm.selectTab(AppTab.entries[idx]) },
        )
      }

      if (ui.showLoginOverlay) {
        LoginScreen(ui = ui, vm = vm, dismissible = true)
      }
    }

    // Sonner 风格悬浮轻提示（位于底部导航栏上方，带安全边距）
    SonnerToast(
      message = ui.snackbarMessage,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = if (ui.isLoggedIn && !ui.showLoginOverlay) 72.dp else 20.dp),
    )
  }

  ui.availableUpdate?.let { update ->
    key(update.latest.versionName.ifBlank { update.latest.versionCode.toString() }) {
      CloudUpdateSheet(
        update = update,
        downloadState = ui.updateDownloadState,
        vm = vm,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudUpdateSheet(
  update: UpdateCheckResult,
  downloadState: UpdateDownloadState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var isDismissing by remember { mutableStateOf(false) }
  var needInstallPermissionHint by remember { mutableStateOf(false) }

  fun triggerInstall(apkPath: String) {
    if (!vm.canInstallPackages()) {
      needInstallPermissionHint = true
      context.startActivity(vm.createUnknownSourcesIntent())
      return
    }
    needInstallPermissionHint = false
    context.startActivity(vm.createInstallApkIntent(apkPath))
  }

  fun dismissSmoothly() {
    if (isDismissing) return
    isDismissing = true
    scope.launch {
      try {
        sheetState.hide()
      } finally {
        vm.dismissUpdateDialog()
      }
    }
  }

  if (downloadState is UpdateDownloadState.ReadyToInstall) {
    LaunchedEffect(downloadState.apkPath) {
      val versionKey = update.latest.versionName.ifBlank { update.latest.versionCode.toString() }
      if (vm.consumeAutoLaunchInstaller(versionKey)) {
        triggerInstall(downloadState.apkPath)
      }
    }
  }

  val isBusy = downloadState is UpdateDownloadState.Downloading || downloadState is UpdateDownloadState.Verifying
  val sizeMb = if (update.latest.sizeBytes > 0) {
    String.format("%.1f MB", update.latest.sizeBytes / (1024.0 * 1024.0))
  } else {
    ""
  }

  ModalBottomSheet(
    onDismissRequest = {
      if (!isBusy && !update.latest.forceUpdate && !isDismissing) {
        isDismissing = true
        vm.dismissUpdateDialog()
      }
    },
    sheetState = sheetState,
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
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val metaLine = buildString {
          append("v${update.currentVersionName} → v${update.latest.versionName}")
          if (sizeMb.isNotEmpty()) append(" · $sizeMb")
        }
        Text(
          text = metaLine,
          style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          color = p.accentInk,
        )
        Text(
          text = update.displayName.ifBlank { "发现新版本 v${update.latest.versionName}" },
          style = MaterialTheme.typography.titleLarge,
          color = p.ink,
        )
      }

      if (update.latest.releaseNotes.isNotBlank()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 180.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(p.surface)
            .border(0.5.dp, p.hairline, RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        ) {
          Text(
            text = update.latest.releaseNotes,
            style = MaterialTheme.typography.bodyMedium,
            color = p.ink2,
          )
        }
      }

      when (downloadState) {
        UpdateDownloadState.Idle -> {
          Text(
            text = if (update.latest.sha256.isNotBlank()) {
              "下载完成后将自动校验完整性，覆盖安装保留当前登录态与课表缓存。"
            } else {
              "覆盖安装保留当前登录态与课表缓存。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = p.muted,
          )
        }
        is UpdateDownloadState.Downloading -> {
          val total = downloadState.totalBytes
          val dl = downloadState.downloadedBytes
          if (total > 0L) {
            val progress = (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
              progress = { progress },
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
              color = p.accent,
              trackColor = p.surface2,
            )
            val pct = (progress * 100).toInt()
            val dlMb = String.format("%.1f", dl / (1024.0 * 1024.0))
            val totMb = String.format("%.1f", total / (1024.0 * 1024.0))
            Text(
              text = "正在下载 $pct% · $dlMb / $totMb MB",
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
              color = p.ink2,
            )
          } else {
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
              color = p.accent,
              trackColor = p.surface2,
            )
            val dlMb = String.format("%.1f", dl / (1024.0 * 1024.0))
            Text(
              text = "正在下载 $dlMb MB",
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
              color = p.ink2,
            )
          }
        }
        UpdateDownloadState.Verifying -> {
          LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
            color = p.accent,
            trackColor = p.surface2,
          )
          Text("正在校验 APK 完整性 (SHA-256)…", style = MaterialTheme.typography.bodySmall, color = p.ink2)
        }
        is UpdateDownloadState.ReadyToInstall -> {
          Text(
            text = if (needInstallPermissionHint) {
              "APK 校验通过！请先在系统设置中允许「浙师大助手」安装未知应用，返回后点下方「立即安装」。"
            } else {
              "APK 下载并校验通过，点击下方「立即安装」完成覆盖更新。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = p.accentInk,
          )
        }
        is UpdateDownloadState.Failed -> {
          Text(
            text = downloadState.message,
            style = MaterialTheme.typography.bodySmall,
            color = p.danger,
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!isBusy && !update.latest.forceUpdate) {
          FluidSecondaryButton(
            text = "暂不更新",
            onClick = { dismissSmoothly() },
            enabled = !isDismissing,
            modifier = Modifier.weight(1f),
          )
        }
        when (downloadState) {
          UpdateDownloadState.Idle -> {
            FluidPrimaryButton(
              text = "立即下载更新",
              onClick = { vm.startDownloadUpdate() },
              modifier = Modifier.weight(1.4f),
            )
          }
          is UpdateDownloadState.Downloading -> {
            FluidSecondaryButton(
              text = "取消下载",
              onClick = { vm.cancelDownloadUpdate() },
              modifier = Modifier.fillMaxWidth(),
            )
          }
          UpdateDownloadState.Verifying -> Unit
          is UpdateDownloadState.ReadyToInstall -> {
            FluidPrimaryButton(
              text = "立即安装",
              onClick = { triggerInstall(downloadState.apkPath) },
              modifier = Modifier.weight(1.4f),
            )
          }
          is UpdateDownloadState.Failed -> {
            FluidPrimaryButton(
              text = "重试下载",
              onClick = { vm.startDownloadUpdate() },
              modifier = Modifier.weight(1.4f),
            )
          }
        }
      }
    }
  }
}

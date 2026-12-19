package edu.zjnu.campus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import edu.zjnu.campus.data.model.UpdateCheckResult
import edu.zjnu.campus.data.model.UpdateDownloadState
import edu.zjnu.campus.ui.screens.AccountScreen
import edu.zjnu.campus.ui.screens.OrdersScreen
import edu.zjnu.campus.ui.screens.ScheduleScreen
import edu.zjnu.campus.ui.screens.VenuesScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusApp(vm: CampusViewModel = viewModel()) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(ui.snackbarMessage) {
    ui.snackbarMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      vm.clearSnackbar()
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("浙师大助手 · ${ui.currentTab.label}") },
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      NavigationBar {
        NavigationBarItem(
          selected = ui.currentTab == AppTab.SCHEDULE,
          onClick = { vm.selectTab(AppTab.SCHEDULE) },
          icon = { Icon(Icons.Default.CalendarMonth, null) },
          label = { Text(AppTab.SCHEDULE.label) },
        )
        NavigationBarItem(
          selected = ui.currentTab == AppTab.VENUES,
          onClick = { vm.selectTab(AppTab.VENUES) },
          icon = { Icon(Icons.Default.SportsTennis, null) },
          label = { Text(AppTab.VENUES.label) },
        )
        NavigationBarItem(
          selected = ui.currentTab == AppTab.ORDERS,
          onClick = { vm.selectTab(AppTab.ORDERS) },
          icon = { Icon(Icons.Default.ConfirmationNumber, null) },
          label = { Text(AppTab.ORDERS.label) },
        )
        NavigationBarItem(
          selected = ui.currentTab == AppTab.ACCOUNT,
          onClick = { vm.selectTab(AppTab.ACCOUNT) },
          icon = { Icon(Icons.Default.Person, null) },
          label = { Text(AppTab.ACCOUNT.label) },
        )
      }
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      when (ui.currentTab) {
        AppTab.SCHEDULE -> ScheduleScreen(ui = ui, vm = vm)
        AppTab.VENUES -> VenuesScreen(ui = ui, vm = vm)
        AppTab.ORDERS -> OrdersScreen(ui = ui, vm = vm)
        AppTab.ACCOUNT -> AccountScreen(ui = ui, vm = vm)
      }
    }
  }

  ui.availableUpdate?.let { update ->
    CloudUpdateDialog(
      update = update,
      downloadState = ui.updateDownloadState,
      vm = vm,
    )
  }
}

@Composable
private fun CloudUpdateDialog(
  update: UpdateCheckResult,
  downloadState: UpdateDownloadState,
  vm: CampusViewModel,
) {
  val context = LocalContext.current
  var autoLaunchedPath by remember(update.latest.versionCode) { mutableStateOf<String?>(null) }
  var needInstallPermissionHint by remember(update.latest.versionCode) { mutableStateOf(false) }

  fun triggerInstall(apkPath: String) {
    if (!vm.canInstallPackages()) {
      needInstallPermissionHint = true
      context.startActivity(vm.createUnknownSourcesIntent())
      return
    }
    needInstallPermissionHint = false
    context.startActivity(vm.createInstallApkIntent(apkPath))
  }

  if (downloadState is UpdateDownloadState.ReadyToInstall && autoLaunchedPath != downloadState.apkPath) {
    LaunchedEffect(downloadState.apkPath) {
      autoLaunchedPath = downloadState.apkPath
      triggerInstall(downloadState.apkPath)
    }
  }

  val isBusy = downloadState is UpdateDownloadState.Downloading || downloadState is UpdateDownloadState.Verifying
  val sizeMb = if (update.latest.sizeBytes > 0) {
    String.format("%.1f MB", update.latest.sizeBytes / (1024.0 * 1024.0))
  } else {
    ""
  }

  AlertDialog(
    onDismissRequest = {
      if (!isBusy && !update.latest.forceUpdate) {
        vm.dismissUpdateDialog()
      }
    },
    title = {
      Text("发现新版本 v${update.latest.versionName}", fontWeight = FontWeight.Bold)
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val metaLine = buildString {
          append("v${update.currentVersionName} (${update.currentVersionCode}) → v${update.latest.versionName} (${update.latest.versionCode})")
          if (sizeMb.isNotEmpty()) append(" · $sizeMb")
          append(" · ${update.manifestSourceLabel}")
        }
        Text(
          text = metaLine,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )

        if (update.latest.releaseNotes.isNotBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
          ) {
            Text(
              text = update.latest.releaseNotes,
              modifier = Modifier.verticalScroll(rememberScrollState()).padding(10.dp),
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }

        when (downloadState) {
          UpdateDownloadState.Idle -> {
            Text(
              text = "更新包下载后将自动进行 SHA-256 校验，覆盖安装不会清除当前 WebVPN 登录态与课表缓存。",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          is UpdateDownloadState.Downloading -> {
            val total = downloadState.totalBytes
            val dl = downloadState.downloadedBytes
            if (total > 0L) {
              val progress = (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f)
              LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
              val pct = (progress * 100).toInt()
              val dlMb = String.format("%.1f", dl / (1024.0 * 1024.0))
              val totMb = String.format("%.1f", total / (1024.0 * 1024.0))
              Text(
                text = "正在下载 ($pct% · $dlMb / $totMb MB · ${if (downloadState.viaMirror) "镜像加速" else "直连"})",
                style = MaterialTheme.typography.bodySmall,
              )
            } else {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              val dlMb = String.format("%.1f", dl / (1024.0 * 1024.0))
              Text(
                text = "正在下载 ($dlMb MB · ${if (downloadState.viaMirror) "镜像加速" else "直连"})",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
          UpdateDownloadState.Verifying -> {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text("正在校验 APK 完整性 (SHA-256)…", style = MaterialTheme.typography.bodySmall)
          }
          is UpdateDownloadState.ReadyToInstall -> {
            Text(
              text = if (needInstallPermissionHint) {
                "APK 校验通过！请先在系统设置中允许「浙师大助手」安装未知应用，返回后点下方「立即安装」。"
              } else {
                "APK 下载并校验通过，请点击「立即安装」完成覆盖更新。"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          is UpdateDownloadState.Failed -> {
            Text(
              text = downloadState.message,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    },
    confirmButton = {
      when (downloadState) {
        UpdateDownloadState.Idle -> {
          Button(onClick = { vm.startDownloadUpdate() }) { Text("立即下载更新") }
        }
        is UpdateDownloadState.Downloading -> {
          TextButton(onClick = { vm.cancelDownloadUpdate() }) { Text("取消下载") }
        }
        UpdateDownloadState.Verifying -> Unit
        is UpdateDownloadState.ReadyToInstall -> {
          Button(onClick = { triggerInstall(downloadState.apkPath) }) { Text("立即安装") }
        }
        is UpdateDownloadState.Failed -> {
          Button(onClick = { vm.startDownloadUpdate() }) { Text("重试下载") }
        }
      }
    },
    dismissButton = {
      if (!isBusy && !update.latest.forceUpdate) {
        TextButton(onClick = { vm.dismissUpdateDialog() }) { Text("暂不更新") }
      }
    },
  )
}

package edu.zjnu.campus.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  var username by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }
  var rememberMe by remember { mutableStateOf(true) }

  var mfaCode by remember { mutableStateOf("") }
  var trustDevice by remember { mutableStateOf(true) }

  var termStartInput by remember(ui.termStartDate) { mutableStateOf(ui.termStartDate) }
  var updateSourceInput by remember(ui.updateSource) { mutableStateOf(ui.updateSource) }
  var updateMirrorInput by remember(ui.updateMirrorPrefix) { mutableStateOf(ui.updateMirrorPrefix) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. 当前会话状态卡片
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(
        containerColor = if (ui.isLoggedIn) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant,
      ),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
              if (ui.isLoggedIn) Icons.Default.CheckCircle else Icons.Default.Lock,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = if (ui.isLoggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = if (ui.isLoggedIn) "WebVPN 统一身份认证：已登录" else "WebVPN 统一身份认证：未登录",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
          }
          Spacer(Modifier.height(4.dp))
          Text(
            text = "本机设备标识 (bfp): ****${ui.deviceBfpTail}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        TextButton(onClick = { vm.checkSessionSilently(showToast = true) }, enabled = !ui.isAuthLoading) {
          Text("检测")
        }
      }
    }

    if (ui.authError != null) {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
      ) {
        Text(
          text = ui.authError,
          modifier = Modifier.padding(12.dp),
          color = MaterialTheme.colorScheme.onErrorContainer,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }

    // 2. 登录卡片 或 交互式二次验证卡片
    val mfa = ui.mfaChallenge
    if (mfa != null) {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("多因子二次验证", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          if (!ui.mfaStatusTip.isNullOrBlank()) {
            Text(ui.mfaStatusTip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
          }

          Text("选择验证方式：", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            mfa.methods.forEach { method ->
              FilterChip(
                selected = mfa.currentType == method.type,
                onClick = { vm.switchMfaMethod(method.type) },
                enabled = !ui.isAuthLoading,
                label = { Text(method.label) },
              )
            }
          }

          if (mfa.currentType != "10") {
            OutlinedButton(
              onClick = { vm.sendMfaCode() },
              enabled = !ui.isAuthLoading && ui.mfaCooldownSec == 0,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(if (ui.mfaCooldownSec > 0) "已发送 (${ui.mfaCooldownSec}s 后可重发)" else "发送验证码")
            }
          }

          OutlinedTextField(
            value = mfaCode,
            onValueChange = { mfaCode = it },
            label = { Text(if (mfa.currentType == "10") "6 位安全令牌 OTP" else "输入收到的验证码") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("信任此设备（下次同机免二验）", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = trustDevice, onCheckedChange = { trustDevice = it })
          }

          Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = {
                mfaCode = ""
                vm.cancelMfa()
              },
              modifier = Modifier.weight(1f),
              enabled = !ui.isAuthLoading,
            ) { Text("取消") }
            Button(
              onClick = { vm.submitMfaCode(mfaCode, trustDevice) },
              modifier = Modifier.weight(1.5f),
              enabled = !ui.isAuthLoading && mfaCode.isNotBlank(),
            ) {
              if (ui.isAuthLoading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
              } else {
                Text("验证并登录")
              }
            }
          }
        }
      }
    } else if (!ui.isLoggedIn) {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("浙师大统一身份认证登录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            "密码仅在本地按官方 AES-128-CBC 规则加密后直连 webvpn.zjnu.edu.cn，不落盘保存明文密码。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("学号 / 工号") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("统一身份认证密码") },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              IconButton(onClick = { showPassword = !showPassword }) {
                Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
              }
            },
            modifier = Modifier.fillMaxWidth(),
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = rememberMe, onCheckedChange = { rememberMe = it })
            Text("7 天免登录", style = MaterialTheme.typography.bodyMedium)
          }
          Button(
            onClick = {
              val pw = password
              password = ""
              vm.login(username, pw, rememberMe)
            },
            enabled = !ui.isAuthLoading,
            modifier = Modifier.fillMaxWidth(),
          ) {
            if (ui.isAuthLoading) {
              CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
              Text("登录")
            }
          }
        }
      }
    }

    // 3. 课表自动同步与开学日期设置
    Card(modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("课表自动同步设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("后台定时同步课表", style = MaterialTheme.typography.bodyMedium)
            Text(
              "每 12 小时联网时自动从正方教务拉取更新到本地缓存",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(checked = ui.autoSyncEnabled, onCheckedChange = { vm.toggleAutoSync(it) })
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = termStartInput,
            onValueChange = { termStartInput = it },
            label = { Text("第 1 周周一日期 (YYYY-MM-DD)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(onClick = { vm.updateTermStartDate(termStartInput) }) {
            Text("保存")
          }
        }
      }
    }

    // 4. 应用云更新设置（GitHub Releases + 镜像加速）
    Card(modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("应用云更新", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            text = "v${ui.currentVersionName} (${ui.currentVersionCode})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Text(
          text = "支持 GitHub Releases 自动检测、镜像加速与 SHA-256 完整性校验，覆盖安装保留登录态。",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("启动时自动检查新版本", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = ui.autoCheckUpdate, onCheckedChange = { vm.toggleAutoCheckUpdate(it) })
        }

        OutlinedTextField(
          value = updateSourceInput,
          onValueChange = { updateSourceInput = it },
          label = { Text("GitHub 仓库 (owner/repo) 或 version.json URL") },
          placeholder = { Text("例如 Orlando1337/zjnu-go") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = updateMirrorInput,
          onValueChange = { updateMirrorInput = it },
          label = { Text("镜像加速前缀（可选，留空直连）") },
          placeholder = { Text("https://gh-proxy.com/") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = updateMirrorInput.trim().startsWith("https://gh-proxy.com"),
            onClick = { updateMirrorInput = "https://gh-proxy.com/" },
            label = { Text("gh-proxy.com 加速") },
          )
          FilterChip(
            selected = updateMirrorInput.trim().isEmpty(),
            onClick = { updateMirrorInput = "" },
            label = { Text("直连 GitHub") },
          )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = { vm.saveUpdateSettings(updateSourceInput, updateMirrorInput) },
            modifier = Modifier.weight(1f),
          ) { Text("保存更新源") }
          Button(
            onClick = {
              if (updateSourceInput.trim() != ui.updateSource || updateMirrorInput.trim() != ui.updateMirrorPrefix) {
                vm.saveUpdateSettings(updateSourceInput, updateMirrorInput)
              }
              vm.checkForUpdate(silent = false)
            },
            enabled = !ui.isCheckingUpdate,
            modifier = Modifier.weight(1f),
          ) {
            if (ui.isCheckingUpdate) {
              CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
              Text("检查更新")
            }
          }
        }
      }
    }

    // 5. 会话管理
    if (ui.isLoggedIn) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = { vm.logout(resetDeviceBfp = false) },
          modifier = Modifier.weight(1f),
        ) { Text("退出登录") }
        OutlinedButton(
          onClick = { vm.logout(resetDeviceBfp = true) },
          modifier = Modifier.weight(1f),
        ) { Text("重置设备标识") }
      }
    }
  }
}

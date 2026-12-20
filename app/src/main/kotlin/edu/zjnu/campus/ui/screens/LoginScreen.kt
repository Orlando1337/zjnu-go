package edu.zjnu.campus.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import edu.zjnu.campus.R
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidCircleIconButton
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidPillChip
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidSecondaryButton
import edu.zjnu.campus.ui.components.FluidSectionTitle
import edu.zjnu.campus.ui.components.FluidSwitch
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme
import edu.zjnu.campus.ui.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
  dismissible: Boolean = false,
) {
  val p = CampusTheme.palette
  var username by remember(ui.lastUsername) { mutableStateOf(ui.lastUsername) }
  var password by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }
  var rememberMe by remember { mutableStateOf(true) }

  var mfaCode by remember { mutableStateOf("") }
  var trustDevice by remember { mutableStateOf(true) }
  var showThemeSheet by remember { mutableStateOf(false) }
  val isImeVisible = WindowInsets.isImeVisible

  if (dismissible) {
    BackHandler { vm.closeRelogin() }
  }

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

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(p.bg)
      .statusBarsPadding()
      .navigationBarsPadding()
      .imePadding(),
  ) {
    // 顶部栏：支持返回离线缓存（重登弹窗态）+ 快捷外观切换
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = if (dismissible) Arrangement.SpaceBetween else Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (dismissible) {
        FluidCircleIconButton(
          icon = Icons.Default.Close,
          contentDescription = "暂不登录，返回离线查看",
          onClick = { vm.closeRelogin() },
        )
      }
      FluidCircleIconButton(
        icon = Icons.Default.Brightness6,
        contentDescription = "切换深浅外观",
        onClick = { showThemeSheet = true },
      )
    }

    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(top = if (isImeVisible) 52.dp else 64.dp, bottom = 36.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(if (isImeVisible) 14.dp else 20.dp),
    ) {
      // 品牌标头（键盘弹起时平滑收起 Logo，避免被顶到状态栏裁切）
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        AnimatedVisibility(
          visible = !isImeVisible,
          enter = expandVertically() + fadeIn(),
          exit = shrinkVertically() + fadeOut(),
        ) {
          Box(
            modifier = Modifier
              .size(66.dp)
              .clip(RoundedCornerShape(18.dp))
              .border(0.5.dp, p.hairlineStrong, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Image(
              painter = painterResource(id = R.drawable.ic_launcher_background),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            Image(
              painter = painterResource(id = R.drawable.ic_launcher_foreground),
              contentDescription = "浙师大助手",
              modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                  scaleX = 1.42f
                  scaleY = 1.42f
                },
            )
          }
        }
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "浙师大助手",
            style = MaterialTheme.typography.headlineMedium,
            color = p.ink,
          )
          Text(
            text = if (dismissible) "登录已过期，重新登录后继续同步" else "请先登录统一身份认证账号进入应用",
            style = MaterialTheme.typography.bodySmall,
            color = p.muted,
          )
        }
      }

      if (ui.authError != null) {
        FluidCard(modifier = Modifier.fillMaxWidth(), backgroundColor = p.dangerSoft) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = ui.authError,
              style = MaterialTheme.typography.bodySmall,
              color = p.danger,
            )
            if (ui.showWebLoginHint) {
              FluidSecondaryButton(
                text = "在应用内网页完成验证 / 登录",
                enabled = !ui.isAuthLoading,
                onClick = { vm.openWebLogin() },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      }

      val mfa = ui.mfaChallenge
      if (mfa != null) {
        Column(modifier = Modifier.fillMaxWidth()) {
          FluidSectionTitle("多因子二次验证")
          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              if (!ui.mfaStatusTip.isNullOrBlank()) {
                Text(ui.mfaStatusTip, style = MaterialTheme.typography.bodySmall, color = p.accentInk)
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                mfa.methods.forEach { method ->
                  FluidPillChip(
                    label = method.label,
                    selected = mfa.currentType == method.type,
                    enabled = !ui.isAuthLoading,
                    onClick = { vm.switchMfaMethod(method.type) },
                  )
                }
              }

              if (mfa.currentType != "10") {
                FluidSecondaryButton(
                  text = if (ui.mfaCooldownSec > 0) "已发送 (${ui.mfaCooldownSec}s 后重发)" else "发送验证码",
                  enabled = !ui.isAuthLoading && ui.mfaCooldownSec == 0,
                  onClick = { vm.sendMfaCode() },
                  modifier = Modifier.fillMaxWidth(),
                )
              }

              OutlinedTextField(
                value = mfaCode,
                onValueChange = { mfaCode = it },
                label = { Text(if (mfa.currentType == "10") "6 位安全令牌 OTP" else "验证码") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text("信任此设备", style = MaterialTheme.typography.bodyMedium, color = p.ink)
                  Text("下次同机登录可免二次验证", style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                FluidSwitch(checked = trustDevice, onCheckedChange = { trustDevice = it })
              }

              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FluidSecondaryButton(
                  text = "返回",
                  enabled = !ui.isAuthLoading,
                  onClick = {
                    mfaCode = ""
                    vm.cancelMfa()
                  },
                  modifier = Modifier.weight(1f),
                )
                FluidPrimaryButton(
                  text = "验证并进入",
                  loading = ui.isAuthLoading,
                  enabled = mfaCode.isNotBlank(),
                  onClick = { vm.submitMfaCode(mfaCode, trustDevice) },
                  modifier = Modifier.weight(1.4f),
                )
              }

              FluidSecondaryButton(
                text = "未收到或验证异常？改用网页验证",
                enabled = !ui.isAuthLoading,
                onClick = { vm.openWebLogin() },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      } else {
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            OutlinedTextField(
              value = username,
              onValueChange = { username = it },
              label = { Text("学号 / 工号") },
              singleLine = true,
              shape = RoundedCornerShape(12.dp),
              colors = textFieldColors,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = password,
              onValueChange = { password = it },
              label = { Text("统一身份认证密码") },
              singleLine = true,
              shape = RoundedCornerShape(12.dp),
              colors = textFieldColors,
              visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
              trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                  Icon(
                    if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = null,
                    tint = p.muted,
                  )
                }
              },
              modifier = Modifier.fillMaxWidth(),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("保持 7 天免登录", style = MaterialTheme.typography.bodyMedium, color = p.ink)
              FluidSwitch(checked = rememberMe, onCheckedChange = { rememberMe = it })
            }
            Spacer(Modifier.height(2.dp))
            FluidPrimaryButton(
              text = "登录",
              loading = ui.isAuthLoading,
              onClick = {
                val pw = password
                password = ""
                vm.login(username, pw, rememberMe)
              },
              modifier = Modifier.fillMaxWidth(),
            )
            FluidSecondaryButton(
              text = "网页登录（支持滑块 / 验证码 / 短信二验）",
              enabled = !ui.isAuthLoading,
              onClick = { vm.openWebLogin() },
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }

      Text(
        text = "密码仅在本地加密后直连学校官方统一身份认证\n不经过第三方服务器，不保存明文密码",
        style = MaterialTheme.typography.labelSmall,
        color = p.muted,
        textAlign = TextAlign.Center,
      )
    }
  }

  if (ui.isWebLoginOpen) {
    WebViewLoginDialog(
      onDismiss = { vm.closeWebLogin() },
      onCookiesCaptured = { rootCookies, authCookies, onFinished ->
        vm.completeWebViewLogin(rootCookies, authCookies, onFinished)
      },
    )
  }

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
}

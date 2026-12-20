package edu.zjnu.campus.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.data.GradeRepository
import edu.zjnu.campus.data.model.GradeCourseFilter
import edu.zjnu.campus.data.model.GradeItem
import edu.zjnu.campus.data.model.GradeSubItem
import edu.zjnu.campus.data.model.GradeSummary
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidCircleIconButton
import edu.zjnu.campus.ui.components.FluidHeader
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidListSkeleton
import edu.zjnu.campus.ui.components.FluidPillChip
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidPullToRefreshBox
import edu.zjnu.campus.ui.components.FluidSectionTitle
import edu.zjnu.campus.ui.components.FluidSegmentedControl
import edu.zjnu.campus.ui.components.StatusDot
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  val snapshot = ui.grades
  val allItems = remember(snapshot) {
    val raw = snapshot?.items.orEmpty()
    if (raw.none { it.isOverridden || it.coveredOriginalScore.isNotBlank() }) {
      GradeRepository.applyRetakeOverrides(raw)
    } else {
      raw
    }
  }
  val overriddenCount = remember(allItems) { allItems.count { it.isOverridden } }

  var selectedGrade by remember { mutableStateOf<GradeItem?>(null) }
  var showSemesterSheet by remember { mutableStateOf(false) }

  val semesterEntries = remember(allItems) { GradeRepository.extractSemesterKeys(allItems) }
  val filteredItems = remember(allItems, ui.selectedGradeSemesterKey, ui.gradeCourseFilter) {
    GradeRepository.filterGrades(allItems, ui.selectedGradeSemesterKey, ui.gradeCourseFilter)
  }
  val summary = remember(filteredItems) { GradeRepository.computeSummary(filteredItems) }
  val groupedBySemester = remember(filteredItems) {
    filteredItems.groupBy { "${it.xnm}|${it.xqm}" }.entries.toList()
  }

  Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
    FluidHeader(
      title = "成绩",
      titleContent = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "成绩",
            style = MaterialTheme.typography.titleLarge,
            color = p.ink,
          )
          if (snapshot != null) {
            Row(
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(p.surface)
                .border(0.5.dp, p.hairline, RoundedCornerShape(8.dp))
                .fluidClickable(haptic = true) { showSemesterSheet = true }
                .padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (ui.selectedGradeSemesterKey == null) "全部学期"
                else semesterEntries.firstOrNull { it.first == ui.selectedGradeSemesterKey }?.second ?: "学期",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = p.ink2,
              )
              Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = p.muted,
              )
            }
          }
        }
      },
      actions = {
        FluidCircleIconButton(
          icon = Icons.Default.Sync,
          contentDescription = "同步成绩",
          loading = ui.isSyncingGrades,
          onClick = { vm.syncGrades() },
        )
      },
      bottomContent = if (allItems.isNotEmpty()) {
        {
          FluidSegmentedControl(
            options = GradeCourseFilter.entries.map { it.label },
            selectedIndex = GradeCourseFilter.entries.indexOf(ui.gradeCourseFilter).coerceAtLeast(0),
            onSelect = { idx -> vm.setGradeCourseFilter(GradeCourseFilter.entries[idx]) },
          )
        }
      } else {
        null
      },
    )

    FluidPullToRefreshBox(
      isRefreshing = ui.isSyncingGrades,
      onRefresh = { vm.syncGrades() },
      modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
      val gradesState = when {
        snapshot == null && ui.isSyncingGrades -> 0
        snapshot == null -> 1
        allItems.isEmpty() -> 2
        else -> 3
      }
      Crossfade(
        targetState = gradesState,
        animationSpec = tween(180),
        label = "gradesContent",
      ) { state ->
        when (state) {
          0 -> FluidListSkeleton(cardCount = 4, showSummary = true)
          1 -> GradesEmptyState(
            isLoggedIn = ui.isLoggedIn && !ui.isSessionExpired,
            isSyncing = ui.isSyncingGrades,
            onSync = { vm.syncGrades() },
            onGoLogin = { vm.openRelogin() },
          )
          2 -> Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), contentAlignment = Alignment.Center) {
            FluidCard(modifier = Modifier.fillMaxWidth()) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text("暂未查询到已发布成绩", style = MaterialTheme.typography.titleMedium, color = p.ink)
                Text(
                  text = "可下拉或点击下方按钮重新拉取，或点左上角「学期」单独查询指定学期。",
                  style = MaterialTheme.typography.bodySmall,
                  color = p.muted,
                  textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                FluidPrimaryButton(
                  text = "重新同步成绩",
                  loading = ui.isSyncingGrades,
                  onClick = { vm.syncGrades() },
                  modifier = Modifier.fillMaxWidth(0.7f),
                )
              }
            }
          }
          else -> {
            val activeSnap = snapshot ?: return@Crossfade
            val syncTime = remember(activeSnap.lastSyncedEpochMs) {
              SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(activeSnap.lastSyncedEpochMs))
            }

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // 1. 绩点与学分摘要卡片
        item(key = "summary_card") {
          GradeSummaryCard(
            summary = summary,
            filter = ui.gradeCourseFilter,
          )
        }

        // 2. 学期横向快捷切换条
        if (semesterEntries.size > 1) {
          item(key = "semester_chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              item(key = "all_sem") {
                FluidPillChip(
                  label = "全部学期",
                  selected = ui.selectedGradeSemesterKey == null,
                  onClick = { vm.selectGradeSemester(null) },
                )
              }
              items(semesterEntries, key = { it.first }) { (semKey, shortLabel, _) ->
                FluidPillChip(
                  label = shortLabel,
                  selected = ui.selectedGradeSemesterKey == semKey,
                  onClick = { vm.selectGradeSemester(semKey) },
                )
              }
            }
          }
        }

        // 3. 课程成绩列表（按学期分组）
        if (filteredItems.isEmpty()) {
          item(key = "filtered_empty") {
            FluidCard(modifier = Modifier.fillMaxWidth()) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text("当前筛选条件下暂无课程", style = MaterialTheme.typography.titleSmall, color = p.ink)
                Text("可切换「全部 / 必修 / 选修」或选择其他学期查看。", style = MaterialTheme.typography.bodySmall, color = p.muted)
              }
            }
          }
        } else {
          items(groupedBySemester, key = { it.key }) { (_, semCourses) ->
            val semSummary = remember(semCourses) { GradeRepository.computeSummary(semCourses) }
            val semTitle = semCourses.firstOrNull()?.semesterLabel.orEmpty()
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = semTitle,
                  style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                  color = p.muted,
                )
                val rightMeta = buildList {
                  semSummary.weightedGpa?.let { add("GPA ${formatTwoDecimals(it)}") }
                  add("${formatCredits(semSummary.earnedCredits)} 学分")
                }.joinToString(" · ")
                Text(
                  text = rightMeta,
                  style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                  color = p.muted,
                )
              }
              FluidCard(modifier = Modifier.fillMaxWidth()) {
                semCourses.forEachIndexed { idx, item ->
                  GradeRow(
                    item = item,
                    onClick = { selectedGrade = item },
                  )
                  if (idx < semCourses.lastIndex) FluidInsetDivider()
                }
              }
            }
          }
        }

        // 4. 底部同步注脚
        item(key = "footer") {
          val overrideNote = if (overriddenCount > 0) " · 已自动覆盖 $overriddenCount 条挂科原记录" else ""
          Text(
            text = "上次同步 $syncTime$overrideNote · 绩点按 5.0 制统计，以教务官方为准",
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
    }
  }

  // 课程成绩详情 & 平时分明细原生 BottomSheet
  selectedGrade?.let { item ->
    LaunchedEffect(item.id) {
      vm.loadGradeDetail(item)
    }
    ModalBottomSheet(
      onDismissRequest = { selectedGrade = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = p.sheetBg,
      contentColor = p.ink,
    ) {
      GradeDetailSheetContent(
        item = item,
        subItems = ui.gradeDetailsById[item.id],
        isLoadingDetail = ui.loadingGradeDetailId == item.id,
        detailError = if (ui.loadingGradeDetailId == null && item.id !in ui.gradeDetailsById) ui.gradeDetailError else null,
        onClose = { selectedGrade = null },
      )
    }
  }

  // 学期筛选 / 按学期拉取 BottomSheet
  if (showSemesterSheet) {
    ModalBottomSheet(
      onDismissRequest = { showSemesterSheet = false },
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
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text("筛选展示范围或单独拉取学期", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Text("选择学期", style = MaterialTheme.typography.titleLarge, color = p.ink)
        }

        FluidCard(modifier = Modifier.fillMaxWidth()) {
          val allSelected = ui.selectedGradeSemesterKey == null
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .fluidClickable(haptic = true) {
                vm.selectGradeSemester(null)
                showSemesterSheet = false
              }
              .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "全部学期（汇总统计）",
              style = MaterialTheme.typography.bodyLarge,
              fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Normal,
              color = if (allSelected) p.accentInk else p.ink,
            )
            if (allSelected) {
              Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.accentInk)
            }
          }

          semesterEntries.forEach { (semKey, _, fullLabel) ->
            FluidInsetDivider()
            val selected = ui.selectedGradeSemesterKey == semKey
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .fluidClickable(haptic = true) {
                  vm.selectGradeSemester(semKey)
                  showSemesterSheet = false
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = fullLabel,
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) p.accentInk else p.ink,
              )
              if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.accentInk)
              }
            }
          }
        }

        // 若某学期尚未在缓存里，提供按学期精准拉取入口
        val existingKeys = remember(semesterEntries) { semesterEntries.map { it.first }.toSet() }
        val extraOptions = remember(ui.semesterOptions, existingKeys) {
          ui.semesterOptions.filter { "${it.xnm}|${it.xqm}" !in existingKeys }
        }
        if (extraOptions.isNotEmpty()) {
          Column {
            FluidSectionTitle("按指定学期重新拉取")
            FluidCard(modifier = Modifier.fillMaxWidth()) {
              extraOptions.forEachIndexed { idx, opt ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .fluidClickable(haptic = true) {
                      showSemesterSheet = false
                      vm.selectGradeSemester("${opt.xnm}|${opt.xqm}")
                      vm.syncGrades(opt.xnm, opt.xqm)
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = opt.label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = p.ink,
                  )
                  Text("拉取", style = MaterialTheme.typography.labelLarge, color = p.accentInk)
                }
                if (idx < extraOptions.lastIndex) FluidInsetDivider()
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun GradeSummaryCard(
  summary: GradeSummary,
  filter: GradeCourseFilter,
) {
  val p = CampusTheme.palette
  val gpaTitle = when (filter) {
    GradeCourseFilter.ALL -> "加权平均绩点"
    GradeCourseFilter.REQUIRED -> "必修平均绩点"
    GradeCourseFilter.ELECTIVE -> "选修平均绩点"
  }

  FluidCard(modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // 左侧核心 GPA 指标
        Column(modifier = Modifier.weight(1.15f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
          ) {
            StatusDot(color = p.accent, size = 7.dp)
            Text(
              text = gpaTitle,
              style = MaterialTheme.typography.labelMedium,
              color = p.muted,
            )
          }
          Spacer(Modifier.height(6.dp))
          Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = summary.weightedGpa?.let { formatTwoDecimals(it) } ?: "—",
              fontSize = 32.sp,
              lineHeight = 36.sp,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = (-0.8).sp,
              style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
              color = p.ink,
            )
            Text(
              text = "/ 5.0",
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
              color = p.muted,
              modifier = Modifier.padding(bottom = 4.dp),
            )
          }
        }

        Box(
          modifier = Modifier
            .width(0.5.dp)
            .height(54.dp)
            .background(p.hairline),
        )

        // 右侧加权均分 & 已修学分
        Row(
          modifier = Modifier
            .weight(1f)
            .padding(start = 16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("加权均分", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Text(
              text = summary.weightedAvgScore?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
              fontSize = 20.sp,
              lineHeight = 24.sp,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = (-0.4).sp,
              style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
              color = p.accentInk,
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.End) {
            Text("已修学分", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Text(
              text = formatCredits(summary.earnedCredits),
              fontSize = 20.sp,
              lineHeight = 24.sp,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = (-0.4).sp,
              style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
              color = p.ink,
            )
          }
        }
      }

      HorizontalDivider(thickness = 0.5.dp, color = p.hairline)

      // 底部紧凑分布统计条
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "共 ${summary.courseCount} 门",
          style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          color = p.ink2,
        )
        Text(
          text = "90+ ${summary.excellentCount} 门",
          style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          color = if (summary.excellentCount > 0) p.accentInk else p.muted,
        )
        Text(
          text = "80–89 ${summary.goodCount} 门",
          style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          color = p.muted,
        )
        if (summary.failedCount > 0) {
          Text(
            text = "未通过 ${summary.failedCount} 门",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = p.danger,
          )
        } else {
          val passRate = if (summary.courseCount > 0) {
            (summary.passedCount * 100) / summary.courseCount
          } else {
            0
          }
          Text(
            text = "通过 $passRate%",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = p.muted,
          )
        }
      }
    }
  }
}

@Composable
private fun GradeRow(
  item: GradeItem,
  onClick: () -> Unit,
) {
  val p = CampusTheme.palette
  val isFail = GradeRepository.isFail(item)
  val isExcellent = GradeRepository.isExcellent(item)
  val scoreColor = when {
    item.isInvalid -> p.muted
    isFail -> p.danger
    isExcellent -> p.accentInk
    else -> p.ink
  }

  val showExamTag = item.examNature.isNotBlank() && "正常" !in item.examNature
  val metaLine = buildList {
    add("${formatCredits(item.credits)} 学分")
    if (item.courseNature.isNotBlank()) add(item.courseNature)
    else if (item.courseCategory.isNotBlank()) add(item.courseCategory)
    if (item.isDegreeCourse) add("学位课")
  }.joinToString(" · ")

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .fluidClickable(haptic = true, pressedScale = 0.985f, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(
      modifier = Modifier
        .weight(1f)
        .padding(end = 14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = item.courseName,
          style = MaterialTheme.typography.titleSmall,
          color = if (item.isInvalid) p.muted else p.ink,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (item.isInvalid) {
          TinyStatusBadge(text = "作废", danger = false)
        } else if (item.coveredOriginalScore.isNotBlank()) {
          val coverTag = when {
            "重修" in item.examNature -> "重修覆盖"
            "补考" in item.examNature -> "补考覆盖"
            else -> "成绩覆盖"
          }
          TinyStatusBadge(text = coverTag, danger = isFail)
        } else if (showExamTag) {
          TinyStatusBadge(text = item.examNature, danger = isFail)
        }
      }
      Text(
        text = metaLine,
        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = item.scoreText,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
        color = scoreColor,
      )
      val gpaCaption = when {
        item.isInvalid -> "不计绩点"
        item.gpa != null -> "绩点 ${formatTwoDecimals(item.gpa)}"
        isFail -> "绩点 0.00"
        else -> "不计绩点"
      }
      Text(
        text = gpaCaption,
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
      )
    }
  }
}

@Composable
private fun TinyStatusBadge(
  text: String,
  danger: Boolean,
) {
  val p = CampusTheme.palette
  Box(
    modifier = Modifier
      .clip(CircleShape)
      .background(if (danger) p.dangerSoft else p.surface2)
      .padding(horizontal = 7.dp, vertical = 2.dp),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = if (danger) p.danger else p.muted,
      maxLines = 1,
    )
  }
}

@Composable
private fun GradeDetailSheetContent(
  item: GradeItem,
  subItems: List<GradeSubItem>?,
  isLoadingDetail: Boolean,
  detailError: String?,
  onClose: () -> Unit,
) {
  val p = CampusTheme.palette
  val isFail = GradeRepository.isFail(item)
  val isExcellent = GradeRepository.isExcellent(item)
  val scoreColor = when {
    item.isInvalid -> p.muted
    isFail -> p.danger
    isExcellent -> p.accentInk
    else -> p.ink
  }

  val detailRows = buildList {
    item.numericScore?.let {
      val numText = if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
      if (numText != item.scoreText) add("百分制折算" to numText)
    }
    item.creditGpa?.let { add("学分绩点" to formatTwoDecimals(it)) }
    if (item.coveredOriginalScore.isNotBlank()) {
      add("已覆盖原成绩" to "${item.coveredOriginalScore}（不计入绩点）")
    }
    if (item.courseNature.isNotBlank()) add("课程性质" to item.courseNature)
    if (item.courseCategory.isNotBlank()) add("课程类别" to item.courseCategory)
    if (item.examNature.isNotBlank()) add("考试性质" to item.examNature)
    if (item.teacher.isNotBlank()) add("任课教师" to item.teacher)
    if (item.department.isNotBlank()) add("开课学院" to item.department)
    if (item.className.isNotBlank()) add("教学班" to item.className)
    if (item.isDegreeCourse) add("学位课程" to "是")
    if (item.remark.isNotBlank()) add("成绩备注" to item.remark)
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 20.dp)
      .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // 顶部课程标题
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      val kicker = buildList {
        add(item.semesterLabel)
        if (item.courseCode.isNotBlank()) add(item.courseCode)
      }.joinToString(" · ")
      Text(
        text = kicker,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
      )
      Text(
        text = item.courseName,
        style = MaterialTheme.typography.titleLarge,
        color = p.ink,
      )
    }

    // 三联关键指标卡
    FluidCard(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text("总评成绩", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Spacer(Modifier.height(4.dp))
          Text(
            text = item.scoreText,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = scoreColor,
          )
        }
        Box(modifier = Modifier.width(0.5.dp).height(38.dp).background(p.hairline))
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text("课程绩点", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Spacer(Modifier.height(4.dp))
          Text(
            text = item.gpa?.let { formatTwoDecimals(it) } ?: if (isFail) "0.00" else "—",
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = p.ink,
          )
        }
        Box(modifier = Modifier.width(0.5.dp).height(38.dp).background(p.hairline))
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text("课程学分", style = MaterialTheme.typography.labelMedium, color = p.muted)
          Spacer(Modifier.height(4.dp))
          Text(
            text = formatCredits(item.credits),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = p.ink,
          )
        }
      }
    }

    // 平时分 / 期末分分项明细
    if (item.jxbId.isNotBlank()) {
      Column {
        FluidSectionTitle("成绩分项构成")
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          when {
            isLoadingDetail -> {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = p.accent,
                )
                Text("正在查询平时 / 期末分项明细…", style = MaterialTheme.typography.bodySmall, color = p.muted)
              }
            }
            !subItems.isNullOrEmpty() -> {
              subItems.forEachIndexed { idx, sub ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                  ) {
                    Text(sub.name, style = MaterialTheme.typography.bodyMedium, color = p.ink)
                    if (sub.ratio.isNotBlank()) {
                      Text(
                        text = sub.ratio,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = p.muted,
                        modifier = Modifier
                          .clip(CircleShape)
                          .background(p.surface2)
                          .padding(horizontal = 7.dp, vertical = 2.dp),
                      )
                    }
                  }
                  Text(
                    text = sub.score.ifBlank { "—" },
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = p.ink,
                  )
                }
                if (idx < subItems.lastIndex) FluidInsetDivider()
              }
            }
            else -> {
              Text(
                text = detailError ?: "教务系统暂未开放该课程的分项成绩明细。",
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
              )
            }
          }
        }
      }
    }

    // 课程基础属性
    if (detailRows.isNotEmpty()) {
      Column {
        FluidSectionTitle("课程档案")
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          detailRows.forEachIndexed { idx, (k, v) ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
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
                modifier = Modifier.padding(start = 16.dp),
              )
            }
            if (idx < detailRows.lastIndex) FluidInsetDivider()
          }
        }
      }
    }

    FluidPrimaryButton(text = "完成", onClick = onClose, modifier = Modifier.fillMaxWidth())
  }
}

@Composable
private fun GradesEmptyState(
  isLoggedIn: Boolean,
  isSyncing: Boolean,
  onSync: () -> Unit,
  onGoLogin: () -> Unit,
) {
  val p = CampusTheme.palette
  Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier
          .size(54.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(p.accentSoft),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Default.School, contentDescription = null, modifier = Modifier.size(26.dp), tint = p.accentInk)
      }
      Text("暂无本地成绩缓存", style = MaterialTheme.typography.titleMedium, color = p.ink)
      Text(
        text = if (isLoggedIn) "点击下方按钮从正方教务拉取全部学期成绩单，自动计算 5.0 制绩点与学分。"
        else "先在「账号」页完成统一身份认证登录，即可一键同步并离线查看各学期成绩。",
        style = MaterialTheme.typography.bodyMedium,
        color = p.muted,
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(4.dp))
      if (isLoggedIn) {
        FluidPrimaryButton(
          text = "立即同步成绩",
          loading = isSyncing,
          onClick = onSync,
          modifier = Modifier.fillMaxWidth(0.7f),
        )
      } else {
        FluidPrimaryButton(
          text = "前往账号登录",
          onClick = onGoLogin,
          modifier = Modifier.fillMaxWidth(0.7f),
        )
      }
    }
  }
}

private fun formatTwoDecimals(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun formatCredits(value: Double): String =
  if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

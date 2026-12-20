package edu.zjnu.campus.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.zjnu.campus.data.ScheduleRepository
import edu.zjnu.campus.data.model.BellPeriod
import edu.zjnu.campus.data.model.CourseItem
import edu.zjnu.campus.data.model.ExamItem
import edu.zjnu.campus.data.model.ScheduleSnapshot
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.ScheduleViewMode
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidCircleIconButton
import edu.zjnu.campus.ui.components.FluidHeader
import edu.zjnu.campus.ui.components.FluidPullToRefreshBox
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidSegmentedControl
import edu.zjnu.campus.ui.components.StatusDot
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val p = CampusTheme.palette
  val context = LocalContext.current
  var selectedCourse by remember { mutableStateOf<CourseItem?>(null) }
  var selectedExam by remember { mutableStateOf<ExamItem?>(null) }
  var showSemesterSheet by remember { mutableStateOf(false) }

  val snapshot = ui.schedule
  val isExamMode = ui.scheduleViewMode == ScheduleViewMode.EXAMS
  val bells = snapshot?.bellSchedule?.ifEmpty { ScheduleRepository.DEFAULT_ZJNU_BELLS }
    ?: ScheduleRepository.DEFAULT_ZJNU_BELLS

  Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
    FluidHeader(
      kicker = if (isExamMode) {
        ui.exams?.semesterLabel ?: snapshot?.semesterLabel ?: "浙江师范大学考试安排"
      } else {
        snapshot?.semesterLabel ?: "浙江师范大学教务课表"
      },
      title = if (isExamMode) "考试安排" else "第 ${ui.selectedWeek} 周",
      titleContent = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (isExamMode) {
            Text(
              text = "考试安排",
              style = MaterialTheme.typography.titleLarge,
              color = p.ink,
            )
            Spacer(Modifier.width(6.dp))
          } else {
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .fluidClickable(haptic = true) { vm.setWeek(ui.selectedWeek - 1) },
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一周", tint = p.muted, modifier = Modifier.size(20.dp))
            }
            Text(
              text = "第 ${ui.selectedWeek} 周",
              style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
              color = p.ink,
            )
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .fluidClickable(haptic = true) { vm.setWeek(ui.selectedWeek + 1) },
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一周", tint = p.muted, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(4.dp))
          }
          Row(
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .background(p.surface)
              .border(0.5.dp, p.hairline, RoundedCornerShape(8.dp))
              .fluidClickable(haptic = true) { showSemesterSheet = true }
              .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("学期", style = MaterialTheme.typography.labelMedium, color = p.ink2)
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(14.dp), tint = p.muted)
          }
        }
      },
      actions = {
        if (!isExamMode && snapshot != null) {
          FluidCircleIconButton(
            icon = Icons.Default.IosShare,
            contentDescription = "导出 ICS 日历",
            onClick = {
              vm.createExportIcsIntent()?.let { intent ->
                context.startActivity(Intent.createChooser(intent, "导出课表到日历 (.ics)"))
              }
            },
          )
        }
        FluidCircleIconButton(
          icon = Icons.Default.Sync,
          contentDescription = if (isExamMode) "同步考试安排" else "同步课表",
          loading = if (isExamMode) ui.isSyncingExams else ui.isSyncingSchedule,
          onClick = { if (isExamMode) vm.syncExams() else vm.syncSchedule() },
        )
      },
      bottomContent = {
        FluidSegmentedControl(
          options = listOf("周网格", "今日日程", "考试安排"),
          selectedIndex = when (ui.scheduleViewMode) {
            ScheduleViewMode.WEEKLY -> 0
            ScheduleViewMode.TODAY -> 1
            ScheduleViewMode.EXAMS -> 2
          },
          onSelect = { idx ->
            val target = when (idx) {
              1 -> ScheduleViewMode.TODAY
              2 -> ScheduleViewMode.EXAMS
              else -> ScheduleViewMode.WEEKLY
            }
            vm.setScheduleViewMode(target)
          },
        )
      },
    )

    FluidPullToRefreshBox(
      isRefreshing = if (isExamMode) ui.isSyncingExams else ui.isSyncingSchedule,
      onRefresh = { if (isExamMode) vm.syncExams() else vm.syncSchedule() },
      modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
      AnimatedContent(
        targetState = ui.scheduleViewMode,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        label = "scheduleMode",
      ) { mode ->
        when {
          mode == ScheduleViewMode.EXAMS -> {
            ExamScheduleSection(
              snapshot = ui.exams,
              isSyncing = ui.isSyncingExams,
              onSync = { vm.syncExams() },
              onExamClick = { selectedExam = it },
            )
          }
          snapshot == null -> {
            ScheduleEmptyState(
              isLoggedIn = ui.isLoggedIn && !ui.isSessionExpired,
              isSyncing = ui.isSyncingSchedule,
              onSync = { vm.syncSchedule() },
              onGoLogin = { vm.openRelogin() },
            )
          }
          mode == ScheduleViewMode.TODAY -> {
            TodayCoursesView(
              snapshot = snapshot,
              bells = bells,
              week = ui.selectedWeek,
              onCourseClick = { selectedCourse = it },
            )
          }
          else -> {
            WeeklyTimetableView(
              snapshot = snapshot,
              bells = bells,
              week = ui.selectedWeek,
              autoSyncEnabled = ui.autoSyncEnabled,
              onCourseClick = { selectedCourse = it },
            )
          }
        }
      }
    }
  }

  // 考试详情原生 BottomSheet
  selectedExam?.let { exam ->
    ExamDetailSheet(
      exam = exam,
      onAddToCalendar = { vm.createExamCalendarIntent(exam) },
      onDismiss = { selectedExam = null },
    )
  }

  // 课程详情原生 BottomSheet
  selectedCourse?.let { course ->
    ModalBottomSheet(
      onDismissRequest = { selectedCourse = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = p.sheetBg,
      contentColor = p.ink,
    ) {
      CourseDetailSheetContent(
        course = course,
        bells = bells,
        onClose = { selectedCourse = null },
      )
    }
  }

  // 学期选择 BottomSheet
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
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(if (isExamMode) "选择查询学期" else "选择同步学期", style = MaterialTheme.typography.titleLarge, color = p.ink)
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          ui.semesterOptions.forEachIndexed { idx, opt ->
            val current = if (isExamMode) {
              ui.exams != null && ui.exams.xnm == opt.xnm && ui.exams.xqm == opt.xqm
            } else {
              snapshot != null && snapshot.xnm == opt.xnm && snapshot.xqm == opt.xqm
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .fluidClickable(haptic = true) {
                  showSemesterSheet = false
                  if (isExamMode) vm.syncExams(opt.xnm, opt.xqm) else vm.syncSchedule(opt.xnm, opt.xqm)
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = opt.label,
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) p.accentInk else p.ink,
              )
              if (current) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.accentInk)
              }
            }
            if (idx < ui.semesterOptions.lastIndex) FluidInsetDivider()
          }
        }
      }
    }
  }
}

private data class NextClassInfo(
  val label: String,
  val course: CourseItem,
  val timeRange: String,
)

private fun findNextClass(snapshot: ScheduleSnapshot, bells: List<BellPeriod>, week: Int): NextClassInfo? {
  val bellMap = bells.associateBy { it.index }
  val dow = LocalDate.now().dayOfWeek.value
  val now = LocalTime.now()
  val active = snapshot.courses.filter { it.weeks.isEmpty() || week in it.weeks }
  if (active.isEmpty()) return null

  fun timeRangeFor(c: CourseItem): String {
    val s = bellMap[c.startPeriod]?.startTime.orEmpty()
    val e = bellMap[c.endPeriod]?.endTime.orEmpty()
    return if (s.isNotEmpty() && e.isNotEmpty()) "$s–$e" else "第${c.startPeriod}-${c.endPeriod}节"
  }

  val todayCourses = active.filter { it.dayOfWeek == dow }.sortedBy { it.startPeriod }
  val upcomingToday = todayCourses.firstOrNull { c ->
    val endStr = bellMap[c.endPeriod]?.endTime ?: return@firstOrNull true
    val endTime = runCatching { LocalTime.parse(endStr) }.getOrNull() ?: return@firstOrNull true
    endTime.isAfter(now)
  }
  if (upcomingToday != null) {
    return NextClassInfo("下一节课", upcomingToday, timeRangeFor(upcomingToday))
  }

  val dowNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
  for (offset in 1..6) {
    val nextDow = ((dow - 1 + offset) % 7) + 1
    val hit = active.filter { it.dayOfWeek == nextDow }.minByOrNull { it.startPeriod }
    if (hit != null) {
      val dayPrefix = if (offset == 1) "明天" else dowNames[nextDow - 1]
      return NextClassInfo("$dayPrefix · 首节", hit, timeRangeFor(hit))
    }
  }
  return null
}

@Composable
private fun NextClassStrip(
  info: NextClassInfo,
  onClick: () -> Unit,
) {
  val p = CampusTheme.palette
  FluidCard(
    modifier = Modifier
      .fillMaxWidth()
      .fluidClickable(haptic = true, onClick = onClick),
  ) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
          StatusDot(color = p.accent, size = 7.dp)
          Text(
            text = info.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = p.accentInk,
          )
        }
        Text(
          text = info.timeRange,
          style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          color = p.muted,
        )
      }
      Spacer(Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = info.course.name,
          style = MaterialTheme.typography.titleMedium,
          color = p.ink,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        if (info.course.location.isNotBlank()) {
          Text(
            text = info.course.location,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = p.ink2,
          )
        }
      }
    }
  }
}

@Composable
private fun WeeklyTimetableView(
  snapshot: ScheduleSnapshot,
  bells: List<BellPeriod>,
  week: Int,
  autoSyncEnabled: Boolean,
  onCourseClick: (CourseItem) -> Unit,
) {
  val p = CampusTheme.palette
  val totalPeriods = (bells.maxOfOrNull { it.index } ?: 13).coerceAtLeast(12)
  val periodHeight = 56.dp
  val timeAxisWidth = 38.dp
  val todayDow = LocalDate.now().dayOfWeek.value
  val days = listOf("一", "二", "三", "四", "五", "六", "日")

  val activeCourses = remember(snapshot.courses, week) {
    snapshot.courses.filter { it.weeks.isEmpty() || week in it.weeks }
  }
  val showWeekend = remember(activeCourses) {
    activeCourses.any { it.dayOfWeek >= 6 }
  }
  val dayCount = if (showWeekend) 7 else 5
  val nextClass = remember(snapshot, bells, week) { findNextClass(snapshot, bells, week) }
  val syncTime = remember(snapshot.lastSyncedEpochMs) {
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(snapshot.lastSyncedEpochMs))
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 14.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (nextClass != null) {
      NextClassStrip(info = nextClass, onClick = { onCourseClick(nextClass.course) })
    }

    FluidCard(modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
        // 星期表头
        Row(
          modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Spacer(modifier = Modifier.width(timeAxisWidth))
          for (d in 1..dayCount) {
            val isToday = d == todayDow
            Text(
              text = "周${days[d - 1]}",
              modifier = Modifier.weight(1f),
              textAlign = TextAlign.Center,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
              color = if (isToday) p.accentInk else p.muted,
            )
          }
        }
        HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
        Spacer(Modifier.height(6.dp))

        // 网格主体
        Row(modifier = Modifier.fillMaxWidth()) {
          // 左侧节次时间轴
          Column(modifier = Modifier.width(timeAxisWidth)) {
            for (period in 1..totalPeriods) {
              val bell = bells.firstOrNull { it.index == period }
              Column(
                modifier = Modifier.fillMaxWidth().height(periodHeight),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = "$period",
                  style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                  fontWeight = FontWeight.SemiBold,
                  color = p.ink2,
                )
                if (bell != null) {
                  Text(
                    text = bell.startTime,
                    fontSize = 9.sp,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = p.muted,
                  )
                }
              }
            }
          }

          // 每天的课程列
          for (d in 1..dayCount) {
            val dayCourses = activeCourses.filter { it.dayOfWeek == d }
            Box(
              modifier = Modifier
                .weight(1f)
                .height(periodHeight * totalPeriods),
            ) {
              Column(modifier = Modifier.fillMaxSize()) {
                for (period in 1..totalPeriods) {
                  // 课程跨节内部不绘制横线，避免网格线穿过课程块
                  val coveredInside = dayCourses.any { c ->
                    val sp = c.startPeriod.coerceIn(1, totalPeriods)
                    val ep = c.endPeriod.coerceIn(sp, totalPeriods)
                    period in sp until ep
                  }
                  Box(modifier = Modifier.fillMaxWidth().height(periodHeight)) {
                    if (!coveredInside && period < totalPeriods) {
                      HorizontalDivider(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        thickness = 0.5.dp,
                        color = p.hairline.copy(alpha = 0.5f),
                      )
                    }
                  }
                }
              }

              for (c in dayCourses) {
                val sp = c.startPeriod.coerceIn(1, totalPeriods)
                val ep = c.endPeriod.coerceIn(sp, totalPeriods)
                val span = ep - sp + 1
                val spec = p.coursePalette[abs(c.name.hashCode()) % p.coursePalette.size]
                val blockShape = RoundedCornerShape(10.dp)
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = periodHeight * (sp - 1))
                    .height(periodHeight * span)
                    .padding(horizontal = 2.dp, vertical = 1.5.dp)
                    .clip(blockShape)
                    .background(spec.bg)
                    .border(0.5.dp, spec.bar.copy(alpha = if (p.isDark) 0.28f else 0.18f), blockShape)
                    .fluidClickable(haptic = true, pressedScale = 0.96f) { onCourseClick(c) },
                ) {
                  // 左侧 2.5dp 语义色条
                  Box(
                    modifier = Modifier
                      .fillMaxHeight()
                      .width(2.5.dp)
                      .background(spec.bar),
                  )
                  Column(
                    modifier = Modifier
                      .fillMaxSize()
                      .padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = c.name,
                      fontSize = 11.sp,
                      lineHeight = 13.5.sp,
                      fontWeight = FontWeight.SemiBold,
                      color = spec.fg,
                      maxLines = if (span >= 3) 4 else 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (c.location.isNotBlank()) {
                      Text(
                        text = c.location,
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = spec.fg.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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

    Text(
      text = "上次同步 $syncTime · ${if (autoSyncEnabled) "已开后台同步" else "手动同步"} · 共 ${snapshot.courses.size} 门次",
      style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
      color = p.muted,
      textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
  }
}

@Composable
private fun TodayCoursesView(
  snapshot: ScheduleSnapshot,
  bells: List<BellPeriod>,
  week: Int,
  onCourseClick: (CourseItem) -> Unit,
) {
  val p = CampusTheme.palette
  val todayDow = LocalDate.now().dayOfWeek.value
  val dowNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
  val bellMap = remember(bells) { bells.associateBy { it.index } }

  val todayCourses = remember(snapshot.courses, week, todayDow) {
    snapshot.courses
      .filter { it.dayOfWeek == todayDow && (it.weeks.isEmpty() || week in it.weeks) }
      .sortedBy { it.startPeriod }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text(
        text = "${dowNames[todayDow - 1]} · 第 $week 周 · 共 ${todayCourses.size} 门课",
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
      )
    }

    if (todayCourses.isEmpty()) {
      item {
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text("今天没有安排课程", style = MaterialTheme.typography.titleMedium, color = p.ink)
            Text("可以自习、休息，或去场馆看看有没有空场。", style = MaterialTheme.typography.bodySmall, color = p.muted)
          }
        }
      }
    } else {
      items(todayCourses, key = { it.id }) { course ->
        val startClock = bellMap[course.startPeriod]?.startTime.orEmpty()
        val endClock = bellMap[course.endPeriod]?.endTime.orEmpty()
        val spec = p.coursePalette[abs(course.name.hashCode()) % p.coursePalette.size]
        FluidCard(
          modifier = Modifier
            .fillMaxWidth()
            .fluidClickable(haptic = true) { onCourseClick(course) },
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            // 左侧等宽时间轴
            Column(
              modifier = Modifier.width(52.dp),
              horizontalAlignment = Alignment.End,
            ) {
              Text(
                text = startClock.ifEmpty { "第${course.startPeriod}节" },
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = p.ink,
              )
              if (endClock.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                  text = endClock,
                  style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                  color = p.muted,
                )
              }
            }
            Spacer(Modifier.width(12.dp))
            Box(
              modifier = Modifier
                .width(2.5.dp)
                .height(38.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(spec.bar),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(
                text = course.name,
                style = MaterialTheme.typography.titleMedium,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val meta = buildList {
                if (course.location.isNotBlank()) add(course.location)
                if (course.teacher.isNotBlank()) add(course.teacher)
                add("第${course.startPeriod}-${course.endPeriod}节")
              }.joinToString(" · ")
              Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ScheduleEmptyState(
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
        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(26.dp), tint = p.accentInk)
      }
      Text("暂无本地课表缓存", style = MaterialTheme.typography.titleMedium, color = p.ink)
      Text(
        text = if (isLoggedIn) "点击下方按钮从教务系统同步本学期课表与官方作息时间表。"
        else "先在「账号」页完成统一身份认证登录，即可自动拉取并离线查看课表。",
        style = MaterialTheme.typography.bodyMedium,
        color = p.muted,
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(4.dp))
      if (isLoggedIn) {
        FluidPrimaryButton(
          text = "立即同步课表",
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

@Composable
private fun CourseDetailSheetContent(
  course: CourseItem,
  bells: List<BellPeriod>,
  onClose: () -> Unit,
) {
  val p = CampusTheme.palette
  val bellMap = bells.associateBy { it.index }
  val startClock = bellMap[course.startPeriod]?.startTime.orEmpty()
  val endClock = bellMap[course.endPeriod]?.endTime.orEmpty()
  val dowNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
  val dayText = dowNames.getOrElse(course.dayOfWeek - 1) { "周${course.dayOfWeek}" }

  val rows = buildList {
    add("上课时间" to "$dayText 第 ${course.startPeriod}-${course.endPeriod} 节" + if (startClock.isNotEmpty()) " ($startClock–$endClock)" else "")
    if (course.location.isNotBlank()) add("上课地点" to course.location)
    if (course.teacher.isNotBlank()) add("授课教师" to course.teacher)
    if (course.weeksText.isNotBlank()) add("授课周次" to course.weeksText)
    if (course.campus.isNotBlank()) add("校区" to course.campus)
    if (course.credits.isNotBlank()) add("学分" to course.credits)
    if (course.category.isNotBlank()) add("课程类别" to course.category)
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = "$dayText · 第 ${course.startPeriod}-${course.endPeriod} 节",
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
      )
      Text(text = course.name, style = MaterialTheme.typography.titleLarge, color = p.ink)
    }

    FluidCard(modifier = Modifier.fillMaxWidth()) {
      rows.forEachIndexed { idx, (k, v) ->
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
            modifier = Modifier.padding(start = 16.dp),
          )
        }
        if (idx < rows.lastIndex) FluidInsetDivider()
      }
    }

    FluidPrimaryButton(text = "完成", onClick = onClose, modifier = Modifier.fillMaxWidth())
  }
}

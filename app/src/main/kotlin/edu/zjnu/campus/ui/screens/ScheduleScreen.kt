package edu.zjnu.campus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import edu.zjnu.campus.data.model.ScheduleSnapshot
import edu.zjnu.campus.ui.AppTab
import edu.zjnu.campus.ui.CampusUiState
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.theme.CoursePalette
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun ScheduleScreen(
  ui: CampusUiState,
  vm: CampusViewModel,
) {
  val context = LocalContext.current
  var selectedCourse by remember { mutableStateOf<CourseItem?>(null) }
  var semesterMenuExpanded by remember { mutableStateOf(false) }

  val snapshot = ui.schedule
  val bells = snapshot?.bellSchedule?.ifEmpty { ScheduleRepository.DEFAULT_ZJNU_BELLS }
    ?: ScheduleRepository.DEFAULT_ZJNU_BELLS

  Column(modifier = Modifier.fillMaxSize()) {
    // 顶部控制栏：学期 + 周次 + 视图切换 + 同步与导出
    Surface(tonalElevation = 2.dp) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Box {
            AssistChip(
              onClick = { semesterMenuExpanded = true },
              label = {
                Text(
                  text = snapshot?.semesterLabel ?: "选择学期",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              leadingIcon = { Icon(Icons.Default.CalendarMonth, null, Modifier.size(16.dp)) },
            )
            DropdownMenu(
              expanded = semesterMenuExpanded,
              onDismissRequest = { semesterMenuExpanded = false },
            ) {
              ui.semesterOptions.forEach { opt ->
                DropdownMenuItem(
                  text = { Text(opt.label) },
                  onClick = {
                    semesterMenuExpanded = false
                    vm.syncSchedule(opt.xnm, opt.xqm)
                  },
                )
              }
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            if (snapshot != null) {
              IconButton(onClick = {
                vm.createExportIcsIntent()?.let { intent ->
                  context.startActivity(android.content.Intent.createChooser(intent, "导出课表到日历 (.ics)"))
                }
              }) {
                Icon(Icons.Default.IosShare, contentDescription = "导出 ICS 日历")
              }
            }
            IconButton(
              onClick = { vm.syncSchedule() },
              enabled = !ui.isSyncingSchedule,
            ) {
              if (ui.isSyncingSchedule) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Default.Sync, contentDescription = "同步课表")
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = { vm.setWeek(ui.selectedWeek - 1) },
              modifier = Modifier.size(32.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一周")
            }
            Text(
              text = "第 ${ui.selectedWeek} 周",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            IconButton(
              onClick = { vm.setWeek(ui.selectedWeek + 1) },
              modifier = Modifier.size(32.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一周")
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
              selected = !ui.showTodayOnly,
              onClick = { vm.toggleScheduleViewMode(false) },
              label = { Text("周网格") },
            )
            FilterChip(
              selected = ui.showTodayOnly,
              onClick = { vm.toggleScheduleViewMode(true) },
              label = { Text("今日") },
            )
          }
        }

        if (snapshot != null) {
          val syncTime = remember(snapshot.lastSyncedEpochMs) {
            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(snapshot.lastSyncedEpochMs))
          }
          val autoTxt = if (ui.autoSyncEnabled) "已开后台自动同步" else "后台同步已关"
          Text(
            text = "上次同步: $syncTime  ·  $autoTxt  ·  共 ${snapshot.courses.size} 门次",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    if (snapshot == null) {
      ScheduleEmptyState(
        isLoggedIn = ui.isLoggedIn,
        isSyncing = ui.isSyncingSchedule,
        onSync = { vm.syncSchedule() },
        onGoLogin = { vm.selectTab(AppTab.ACCOUNT) },
      )
    } else if (ui.showTodayOnly) {
      TodayCoursesView(
        snapshot = snapshot,
        bells = bells,
        week = ui.selectedWeek,
        onCourseClick = { selectedCourse = it },
      )
    } else {
      WeeklyTimetableGrid(
        snapshot = snapshot,
        bells = bells,
        week = ui.selectedWeek,
        onCourseClick = { selectedCourse = it },
      )
    }
  }

  selectedCourse?.let { c ->
    CourseDetailDialog(course = c, bells = bells, onDismiss = { selectedCourse = null })
  }
}

@Composable
private fun ScheduleEmptyState(
  isLoggedIn: Boolean,
  isSyncing: Boolean,
  onSync: () -> Unit,
  onGoLogin: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Icon(
        Icons.Default.CalendarMonth,
        contentDescription = null,
        modifier = Modifier.size(56.dp),
        tint = MaterialTheme.colorScheme.primary,
      )
      Text("还没有本地课表缓存", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      Text(
        text = if (isLoggedIn) "点击下方按钮从浙师大正方教务自动同步本学期课表与作息时间。"
        else "请先在「账号」页完成统一身份认证登录，之后即可一键与后台自动同步课表。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (isLoggedIn) {
        Button(onClick = onSync, enabled = !isSyncing) {
          Text(if (isSyncing) "正在同步…" else "立即同步课表")
        }
      } else {
        Button(onClick = onGoLogin) {
          Text("前往统一身份认证登录")
        }
      }
    }
  }
}

@Composable
private fun TodayCoursesView(
  snapshot: ScheduleSnapshot,
  bells: List<BellPeriod>,
  week: Int,
  onCourseClick: (CourseItem) -> Unit,
) {
  val todayDow = LocalDate.now().dayOfWeek.value // 1..7
  val dowNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
  val bellMap = remember(bells) { bells.associateBy { it.index } }

  val todayCourses = remember(snapshot.courses, week, todayDow) {
    snapshot.courses
      .filter { it.dayOfWeek == todayDow && (it.weeks.isEmpty() || week in it.weeks) }
      .sortedBy { it.startPeriod }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text(
        text = "今日课表（第 $week 周 · ${dowNames[todayDow - 1]}）",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
      )
    }
    if (todayCourses.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
          Text(
            text = "今天没有安排课程，好好休息或去场馆打球吧！",
            modifier = Modifier.padding(20.dp),
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      }
    } else {
      items(todayCourses, key = { it.id }) { course ->
        val startClock = bellMap[course.startPeriod]?.startTime ?: ""
        val endClock = bellMap[course.endPeriod]?.endTime ?: ""
        val (bg, fg) = CoursePalette[abs(course.name.hashCode()) % CoursePalette.size]
        Card(
          modifier = Modifier.fillMaxWidth().clickable { onCourseClick(course) },
          colors = CardDefaults.cardColors(containerColor = bg),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(course.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg)
              Text(
                text = "第${course.startPeriod}-${course.endPeriod}节",
                style = MaterialTheme.typography.labelMedium,
                color = fg,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              if (startClock.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Default.Schedule, null, Modifier.size(14.dp), tint = fg)
                  Spacer(Modifier.width(4.dp))
                  Text("$startClock-$endClock", style = MaterialTheme.typography.bodySmall, color = fg)
                }
              }
              if (course.location.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Default.LocationOn, null, Modifier.size(14.dp), tint = fg)
                  Spacer(Modifier.width(2.dp))
                  Text(course.location, style = MaterialTheme.typography.bodySmall, color = fg)
                }
              }
              if (course.teacher.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Default.Person, null, Modifier.size(14.dp), tint = fg)
                  Spacer(Modifier.width(2.dp))
                  Text(course.teacher, style = MaterialTheme.typography.bodySmall, color = fg)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WeeklyTimetableGrid(
  snapshot: ScheduleSnapshot,
  bells: List<BellPeriod>,
  week: Int,
  onCourseClick: (CourseItem) -> Unit,
) {
  val totalPeriods = (bells.maxOfOrNull { it.index } ?: 13).coerceAtLeast(12)
  val periodHeight = 56.dp
  val timeAxisWidth = 42.dp
  val todayDow = LocalDate.now().dayOfWeek.value
  val days = listOf("一", "二", "三", "四", "五", "六", "日")
  val showWeekend = remember(snapshot.courses, week) {
    snapshot.courses.any { it.dayOfWeek >= 6 && (it.weeks.isEmpty() || week in it.weeks) }
  }
  val dayCount = if (showWeekend) 7 else 5

  val activeCourses = remember(snapshot.courses, week) {
    snapshot.courses.filter { it.weeks.isEmpty() || week in it.weeks }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    // 星期表头
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .padding(vertical = 6.dp),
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
          fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.Medium,
          color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    HorizontalDivider()

    // 可滚动课表网格
    Row(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState()),
    ) {
      // 左侧节次与作息时间列
      Column(modifier = Modifier.width(timeAxisWidth)) {
        for (p in 1..totalPeriods) {
          val bell = bells.firstOrNull { it.index == p }
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .height(periodHeight)
              .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text("$p", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (bell != null) {
              Text(bell.startTime, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
          // 背景网格线
          Column(modifier = Modifier.fillMaxSize()) {
            for (p in 1..totalPeriods) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(periodHeight)
                  .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
              )
            }
          }
          // 课程色块
          for (c in dayCourses) {
            val sp = c.startPeriod.coerceIn(1, totalPeriods)
            val ep = c.endPeriod.coerceIn(sp, totalPeriods)
            val span = ep - sp + 1
            val (bg, fg) = CoursePalette[abs(c.name.hashCode()) % CoursePalette.size]
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .offset(y = periodHeight * (sp - 1))
                .height(periodHeight * span)
                .padding(2.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(bg)
                .clickable { onCourseClick(c) }
                .padding(horizontal = 4.dp, vertical = 3.dp),
            ) {
              Column {
                Text(
                  text = c.name,
                  fontSize = 11.sp,
                  lineHeight = 13.sp,
                  fontWeight = FontWeight.SemiBold,
                  color = fg,
                  maxLines = if (span >= 3) 4 else 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (c.location.isNotBlank()) {
                  Spacer(Modifier.height(2.dp))
                  Text(
                    text = "@${c.location}",
                    fontSize = 9.5.sp,
                    lineHeight = 11.sp,
                    color = fg.copy(alpha = 0.85f),
                    maxLines = 2,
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

@Composable
private fun CourseDetailDialog(
  course: CourseItem,
  bells: List<BellPeriod>,
  onDismiss: () -> Unit,
) {
  val bellMap = bells.associateBy { it.index }
  val startClock = bellMap[course.startPeriod]?.startTime.orEmpty()
  val endClock = bellMap[course.endPeriod]?.endTime.orEmpty()
  val dowNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
  val dayText = dowNames.getOrElse(course.dayOfWeek - 1) { "周${course.dayOfWeek}" }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(course.name, fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("时间：$dayText 第${course.startPeriod}-${course.endPeriod}节" + if (startClock.isNotEmpty()) " ($startClock-$endClock)" else "")
        if (course.location.isNotBlank()) Text("教室：${course.location}")
        if (course.teacher.isNotBlank()) Text("教师：${course.teacher}")
        if (course.weeksText.isNotBlank()) Text("周次：${course.weeksText}")
        if (course.campus.isNotBlank()) Text("校区：${course.campus}")
        if (course.credits.isNotBlank()) Text("学分：${course.credits}")
        if (course.category.isNotBlank()) Text("类别：${course.category}")
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("知道了") }
    },
  )
}

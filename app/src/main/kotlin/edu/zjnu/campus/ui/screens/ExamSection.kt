package edu.zjnu.campus.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import edu.zjnu.campus.data.ExamRepository
import edu.zjnu.campus.data.model.ExamItem
import edu.zjnu.campus.data.model.ExamSnapshot
import edu.zjnu.campus.ui.components.FluidCard
import edu.zjnu.campus.ui.components.FluidInsetDivider
import edu.zjnu.campus.ui.components.FluidPrimaryButton
import edu.zjnu.campus.ui.components.FluidSecondaryButton
import edu.zjnu.campus.ui.components.fluidClickable
import edu.zjnu.campus.ui.theme.CampusTheme
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.util.Date
import java.util.Locale

@Composable
fun ExamScheduleSection(
  snapshot: ExamSnapshot?,
  isSyncing: Boolean,
  onSync: () -> Unit,
  onExamClick: (ExamItem) -> Unit,
) {
  val p = CampusTheme.palette
  val nowDate = remember { LocalDate.now(ExamRepository.SHANGHAI_ZONE) }
  val nowTime = remember { LocalTime.now(ExamRepository.SHANGHAI_ZONE) }

  if (isSyncing && snapshot == null) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      CircularProgressIndicator(
        modifier = Modifier.size(26.dp),
        strokeWidth = 2.5.dp,
        color = p.accent,
      )
    }
    return
  }

  if (snapshot == null) {
    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(p.accentSoft),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.AutoMirrored.Filled.EventNote, null, Modifier.size(26.dp), tint = p.accentInk)
        }
        Text("同步考试安排", style = MaterialTheme.typography.titleMedium, color = p.ink)
        Text(
          text = "从正方教务系统拉取考试时间、考场地点与座位号，自动离线缓存便于考前随时查看。",
          style = MaterialTheme.typography.bodySmall,
          color = p.muted,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        FluidPrimaryButton(
          text = "查询考试安排",
          loading = isSyncing,
          onClick = onSync,
          modifier = Modifier.fillMaxWidth(0.7f),
        )
      }
    }
    return
  }

  val sortedItems = remember(snapshot.items, nowDate, nowTime) {
    ExamRepository.sortExams(snapshot.items, nowDate, nowTime)
  }
  val upcomingCount = remember(sortedItems, nowDate, nowTime) {
    sortedItems.count { !ExamRepository.isExamPast(it, nowDate, nowTime) && it.examDate.isNotBlank() }
  }
  val nextExamLabel = remember(sortedItems, nowDate, nowTime) {
    val firstUpcoming = sortedItems.firstOrNull { !ExamRepository.isExamPast(it, nowDate, nowTime) && it.examDate.isNotBlank() }
    if (firstUpcoming != null) {
      val info = ExamRepository.formatExamCountdown(firstUpcoming, nowDate, nowTime)
      when (info.badgeText) {
        "今天", "明天", "进行中" -> info.badgeText
        else -> "${info.badgeText}后"
      }
    } else if (sortedItems.any { it.examDate.isBlank() }) {
      "时间待定"
    } else if (sortedItems.isNotEmpty()) {
      "已全部考完"
    } else {
      "—"
    }
  }
  val syncTimeText = remember(snapshot.lastSyncedEpochMs) {
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(snapshot.lastSyncedEpochMs))
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "exam_summary") {
      FluidCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.weight(1f).padding(16.dp)) {
            Text("待考门数", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Spacer(Modifier.height(4.dp))
            Text(
              text = "$upcomingCount",
              style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
              color = if (upcomingCount > 0) p.accentInk else p.ink,
            )
          }
          Box(
            modifier = Modifier
              .width(0.5.dp)
              .height(64.dp)
              .align(Alignment.CenterVertically)
              .background(p.hairline),
          )
          Column(modifier = Modifier.weight(1f).padding(16.dp)) {
            Text("最近一场", style = MaterialTheme.typography.labelMedium, color = p.muted)
            Spacer(Modifier.height(4.dp))
            Text(
              text = nextExamLabel,
              style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
              color = if (upcomingCount > 0) p.ink else p.muted,
              maxLines = 1,
            )
          }
        }
      }
    }

    if (sortedItems.isEmpty()) {
      item(key = "exam_empty") {
        FluidCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("当前学期暂无考试安排", style = MaterialTheme.typography.titleSmall, color = p.ink)
            Text(
              text = "教务系统尚未公布考试时间，可点击上方「学期」切换或刷新重试。",
              style = MaterialTheme.typography.bodySmall,
              color = p.muted,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            FluidPrimaryButton(
              text = "刷新考试安排",
              loading = isSyncing,
              onClick = onSync,
              modifier = Modifier.fillMaxWidth(0.68f),
            )
          }
        }
      }
    } else {
      items(sortedItems, key = { it.id }) { exam ->
        val cd = ExamRepository.formatExamCountdown(exam, nowDate, nowTime)
        ExamCard(
          item = exam,
          countdownText = cd.badgeText,
          dayOfWeekLabel = cd.dayOfWeekLabel,
          isUrgent = cd.isUrgent,
          isPast = cd.isPast,
          onClick = { onExamClick(exam) },
        )
      }
    }

    item(key = "exam_footer") {
      Text(
        text = "上次同步 $syncTimeText · 共 ${sortedItems.size} 门记录",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = p.muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamCard(
  item: ExamItem,
  countdownText: String,
  dayOfWeekLabel: String,
  isUrgent: Boolean,
  isPast: Boolean,
  onClick: () -> Unit,
) {
  val p = CampusTheme.palette
  val badgeBg = when {
    isPast -> p.surface2
    isUrgent -> p.dangerSoft
    else -> p.accentSoft
  }
  val badgeFg = when {
    isPast -> p.muted
    isUrgent -> p.danger
    else -> p.accentInk
  }
  val timeDisplay = ExamRepository.formatExamDisplayTime(item, dayOfWeekLabel)
  val placeDisplay = listOf(item.campus, item.location)
    .filter { it.isNotBlank() }
    .joinToString(" · ")
    .ifBlank { "地点待公布" }

  val tags = buildList {
    if (item.examMode.isNotBlank()) add(item.examMode)
    if (item.examNature.isNotBlank() && item.examNature != "正常考试") add(item.examNature)
  }

  FluidCard(
    modifier = Modifier
      .fillMaxWidth()
      .alpha(if (isPast) 0.65f else 1f)
      .fluidClickable(haptic = true, onClick = onClick),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = item.courseName,
            style = MaterialTheme.typography.titleMedium,
            color = p.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (tags.isNotEmpty() || item.examName.isNotBlank()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              tags.forEach { tag ->
                Box(
                  modifier = Modifier
                    .clip(CircleShape)
                    .background(p.surface2)
                    .border(0.5.dp, p.hairline, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                  Text(tag, style = MaterialTheme.typography.labelSmall, color = p.ink2)
                }
              }
              if (item.examName.isNotBlank()) {
                Text(
                  text = item.examName,
                  style = MaterialTheme.typography.labelSmall,
                  color = p.muted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.align(Alignment.CenterVertically),
                )
              }
            }
          }
        }

        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(badgeBg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = countdownText,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = badgeFg,
          )
        }
      }

      HorizontalDivider(thickness = 0.5.dp, color = p.hairline)

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExamMetaRow("时间", timeDisplay, p.ink)
        ExamMetaRow("地点", placeDisplay, p.ink)
        if (item.seatNumber.isNotBlank()) {
          ExamMetaRow("座位", "${item.seatNumber} 号", p.accentInk, emphasized = true)
        }
      }
    }
  }
}

@Composable
private fun ExamMetaRow(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color,
  emphasized: Boolean = false,
) {
  val p = CampusTheme.palette
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = p.muted)
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
      fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
      color = valueColor,
      textAlign = TextAlign.End,
      modifier = Modifier.padding(start = 12.dp),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamDetailSheet(
  exam: ExamItem,
  onAddToCalendar: () -> Intent?,
  onDismiss: () -> Unit,
) {
  val p = CampusTheme.palette
  val context = LocalContext.current
  val calendarIntent = remember(exam) { onAddToCalendar() }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = exam.examName.ifBlank { "考试安排详情" },
          style = MaterialTheme.typography.labelMedium,
          color = p.muted,
        )
        Text(exam.courseName, style = MaterialTheme.typography.titleLarge, color = p.ink)
      }

      val dayLabel = remember(exam) { ExamRepository.formatExamCountdown(exam).dayOfWeekLabel }
      val detailRows = buildList {
        val timeText = ExamRepository.formatExamDisplayTime(exam, dayLabel)
        add("考试时间" to timeText)
        add("考场地点" to listOf(exam.campus, exam.location).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "待公布" })
        if (exam.seatNumber.isNotBlank()) add("座位号" to "${exam.seatNumber} 号")
        if (exam.courseCode.isNotBlank()) add("课程代码" to exam.courseCode)
        if (exam.credits.isNotBlank()) add("学分" to exam.credits)
        if (exam.examMode.isNotBlank()) add("考核方式" to exam.examMode)
        if (exam.examNature.isNotBlank()) add("考试性质" to exam.examNature)
        if (exam.teacher.isNotBlank()) add("教师/监考" to exam.teacher)
        if (exam.className.isNotBlank()) add("教学班" to exam.className)
        if (exam.note.isNotBlank()) add("备注" to exam.note)
      }

      FluidCard(modifier = Modifier.fillMaxWidth()) {
        detailRows.forEachIndexed { idx, (k, v) ->
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
          ) {
            Text(k, style = MaterialTheme.typography.bodyMedium, color = p.muted)
            Text(
              text = v,
              style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
              fontWeight = FontWeight.Medium,
              color = if (k == "座位号") p.accentInk else p.ink,
              textAlign = TextAlign.End,
              modifier = Modifier.padding(start = 14.dp),
            )
          }
          if (idx < detailRows.lastIndex) FluidInsetDivider()
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (calendarIntent != null) {
          FluidSecondaryButton(
            text = "关闭",
            onClick = onDismiss,
            modifier = Modifier.weight(1f),
          )
          FluidPrimaryButton(
            text = "添加到日历",
            onClick = {
              runCatching { context.startActivity(calendarIntent) }
              onDismiss()
            },
            modifier = Modifier.weight(1.3f),
          )
        } else {
          FluidPrimaryButton(
            text = "关闭",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }
  }
}

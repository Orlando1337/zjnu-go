package edu.zjnu.campus.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import edu.zjnu.campus.core.AppContainer
import edu.zjnu.campus.data.ExamRepository
import edu.zjnu.campus.data.GradeRepository
import edu.zjnu.campus.data.ScheduleRepository
import edu.zjnu.campus.ui.theme.ThemeMode
import edu.zjnu.campus.data.model.ExamItem
import edu.zjnu.campus.data.model.ExamSnapshot
import edu.zjnu.campus.data.model.GradeCourseFilter
import edu.zjnu.campus.data.model.GradeItem
import edu.zjnu.campus.data.model.GradeSnapshot
import edu.zjnu.campus.data.model.GradeSubItem
import edu.zjnu.campus.data.model.LibraryAreaNode
import edu.zjnu.campus.data.model.LibraryConfigInfo
import edu.zjnu.campus.data.model.LibraryDateOption
import edu.zjnu.campus.data.model.LibraryDateSegment
import edu.zjnu.campus.data.model.LibraryDryRunPreview
import edu.zjnu.campus.data.model.LibrarySeatBooking
import edu.zjnu.campus.data.model.LibrarySeatItem
import edu.zjnu.campus.data.model.LoginOutcome
import edu.zjnu.campus.data.model.MfaChallenge
import edu.zjnu.campus.data.model.MyBookingRecord
import edu.zjnu.campus.data.model.OrderPreview
import edu.zjnu.campus.data.model.ScheduleSnapshot
import edu.zjnu.campus.data.model.SelectedBookingCell
import edu.zjnu.campus.data.model.SemesterOption
import edu.zjnu.campus.data.model.SessionCheckState
import edu.zjnu.campus.data.model.UpdateCheckResult
import edu.zjnu.campus.data.model.UpdateDownloadState
import edu.zjnu.campus.data.model.VenueDate
import edu.zjnu.campus.data.model.VenueDaySchedule
import edu.zjnu.campus.data.model.VenueInfo
import edu.zjnu.campus.worker.ScheduleSyncWorker
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
  SCHEDULE("课表"),
  GRADES("成绩"),
  VENUES("场馆"),
  LIBRARY("空间"),
  ACCOUNT("账号"),
}

enum class ScheduleViewMode {
  WEEKLY,
  TODAY,
  EXAMS,
}

data class CampusUiState(
  val currentTab: AppTab = AppTab.SCHEDULE,
  val snackbarMessage: String? = null,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,

  // 认证状态
  val isLoggedIn: Boolean = false,
  val isSessionExpired: Boolean = false,
  val showLoginOverlay: Boolean = false,
  val lastUsername: String = "",
  val isAuthLoading: Boolean = false,
  val authError: String? = null,
  val mfaChallenge: MfaChallenge? = null,
  val mfaStatusTip: String? = null,
  val mfaCooldownSec: Int = 0,
  val deviceBfpTail: String = "",
  val showWebLoginHint: Boolean = false,
  val isWebLoginOpen: Boolean = false,

  // 课表状态
  val schedule: ScheduleSnapshot? = null,
  val isSyncingSchedule: Boolean = false,
  val selectedWeek: Int = 1,
  val scheduleViewMode: ScheduleViewMode = ScheduleViewMode.WEEKLY,
  val autoSyncEnabled: Boolean = true,
  val termStartDate: String = ScheduleRepository.defaultTermStartDate(),
  val semesterOptions: List<SemesterOption> = ScheduleRepository.availableSemesters(),

  // 考试安排状态
  val exams: ExamSnapshot? = null,
  val isSyncingExams: Boolean = false,

  // 成绩与绩点状态
  val grades: GradeSnapshot? = null,
  val isSyncingGrades: Boolean = false,
  val selectedGradeSemesterKey: String? = null, // null = 全部学期
  val gradeCourseFilter: GradeCourseFilter = GradeCourseFilter.ALL,
  val gradeDetailsById: Map<String, List<GradeSubItem>> = emptyMap(),
  val loadingGradeDetailId: String? = null,
  val gradeDetailError: String? = null,

  // 场馆与预约状态（合并至「场馆」页）
  val showMyBookingsTab: Boolean = false,
  val venues: List<VenueInfo> = emptyList(),
  val selectedVenue: VenueInfo? = null,
  val venueDates: List<VenueDate> = emptyList(),
  val selectedDate: VenueDate? = null,
  val daySchedule: VenueDaySchedule? = null,
  val isLoadingVenues: Boolean = false,
  val selectedCells: List<SelectedBookingCell> = emptyList(),
  val orderPreview: OrderPreview? = null,
  val isSubmittingOrder: Boolean = false,
  val myBookings: List<MyBookingRecord> = emptyList(),
  val isLoadingOrders: Boolean = false,
  val isCancelingOrder: Boolean = false,

  // 图书馆空间预约状态（人工确认单笔预约与取消）
  val showMyLibraryTab: Boolean = false,
  val libraryConfig: LibraryConfigInfo? = null,
  val libraryDates: List<LibraryDateOption> = emptyList(),
  val selectedLibraryDate: LibraryDateOption? = null,
  val libraryTree: List<LibraryAreaNode> = emptyList(),
  val selectedLibraryBuilding: LibraryAreaNode? = null,
  val selectedLibraryFloor: LibraryAreaNode? = null,
  val selectedLibraryArea: LibraryAreaNode? = null,
  val libraryAreaDates: List<LibraryDateOption> = emptyList(),
  val selectedLibrarySegment: LibraryDateSegment? = null,
  val librarySeats: List<LibrarySeatItem> = emptyList(),
  val librarySeatNotice: String = "",
  val libraryFreeOnly: Boolean = true,
  val isLoadingLibrary: Boolean = false,
  val libraryPreview: LibraryDryRunPreview? = null,
  val isSubmittingLibraryOrder: Boolean = false,
  val myLibraryBookings: List<LibrarySeatBooking> = emptyList(),
  val isLoadingLibraryOrders: Boolean = false,
  val isCancelingLibraryOrder: Boolean = false,

  // 云更新状态
  val currentVersionCode: Int = 0,
  val currentVersionName: String = "",
  val updateSource: String = "",
  val updateMirrorPrefix: String = "",
  val autoCheckUpdate: Boolean = true,
  val isCheckingUpdate: Boolean = false,
  val availableUpdate: UpdateCheckResult? = null,
  val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
)

class CampusViewModel(application: Application) : AndroidViewModel(application) {
  private val container = AppContainer.get(application)
  private val authRepo = container.authRepository
  private val scheduleRepo = container.scheduleRepository
  private val examRepo = container.examRepository
  private val gradeRepo = container.gradeRepository
  private val tycgRepo = container.tycgRepository
  private val libraryRepo = container.libraryRepository
  private val updateRepo = container.updateRepository

  private val themePrefs = application.getSharedPreferences("zjnu_theme_prefs", Context.MODE_PRIVATE)

  private val _ui = MutableStateFlow(CampusUiState())
  val ui: StateFlow<CampusUiState> = _ui.asStateFlow()

  private var cooldownJob: Job? = null
  private var updateCheckJob: Job? = null
  private var updateDownloadJob: Job? = null
  private var lastAutoPromptedVersion: String? = null
  private var lastManualCheckClickMs: Long = 0L
  private var autoLaunchedInstallerVersion: String? = null

  init {
    val hasSavedSession = container.cookieJar.hasAnyCookies()
    val cached = scheduleRepo.loadCachedSnapshot()
    val cachedExams = examRepo.loadCachedSnapshot()
    val cachedGrades = gradeRepo.loadCachedSnapshot()
    val hasOfflineCache = cached != null || cachedExams != null || cachedGrades != null
    val allowOfflineBrowse = hasOfflineCache && !container.cookieJar.isExplicitLogout()
    val termStart = cached?.termStartDate ?: scheduleRepo.getSavedTermStartDate()
    val autoSync = scheduleRepo.isAutoSyncEnabled()
    val bfp = container.cookieJar.getOrCreateDeviceBfp(reset = false)
    val lastUsername = container.cookieJar.getLastUsername()
    val (verCode, verName) = updateRepo.currentVersion()
    val updateSource = updateRepo.getUpdateSource()
    val updateMirror = updateRepo.getMirrorPrefix()
    val autoCheck = updateRepo.isAutoCheckEnabled()
    val savedTheme = ThemeMode.fromKey(themePrefs.getString("theme_mode", null))
    _ui.update {
      it.copy(
        isLoggedIn = hasSavedSession || allowOfflineBrowse,
        isSessionExpired = !hasSavedSession && allowOfflineBrowse,
        lastUsername = lastUsername,
        themeMode = savedTheme,
        schedule = cached,
        exams = cachedExams,
        grades = cachedGrades,
        termStartDate = termStart,
        selectedWeek = ScheduleRepository.currentWeekNumber(termStart),
        autoSyncEnabled = autoSync,
        deviceBfpTail = bfp.takeLast(6),
        currentVersionCode = verCode,
        currentVersionName = verName,
        updateSource = updateSource,
        updateMirrorPrefix = updateMirror,
        autoCheckUpdate = autoCheck,
      )
    }
    if (autoSync) {
      ScheduleSyncWorker.schedulePeriodic(application)
    }
    checkSessionSilently()
    if (autoCheck) {
      checkForUpdate(silent = true)
    }
  }

  fun selectTab(tab: AppTab) {
    _ui.update { it.copy(currentTab = tab) }
    val liveSession = _ui.value.isLoggedIn && !_ui.value.isSessionExpired
    when (tab) {
      AppTab.GRADES -> if (_ui.value.grades == null && liveSession && !_ui.value.isSyncingGrades) syncGrades()
      AppTab.VENUES -> if (liveSession) {
        if (_ui.value.showMyBookingsTab) loadMyBookings()
        else if (_ui.value.venues.isEmpty()) loadVenues()
      }
      AppTab.LIBRARY -> if (liveSession) {
        if (_ui.value.showMyLibraryTab) loadMyLibraryBookings()
        else if (_ui.value.libraryTree.isEmpty()) loadLibraryHome()
      }
      else -> Unit
    }
  }

  fun setVenuesSubTab(showBookings: Boolean) {
    _ui.update { it.copy(showMyBookingsTab = showBookings) }
    if (!_ui.value.isLoggedIn || _ui.value.isSessionExpired) return
    if (showBookings) {
      loadMyBookings()
    } else if (_ui.value.venues.isEmpty()) {
      loadVenues()
    }
  }

  fun clearSnackbar() {
    _ui.update { it.copy(snackbarMessage = null) }
  }

  fun showToast(message: String) {
    notify(message)
  }

  fun setThemeMode(mode: ThemeMode) {
    themePrefs.edit().putString("theme_mode", mode.key).apply()
    _ui.update { it.copy(themeMode = mode) }
    notify("已切换为${mode.label}")
  }

  private fun notify(msg: String) {
    _ui.update { it.copy(snackbarMessage = msg) }
  }

  // ==================== 认证与交互式二验 ====================

  private fun hasOfflineCache(): Boolean {
    val cur = _ui.value
    return cur.schedule != null || cur.exams != null || cur.grades != null
  }

  private fun isSessionExpiredError(error: Throwable): Boolean {
    val msg = error.message.orEmpty()
    return "过期" in msg || "未登录" in msg || "请先登录" in msg || "重新登录" in msg
  }

  private fun handleApiFailure(error: Throwable, prefix: String) {
    if (isSessionExpiredError(error)) {
      _ui.update { it.copy(isSessionExpired = true) }
      notify("登录已过期，请点击「重新登录」")
    } else {
      notify("$prefix：${error.message}")
    }
  }

  private fun onAuthSuccess(usedUsername: String? = null, message: String) {
    val cleanUser = usedUsername?.trim().orEmpty()
    if (cleanUser.isNotEmpty()) {
      container.cookieJar.saveLastUsername(cleanUser)
    }
    container.cookieJar.setExplicitLogout(false)
    val wasOverlay = _ui.value.showLoginOverlay
    val keepTab = _ui.value.currentTab
    val bfp = container.cookieJar.getOrCreateDeviceBfp(reset = false)
    cooldownJob?.cancel()
    _ui.update {
      it.copy(
        isLoggedIn = true,
        isSessionExpired = false,
        showLoginOverlay = false,
        isAuthLoading = false,
        isWebLoginOpen = false,
        showWebLoginHint = false,
        authError = null,
        mfaChallenge = null,
        mfaStatusTip = null,
        mfaCooldownSec = 0,
        lastUsername = cleanUser.ifEmpty { it.lastUsername },
        deviceBfpTail = bfp.takeLast(6),
        currentTab = if (wasOverlay) keepTab else AppTab.SCHEDULE,
      )
    }
    notify(message)
    if (wasOverlay) {
      when (keepTab) {
        AppTab.SCHEDULE -> if (_ui.value.scheduleViewMode == ScheduleViewMode.EXAMS) syncExams() else syncSchedule()
        AppTab.GRADES -> syncGrades()
        AppTab.VENUES -> if (_ui.value.showMyBookingsTab) loadMyBookings() else refreshCurrentVenue()
        AppTab.LIBRARY -> refreshCurrentLibrary()
        AppTab.ACCOUNT -> if (_ui.value.schedule == null) syncSchedule()
      }
    } else {
      syncSchedule()
    }
  }

  fun openRelogin() {
    _ui.update {
      it.copy(
        showLoginOverlay = true,
        authError = null,
        mfaChallenge = null,
        mfaStatusTip = null,
        showWebLoginHint = false,
      )
    }
  }

  fun closeRelogin() {
    cooldownJob?.cancel()
    _ui.update {
      it.copy(
        showLoginOverlay = false,
        authError = null,
        mfaChallenge = null,
        mfaStatusTip = null,
        mfaCooldownSec = 0,
        showWebLoginHint = false,
      )
    }
  }

  fun checkSessionSilently(showToast: Boolean = false) {
    viewModelScope.launch {
      _ui.update { it.copy(isAuthLoading = true, authError = null) }
      when (authRepo.checkSessionState()) {
        SessionCheckState.VALID -> {
          container.cookieJar.setExplicitLogout(false)
          _ui.update { it.copy(isLoggedIn = true, isSessionExpired = false, isAuthLoading = false) }
          if (showToast) notify("当前账号登录状态正常")
          if (_ui.value.schedule == null) syncSchedule()
        }
        SessionCheckState.EXPIRED -> {
          val canBrowseOffline = hasOfflineCache() && !container.cookieJar.isExplicitLogout()
          _ui.update {
            it.copy(
              isLoggedIn = canBrowseOffline,
              isSessionExpired = canBrowseOffline,
              isAuthLoading = false,
              venues = emptyList(),
              daySchedule = null,
              selectedCells = emptyList(),
              myBookings = emptyList(),
              libraryTree = emptyList(),
              librarySeats = emptyList(),
              myLibraryBookings = emptyList(),
            )
          }
          if (showToast) {
            notify("登录状态已过期，可点击「重新登录」恢复联网")
          }
        }
        SessionCheckState.NETWORK_ERROR -> {
          val hasCookies = container.cookieJar.hasAnyCookies()
          val canBrowseOffline = hasOfflineCache() && !container.cookieJar.isExplicitLogout()
          _ui.update {
            it.copy(
              isLoggedIn = hasCookies || canBrowseOffline,
              isSessionExpired = !hasCookies && canBrowseOffline,
              isAuthLoading = false,
            )
          }
          if (showToast) notify("网络异常，暂无法校验登录状态")
        }
      }
    }
  }

  fun login(username: String, password: String, rememberMe: Boolean) {
    val cleanUser = username.trim()
    if (cleanUser.isEmpty() || password.isBlank()) {
      _ui.update { it.copy(authError = "请输入学号/工号和密码") }
      return
    }
    container.cookieJar.saveLastUsername(cleanUser)
    viewModelScope.launch {
      _ui.update {
        it.copy(
          isAuthLoading = true,
          authError = null,
          mfaChallenge = null,
          mfaStatusTip = null,
          showWebLoginHint = false,
          lastUsername = cleanUser,
        )
      }
      when (val outcome = authRepo.loginWithPassword(cleanUser, password, rememberMe = rememberMe)) {
        is LoginOutcome.LoggedIn -> {
          onAuthSuccess(cleanUser, if (_ui.value.showLoginOverlay) "重新登录成功" else "统一身份认证登录成功！")
        }
        is LoginOutcome.MfaRequired -> {
          _ui.update {
            it.copy(
              isAuthLoading = false,
              mfaChallenge = outcome.challenge,
              mfaStatusTip = "检测到非可信设备，请选择验证方式并获取验证码",
              showWebLoginHint = false,
            )
          }
        }
        is LoginOutcome.CaptchaRequired -> {
          _ui.update { it.copy(isAuthLoading = false, authError = outcome.message, showWebLoginHint = true) }
        }
        is LoginOutcome.Failed -> {
          val suggestWeb = "完善个人信息" in outcome.message || "未跳转到预期登录页" in outcome.message
          _ui.update { it.copy(isAuthLoading = false, authError = outcome.message, showWebLoginHint = suggestWeb) }
        }
      }
    }
  }

  fun openWebLogin() {
    _ui.update { it.copy(isWebLoginOpen = true) }
  }

  fun closeWebLogin() {
    _ui.update { it.copy(isWebLoginOpen = false) }
  }

  fun completeWebViewLogin(
    rootCookies: String?,
    authCookies: String?,
    onFinished: (Boolean, String?) -> Unit,
  ) {
    viewModelScope.launch {
      when (authRepo.importWebViewSession(rootCookies, authCookies)) {
        SessionCheckState.VALID -> {
          onAuthSuccess(null, if (_ui.value.showLoginOverlay) "重新登录成功" else "网页验证登录成功，正在自动同步课表……")
          onFinished(true, null)
        }
        SessionCheckState.EXPIRED -> {
          onFinished(false, "尚未检测到有效门户登录态，请确认已进入「资源访问控制系统」后再试")
        }
        SessionCheckState.NETWORK_ERROR -> {
          onFinished(false, "网络异常，暂无法校验网页登录态，请稍后重试")
        }
      }
    }
  }

  fun switchMfaMethod(targetType: String) {
    val ch = _ui.value.mfaChallenge ?: return
    viewModelScope.launch {
      _ui.update { it.copy(isAuthLoading = true, authError = null) }
      authRepo.switchMfaMethod(ch, targetType).fold(
        onSuccess = { updated ->
          cooldownJob?.cancel()
          _ui.update {
            it.copy(
              isAuthLoading = false,
              mfaChallenge = updated,
              mfaCooldownSec = 0,
              mfaStatusTip = "已切换验证方式，请点击「发送验证码」",
            )
          }
        },
        onFailure = { e ->
          _ui.update { it.copy(isAuthLoading = false, authError = e.message ?: "切换失败") }
        },
      )
    }
  }

  fun sendMfaCode() {
    val ch = _ui.value.mfaChallenge ?: return
    viewModelScope.launch {
      _ui.update { it.copy(isAuthLoading = true, authError = null) }
      authRepo.sendMfaDynamicCode(ch).fold(
        onSuccess = { (msg, cooldown) ->
          _ui.update { it.copy(isAuthLoading = false, mfaStatusTip = msg) }
          startCooldown(cooldown)
        },
        onFailure = { e ->
          _ui.update { it.copy(isAuthLoading = false, authError = e.message ?: "发送验证码失败") }
        },
      )
    }
  }

  private fun startCooldown(seconds: Int) {
    cooldownJob?.cancel()
    cooldownJob = viewModelScope.launch {
      var remain = seconds.coerceAtLeast(0)
      while (remain > 0) {
        _ui.update { it.copy(mfaCooldownSec = remain) }
        delay(1000L)
        remain--
      }
      _ui.update { it.copy(mfaCooldownSec = 0) }
    }
  }

  fun submitMfaCode(code: String, trustDevice: Boolean) {
    val ch = _ui.value.mfaChallenge ?: return
    viewModelScope.launch {
      _ui.update { it.copy(isAuthLoading = true, authError = null) }
      when (val outcome = authRepo.submitMfaCode(ch, code, trustDevice)) {
        is LoginOutcome.LoggedIn -> {
          onAuthSuccess(ch.reAuthUserId.ifBlank { null }, if (_ui.value.showLoginOverlay) "二次验证通过，已恢复登录" else "二次验证通过，正在自动同步课表……")
        }
        is LoginOutcome.Failed -> {
          val suggestWeb = "回调门户失败" in outcome.message || "完善个人信息" in outcome.message
          _ui.update { it.copy(isAuthLoading = false, authError = outcome.message, showWebLoginHint = suggestWeb) }
        }
        else -> {
          _ui.update { it.copy(isAuthLoading = false, authError = "二验未完成，请重试") }
        }
      }
    }
  }

  fun cancelMfa() {
    cooldownJob?.cancel()
    _ui.update {
      it.copy(
        mfaChallenge = null,
        mfaStatusTip = null,
        mfaCooldownSec = 0,
        authError = null,
        showWebLoginHint = false,
      )
    }
  }

  fun logout(resetDeviceBfp: Boolean = false) {
    authRepo.clearSession(resetDeviceBfp)
    container.cookieJar.setExplicitLogout(true)
    tycgRepo.clearToken()
    libraryRepo.clearToken()
    examRepo.clearSessionCache()
    gradeRepo.clearSessionCache()
    val bfp = container.cookieJar.getOrCreateDeviceBfp(reset = false)
    _ui.update {
      it.copy(
        isLoggedIn = false,
        isSessionExpired = false,
        showLoginOverlay = false,
        mfaChallenge = null,
        venues = emptyList(),
        daySchedule = null,
        selectedCells = emptyList(),
        myBookings = emptyList(),
        libraryTree = emptyList(),
        libraryDates = emptyList(),
        libraryAreaDates = emptyList(),
        librarySeats = emptyList(),
        librarySeatNotice = "",
        selectedLibraryBuilding = null,
        selectedLibraryFloor = null,
        selectedLibraryArea = null,
        selectedLibraryDate = null,
        selectedLibrarySegment = null,
        libraryPreview = null,
        myLibraryBookings = emptyList(),
        gradeDetailsById = emptyMap(),
        loadingGradeDetailId = null,
        gradeDetailError = null,
        deviceBfpTail = bfp.takeLast(6),
      )
    }
    notify(if (resetDeviceBfp) "已清除会话并重置设备标识" else "已退出登录（已保留可信设备标识）")
  }

  // ==================== 课表自动同步与设置 ====================

  fun syncSchedule(xnm: String? = null, xqm: String? = null) {
    viewModelScope.launch {
      _ui.update { it.copy(isSyncingSchedule = true) }
      scheduleRepo.syncSchedule(xnm, xqm).fold(
        onSuccess = { snap ->
          _ui.update {
            it.copy(
              schedule = snap,
              isSyncingSchedule = false,
              isLoggedIn = true,
              isSessionExpired = false,
              selectedWeek = ScheduleRepository.currentWeekNumber(snap.termStartDate),
            )
          }
          notify("课表同步完成：${snap.semesterLabel}（共 ${snap.courses.size} 条课程安排）")
        },
        onFailure = { e ->
          _ui.update { it.copy(isSyncingSchedule = false) }
          handleApiFailure(e, "课表同步失败")
        },
      )
    }
  }

  fun setWeek(week: Int) {
    _ui.update { it.copy(selectedWeek = week.coerceIn(1, 22)) }
  }

  fun setScheduleViewMode(mode: ScheduleViewMode) {
    _ui.update { it.copy(scheduleViewMode = mode) }
    if (mode == ScheduleViewMode.EXAMS && _ui.value.exams == null && _ui.value.isLoggedIn && !_ui.value.isSessionExpired && !_ui.value.isSyncingExams) {
      syncExams()
    }
  }

  // ==================== 考试安排查询与日历添加 ====================

  fun syncExams(xnm: String? = null, xqm: String? = null) {
    if (_ui.value.isSyncingExams) return
    viewModelScope.launch {
      _ui.update { it.copy(isSyncingExams = true) }
      val preferred = _ui.value.schedule?.let { it.xnm to it.xqm }
      examRepo.syncExams(xnmOverride = xnm, xqmOverride = xqm, preferredTerm = preferred).fold(
        onSuccess = { snap ->
          _ui.update { it.copy(exams = snap, isSyncingExams = false, isLoggedIn = true, isSessionExpired = false) }
          val tip = if (snap.items.isEmpty()) {
            "${snap.semesterLabel} 暂未公布考试安排"
          } else {
            "考试安排同步完成：${snap.semesterLabel}（共 ${snap.items.size} 门）"
          }
          notify(tip)
        },
        onFailure = { e ->
          _ui.update { it.copy(isSyncingExams = false) }
          handleApiFailure(e, "查询考试安排失败")
        },
      )
    }
  }

  fun createExamCalendarIntent(exam: ExamItem): Intent? {
    val date = runCatching { LocalDate.parse(exam.examDate) }.getOrNull() ?: return null
    val start = runCatching { LocalTime.parse(exam.startTime) }.getOrNull()
    val end = runCatching { LocalTime.parse(exam.endTime) }.getOrNull()
    val isAllDay = start == null
    val startMs = if (start != null) {
      ZonedDateTime.of(date, start, ExamRepository.SHANGHAI_ZONE).toInstant().toEpochMilli()
    } else {
      date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val endMs = if (start != null) {
      val effectiveEnd = end ?: start.plusHours(2)
      ZonedDateTime.of(date, effectiveEnd, ExamRepository.SHANGHAI_ZONE).toInstant().toEpochMilli()
    } else {
      date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val location = listOf(exam.campus, exam.location).filter { it.isNotBlank() }.joinToString(" ")
    val desc = buildList {
      if (exam.examName.isNotBlank()) add("考试批次：${exam.examName}")
      if (isAllDay && exam.examTimeRaw.isNotBlank()) add("考试时间：${exam.examTimeRaw}")
      if (exam.seatNumber.isNotBlank()) add("座位号：${exam.seatNumber}")
      if (exam.examMode.isNotBlank()) add("考核方式：${exam.examMode}")
      if (exam.teacher.isNotBlank()) add("教师/监考：${exam.teacher}")
      if (exam.note.isNotBlank()) add("备注：${exam.note}")
    }.joinToString("\n")
    return Intent(Intent.ACTION_INSERT).apply {
      data = CalendarContract.Events.CONTENT_URI
      putExtra(CalendarContract.Events.TITLE, "考试 · ${exam.courseName}")
      putExtra(CalendarContract.Events.EVENT_LOCATION, location)
      putExtra(CalendarContract.Events.DESCRIPTION, desc)
      putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
      putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
      if (isAllDay) putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
    }
  }

  fun toggleAutoSync(enabled: Boolean) {
    scheduleRepo.setAutoSyncEnabled(enabled)
    _ui.update { it.copy(autoSyncEnabled = enabled) }
    val app = getApplication<Application>()
    if (enabled) {
      ScheduleSyncWorker.schedulePeriodic(app)
      notify("已开启后台自动同步课表（每 12 小时）")
    } else {
      ScheduleSyncWorker.cancel(app)
      notify("已关闭后台自动同步课表")
    }
  }

  fun updateTermStartDate(dateStr: String) {
    val trimmed = dateStr.trim()
    val parsed = runCatching { java.time.LocalDate.parse(trimmed) }.getOrNull()
    if (parsed == null) {
      notify("日期格式无效，请使用 YYYY-MM-DD（如 2026-09-07）")
      return
    }
    scheduleRepo.setSavedTermStartDate(trimmed)
    _ui.update {
      it.copy(
        termStartDate = trimmed,
        schedule = it.schedule?.copy(termStartDate = trimmed),
        selectedWeek = ScheduleRepository.currentWeekNumber(trimmed),
      )
    }
    notify("已更新第1周开学日期为 $trimmed")
  }

  fun createExportIcsIntent(): Intent? {
    val snap = _ui.value.schedule ?: return null
    val app = getApplication<Application>()
    val file = scheduleRepo.exportIcsFile(snap)
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
    return Intent(Intent.ACTION_SEND).apply {
      type = "text/calendar"
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "浙师大课表 ${snap.semesterLabel}")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  // ==================== 成绩与绩点查询 ====================

  fun syncGrades(xnm: String? = null, xqm: String? = null) {
    if (_ui.value.isSyncingGrades) return
    viewModelScope.launch {
      _ui.update { it.copy(isSyncingGrades = true) }
      gradeRepo.syncGrades(xnm, xqm).fold(
        onSuccess = { snap ->
          val availableKeys = GradeRepository.extractSemesterKeys(snap.items).map { it.first }.toSet()
          val nextSelected = _ui.value.selectedGradeSemesterKey?.takeIf { it in availableKeys }
          _ui.update {
            it.copy(
              grades = snap,
              isSyncingGrades = false,
              isLoggedIn = true,
              isSessionExpired = false,
              selectedGradeSemesterKey = nextSelected,
              gradeDetailsById = emptyMap(),
            )
          }
          val active = snap.items.count { !it.isOverridden }
          val msg = if (active == 0) {
            "教务系统暂未返回已发布成绩记录"
          } else {
            "成绩同步完成，共 $active 门有效课程"
          }
          notify(msg)
        },
        onFailure = { e ->
          _ui.update { it.copy(isSyncingGrades = false) }
          handleApiFailure(e, "成绩同步失败")
        },
      )
    }
  }

  fun selectGradeSemester(semesterKey: String?) {
    _ui.update { it.copy(selectedGradeSemesterKey = semesterKey) }
  }

  fun setGradeCourseFilter(filter: GradeCourseFilter) {
    _ui.update { it.copy(gradeCourseFilter = filter) }
  }

  fun loadGradeDetail(item: GradeItem) {
    if (item.jxbId.isBlank()) {
      _ui.update { it.copy(loadingGradeDetailId = null, gradeDetailError = null) }
      return
    }
    if (item.id in _ui.value.gradeDetailsById) {
      _ui.update { it.copy(loadingGradeDetailId = null, gradeDetailError = null) }
      return
    }
    if (!_ui.value.isLoggedIn) {
      _ui.update { it.copy(loadingGradeDetailId = null, gradeDetailError = "当前为离线缓存，登录后可拉取平时/期末分项明细") }
      return
    }
    viewModelScope.launch {
      _ui.update { it.copy(loadingGradeDetailId = item.id, gradeDetailError = null) }
      gradeRepo.fetchGradeDetail(item).fold(
        onSuccess = { subItems ->
          _ui.update {
            it.copy(
              loadingGradeDetailId = if (it.loadingGradeDetailId == item.id) null else it.loadingGradeDetailId,
              gradeDetailsById = it.gradeDetailsById + (item.id to subItems),
              gradeDetailError = null,
            )
          }
        },
        onFailure = { e ->
          _ui.update {
            it.copy(
              loadingGradeDetailId = if (it.loadingGradeDetailId == item.id) null else it.loadingGradeDetailId,
              gradeDetailError = e.message ?: "未获取到分项明细",
            )
          }
        },
      )
    }
  }

  // ==================== 体育场馆查询与单次确认下单 ====================

  fun loadVenues() {
    viewModelScope.launch {
      _ui.update { it.copy(isLoadingVenues = true) }
      tycgRepo.listVenues().fold(
        onSuccess = { list ->
          val chosen = _ui.value.selectedVenue?.takeIf { prev -> list.any { it.id == prev.id } }
            ?: list.minByOrNull {
              edu.zjnu.campus.ui.components.sportCategorySortIndex(
                edu.zjnu.campus.ui.components.sportCategoryLabel(it.name),
              )
            }
          _ui.update { it.copy(venues = list, selectedVenue = chosen, isLoadingVenues = false, isLoggedIn = true, isSessionExpired = false) }
          if (chosen != null) {
            selectVenue(chosen)
          }
        },
        onFailure = { e ->
          _ui.update { it.copy(isLoadingVenues = false) }
          handleApiFailure(e, "读取场馆失败")
        },
      )
    }
  }

  fun selectSportCategory(category: String) {
    val currentVenue = _ui.value.selectedVenue
    if (currentVenue != null && edu.zjnu.campus.ui.components.sportCategoryLabel(currentVenue.name) == category) {
      return
    }
    val target = _ui.value.venues.firstOrNull {
      edu.zjnu.campus.ui.components.sportCategoryLabel(it.name) == category
    } ?: return
    selectVenue(target)
  }

  fun selectVenue(venue: VenueInfo) {
    viewModelScope.launch {
      _ui.update { it.copy(selectedVenue = venue, selectedCells = emptyList(), isLoadingVenues = true) }
      tycgRepo.getVenueDates(venue.id).fold(
        onSuccess = { dates ->
          val chosenDate = _ui.value.selectedDate?.takeIf { prev -> dates.any { it.date == prev.date } } ?: dates.firstOrNull()
          _ui.update { it.copy(venueDates = dates, selectedDate = chosenDate) }
          if (chosenDate != null) {
            loadDaySchedule(venue, chosenDate)
          } else {
            _ui.update { it.copy(isLoadingVenues = false, daySchedule = null) }
          }
        },
        onFailure = { e ->
          _ui.update { it.copy(isLoadingVenues = false) }
          handleApiFailure(e, "读取开放日期失败")
        },
      )
    }
  }

  fun selectVenueDate(date: VenueDate) {
    val venue = _ui.value.selectedVenue ?: return
    _ui.update { it.copy(selectedDate = date, selectedCells = emptyList()) }
    loadDaySchedule(venue, date)
  }

  fun refreshCurrentVenue() {
    val venue = _ui.value.selectedVenue
    val date = _ui.value.selectedDate
    if (venue != null && date != null) {
      loadDaySchedule(venue, date)
    } else {
      loadVenues()
    }
  }

  private fun loadDaySchedule(venue: VenueInfo, date: VenueDate) {
    viewModelScope.launch {
      _ui.update { it.copy(isLoadingVenues = true) }
      tycgRepo.loadVenueDaySchedule(venue, date).fold(
        onSuccess = { day ->
          _ui.update { it.copy(daySchedule = day, isLoadingVenues = false) }
        },
        onFailure = { e ->
          _ui.update { it.copy(isLoadingVenues = false) }
          handleApiFailure(e, "读取空闲场次失败")
        },
      )
    }
  }

  fun toggleCourtSelection(cell: SelectedBookingCell) {
    val current = _ui.value.selectedCells.toMutableList()
    val idx = current.indexOfFirst { it.cell.priceId == cell.cell.priceId }
    if (idx >= 0) {
      current.removeAt(idx)
    } else {
      current.add(cell)
    }
    _ui.update { it.copy(selectedCells = current) }
  }

  fun openOrderPreview() {
    val day = _ui.value.daySchedule ?: return
    val cells = _ui.value.selectedCells
    if (cells.isEmpty()) return
    val preview = tycgRepo.buildOrderPreview(cells, day.maxCourts, day.maxSlotsPerCourt)
    _ui.update { it.copy(orderPreview = preview) }
  }

  fun dismissOrderPreview() {
    _ui.update { it.copy(orderPreview = null) }
  }

  fun confirmAndSubmitOrder() {
    val preview = _ui.value.orderPreview ?: return
    if (preview.warnings.isNotEmpty()) {
      notify("所选场地超出场馆限额，已阻止提交")
      return
    }
    viewModelScope.launch {
      _ui.update { it.copy(isSubmittingOrder = true) }
      tycgRepo.submitOrder(preview).fold(
        onSuccess = { msg ->
          _ui.update { it.copy(isSubmittingOrder = false, orderPreview = null, selectedCells = emptyList()) }
          notify(msg)
          refreshCurrentVenue()
          loadMyBookings()
        },
        onFailure = { e ->
          _ui.update { it.copy(isSubmittingOrder = false) }
          notify("预约失败：${e.message}")
        },
      )
    }
  }

  // ==================== 我的预约与退场地 ====================

  fun loadMyBookings() {
    viewModelScope.launch {
      _ui.update { it.copy(isLoadingOrders = true) }
      tycgRepo.getMyBookings().fold(
        onSuccess = { list ->
          _ui.update { it.copy(myBookings = list, isLoadingOrders = false, isLoggedIn = true, isSessionExpired = false) }
        },
        onFailure = { e ->
          _ui.update { it.copy(isLoadingOrders = false) }
          handleApiFailure(e, "获取预约记录失败")
        },
      )
    }
  }

  fun cancelBooking(record: MyBookingRecord, onSuccessDismiss: () -> Unit) {
    if (_ui.value.isCancelingOrder) return
    viewModelScope.launch {
      _ui.update { it.copy(isCancelingOrder = true) }
      tycgRepo.cancelBooking(record).fold(
        onSuccess = { msg ->
          _ui.update { it.copy(isCancelingOrder = false) }
          onSuccessDismiss()
          notify(msg)
          loadMyBookings()
          if (_ui.value.selectedVenue != null && _ui.value.selectedDate != null) {
            refreshCurrentVenue()
          }
        },
        onFailure = { e ->
          _ui.update { it.copy(isCancelingOrder = false) }
          notify("退场失败：${e.message}")
        },
      )
    }
  }

  // ==================== 图书馆空间预约（人工确认单笔预约与取消） ====================

  fun setLibrarySubTab(showBookings: Boolean) {
    _ui.update { it.copy(showMyLibraryTab = showBookings) }
    if (!_ui.value.isLoggedIn || _ui.value.isSessionExpired) return
    if (showBookings) {
      loadMyLibraryBookings()
    } else if (_ui.value.libraryTree.isEmpty()) {
      loadLibraryHome()
    }
  }

  fun loadLibraryHome() {
    if (_ui.value.isLoadingLibrary) return
    viewModelScope.launch {
      _ui.update { it.copy(isLoadingLibrary = true, librarySeatNotice = "") }
      val cfg = libraryRepo.getConfig().getOrNull()
      libraryRepo.getQuickSelect().fold(
        onSuccess = { qs ->
          val chosenDate = _ui.value.selectedLibraryDate?.let { prev ->
            qs.dates.firstOrNull { it.day == prev.day }
          } ?: qs.dates.firstOrNull()
          val prevB = _ui.value.selectedLibraryBuilding
          val chosenB = prevB?.let { p -> qs.tree.firstOrNull { it.id == p.id } } ?: qs.tree.firstOrNull()
          val (chosenF, chosenA) = resolveFloorAndArea(
            building = chosenB,
            preferredFloorId = _ui.value.selectedLibraryFloor?.id,
            preferredAreaId = _ui.value.selectedLibraryArea?.id,
          )
          _ui.update {
            it.copy(
              libraryConfig = cfg ?: it.libraryConfig,
              libraryDates = qs.dates,
              selectedLibraryDate = chosenDate,
              libraryTree = qs.tree,
              selectedLibraryBuilding = chosenB,
              selectedLibraryFloor = chosenF,
              selectedLibraryArea = chosenA,
              librarySeats = emptyList(),
              librarySeatNotice = "",
            )
          }
          if (chosenA != null) {
            loadLibraryAreaDatesAndSeats(chosenA, chosenDate?.day)
          } else {
            _ui.update { it.copy(isLoadingLibrary = false, librarySeatNotice = "暂无开放的阅览区域") }
          }
        },
        onFailure = { e ->
          _ui.update {
            it.copy(
              libraryConfig = cfg ?: it.libraryConfig,
              isLoadingLibrary = false,
              librarySeatNotice = e.message.orEmpty(),
            )
          }
          handleApiFailure(e, "读取图书馆空间列表失败")
        },
      )
    }
  }

  fun selectLibraryDate(date: LibraryDateOption) {
    _ui.update {
      it.copy(
        selectedLibraryDate = date,
        librarySeats = emptyList(),
        librarySeatNotice = "",
        isLoadingLibrary = true,
      )
    }
    viewModelScope.launch {
      loadLibraryTreeForDate(date.day)
    }
  }

  private suspend fun loadLibraryTreeForDate(day: String?) {
    libraryRepo.getQuickSelect(day).fold(
      onSuccess = { qs ->
        val tree = qs.tree
        val prevB = _ui.value.selectedLibraryBuilding
        val chosenB = prevB?.let { p -> tree.firstOrNull { it.id == p.id } } ?: tree.firstOrNull()
        val (chosenF, chosenA) = resolveFloorAndArea(
          building = chosenB,
          preferredFloorId = _ui.value.selectedLibraryFloor?.id,
          preferredAreaId = _ui.value.selectedLibraryArea?.id,
        )
        _ui.update {
          it.copy(
            libraryDates = qs.dates.ifEmpty { it.libraryDates },
            libraryTree = tree,
            selectedLibraryBuilding = chosenB,
            selectedLibraryFloor = chosenF,
            selectedLibraryArea = chosenA,
            libraryAreaDates = emptyList(),
            selectedLibrarySegment = null,
            librarySeats = emptyList(),
            librarySeatNotice = "",
          )
        }
        if (chosenA != null) {
          loadLibraryAreaDatesAndSeats(chosenA, day)
        } else {
          _ui.update { it.copy(isLoadingLibrary = false, librarySeatNotice = "该日期暂无开放区域") }
        }
      },
      onFailure = { e ->
        _ui.update { it.copy(isLoadingLibrary = false, librarySeatNotice = e.message.orEmpty()) }
        notify("读取图书馆空间树失败：${e.message}")
      },
    )
  }

  private fun resolveFloorAndArea(
    building: LibraryAreaNode?,
    preferredFloorId: String? = null,
    preferredAreaId: String? = null,
  ): Pair<LibraryAreaNode?, LibraryAreaNode?> {
    if (building == null) return null to null
    val level2 = building.children
    if (level2.isEmpty()) return null to building
    val hasThirdLevel = level2.any { it.children.isNotEmpty() }
    if (!hasThirdLevel) {
      val area = preferredAreaId?.let { id -> level2.firstOrNull { it.id == id } }
        ?: level2.firstOrNull { it.isValid }
        ?: level2.firstOrNull()
      return null to area
    }
    val floor = preferredFloorId?.let { id -> level2.firstOrNull { it.id == id } }
      ?: level2.firstOrNull { it.isValid && it.children.any { c -> c.isValid } }
      ?: level2.firstOrNull { it.isValid }
      ?: level2.firstOrNull()
    val area = preferredAreaId?.let { id -> floor?.children?.firstOrNull { it.id == id } }
      ?: floor?.children?.firstOrNull { it.isValid }
      ?: floor?.children?.firstOrNull()
    return floor to area
  }

  fun selectLibraryBuilding(building: LibraryAreaNode) {
    val (floor, area) = resolveFloorAndArea(building)
    _ui.update {
      it.copy(
        selectedLibraryBuilding = building,
        selectedLibraryFloor = floor,
        selectedLibraryArea = area,
        librarySeats = emptyList(),
        isLoadingLibrary = area != null,
      )
    }
    if (area != null) {
      viewModelScope.launch {
        loadLibraryAreaDatesAndSeats(area, _ui.value.selectedLibraryDate?.day)
      }
    }
  }

  fun selectLibraryFloor(floor: LibraryAreaNode) {
    val area = floor.children.firstOrNull { it.isValid } ?: floor.children.firstOrNull() ?: floor
    _ui.update {
      it.copy(
        selectedLibraryFloor = floor,
        selectedLibraryArea = area,
        librarySeats = emptyList(),
        isLoadingLibrary = true,
      )
    }
    viewModelScope.launch {
      loadLibraryAreaDatesAndSeats(area, _ui.value.selectedLibraryDate?.day)
    }
  }

  fun selectLibraryArea(area: LibraryAreaNode) {
    _ui.update { it.copy(selectedLibraryArea = area, librarySeats = emptyList(), isLoadingLibrary = true) }
    viewModelScope.launch {
      loadLibraryAreaDatesAndSeats(area, _ui.value.selectedLibraryDate?.day)
    }
  }

  fun selectLibrarySegment(segment: LibraryDateSegment) {
    val area = _ui.value.selectedLibraryArea ?: return
    val day = _ui.value.selectedLibraryDate?.day ?: return
    _ui.update { it.copy(selectedLibrarySegment = segment, librarySeats = emptyList(), isLoadingLibrary = true) }
    viewModelScope.launch {
      loadSeatsForSelection(area, day, segment)
    }
  }

  fun refreshCurrentLibrary() {
    if (_ui.value.showMyLibraryTab) {
      loadMyLibraryBookings()
      return
    }
    val area = _ui.value.selectedLibraryArea
    val day = _ui.value.selectedLibraryDate?.day
    val seg = _ui.value.selectedLibrarySegment
    if (area != null && day != null && seg != null) {
      _ui.update { it.copy(isLoadingLibrary = true) }
      viewModelScope.launch {
        loadSeatsForSelection(area, day, seg)
      }
    } else {
      loadLibraryHome()
    }
  }

  private suspend fun loadLibraryAreaDatesAndSeats(area: LibraryAreaNode, targetDay: String?) {
    libraryRepo.getDates(area.id).fold(
      onSuccess = { areaDates ->
        val matchedDate = areaDates.firstOrNull { it.day == targetDay } ?: areaDates.firstOrNull()
        val chosenSeg = matchedDate?.segments?.firstOrNull { it.id == _ui.value.selectedLibrarySegment?.id }
          ?: matchedDate?.segments?.firstOrNull()
        _ui.update {
          it.copy(
            libraryAreaDates = areaDates,
            selectedLibraryDate = matchedDate ?: it.selectedLibraryDate,
            selectedLibrarySegment = chosenSeg,
            isLoggedIn = true,
          )
        }
        if (matchedDate != null && chosenSeg != null) {
          loadSeatsForSelection(area, matchedDate.day, chosenSeg)
        } else {
          _ui.update {
            it.copy(
              isLoadingLibrary = false,
              librarySeats = emptyList(),
              librarySeatNotice = "该区域当前暂无可约时段（可切换其他区域或次日开放后重试）",
            )
          }
        }
      },
      onFailure = { e ->
        val msg = e.message.orEmpty().ifBlank { "读取区域可约时段失败" }
        _ui.update {
          it.copy(
            isLoadingLibrary = false,
            librarySeats = emptyList(),
            librarySeatNotice = "获取座位明细失败：$msg",
          )
        }
        notify("读取区域可约时段失败：$msg")
      },
    )
  }

  private suspend fun loadSeatsForSelection(area: LibraryAreaNode, day: String, segment: LibraryDateSegment) {
    libraryRepo.getSeats(area.id, day, segment).fold(
      onSuccess = { seats ->
        _ui.update {
          it.copy(
            librarySeats = seats,
            librarySeatNotice = "",
            isLoadingLibrary = false,
            isLoggedIn = true,
          )
        }
      },
      onFailure = { e ->
        val msg = e.message.orEmpty().ifBlank { "读取座位状态失败" }
        _ui.update {
          it.copy(
            isLoadingLibrary = false,
            librarySeatNotice = "读取座位状态失败：$msg",
          )
        }
        notify("读取座位状态失败：$msg")
      },
    )
  }

  fun toggleLibraryFreeOnly(freeOnly: Boolean) {
    _ui.update { it.copy(libraryFreeOnly = freeOnly) }
  }

  fun openLibrarySeatDryRun(seat: LibrarySeatItem) {
    val area = _ui.value.selectedLibraryArea ?: return
    val date = _ui.value.selectedLibraryDate ?: return
    val seg = _ui.value.selectedLibrarySegment ?: return
    val preview = libraryRepo.buildSeatBookingDryRun(
      buildingName = _ui.value.selectedLibraryBuilding?.name.orEmpty(),
      floorName = _ui.value.selectedLibraryFloor?.name.orEmpty(),
      area = area,
      date = date,
      segment = seg,
      seat = seat,
    )
    _ui.update { it.copy(libraryPreview = preview) }
  }

  fun confirmAndSubmitLibrarySeat() {
    if (_ui.value.isSubmittingLibraryOrder) return
    val preview = _ui.value.libraryPreview ?: return
    if (preview.seatId.isBlank() || preview.segmentId.isBlank()) {
      notify("缺少座位或时段参数，请重新选择")
      return
    }
    viewModelScope.launch {
      _ui.update { it.copy(isSubmittingLibraryOrder = true) }
      libraryRepo.submitSeatBooking(preview.seatId, preview.segmentId).fold(
        onSuccess = { msg ->
          _ui.update { it.copy(isSubmittingLibraryOrder = false, libraryPreview = null) }
          notify(msg)
          loadMyLibraryBookings()
          refreshCurrentLibrary()
        },
        onFailure = { e ->
          _ui.update { it.copy(isSubmittingLibraryOrder = false) }
          notify("座位预约失败：${e.message}")
        },
      )
    }
  }

  fun cancelLibraryBooking(booking: LibrarySeatBooking, onSuccessDismiss: () -> Unit) {
    if (_ui.value.isCancelingLibraryOrder) return
    viewModelScope.launch {
      _ui.update { it.copy(isCancelingLibraryOrder = true) }
      libraryRepo.cancelSeatBooking(booking.id).fold(
        onSuccess = { msg ->
          _ui.update { it.copy(isCancelingLibraryOrder = false) }
          onSuccessDismiss()
          notify(msg)
          loadMyLibraryBookings()
          if (
            !_ui.value.showMyLibraryTab &&
            _ui.value.selectedLibraryArea != null &&
            _ui.value.selectedLibraryDate != null &&
            _ui.value.selectedLibrarySegment != null
          ) {
            refreshCurrentLibrary()
          }
        },
        onFailure = { e ->
          _ui.update { it.copy(isCancelingLibraryOrder = false) }
          notify("取消座位失败：${e.message}")
        },
      )
    }
  }

  fun dismissLibraryPreview() {
    _ui.update { it.copy(libraryPreview = null) }
  }

  fun loadMyLibraryBookings() {
    viewModelScope.launch {
      _ui.update { it.copy(isLoadingLibraryOrders = true) }
      libraryRepo.getMySeatBookings().fold(
        onSuccess = { list ->
          _ui.update { it.copy(myLibraryBookings = list, isLoadingLibraryOrders = false, isLoggedIn = true, isSessionExpired = false) }
        },
        onFailure = { e ->
          _ui.update { it.copy(isLoadingLibraryOrders = false) }
          handleApiFailure(e, "读取我的座位预约失败")
        },
      )
    }
  }

  // ==================== 云更新（Cloudflare R2 优先 + GitHub Releases API 兜底） ====================

  fun saveUpdateSettings(source: String, mirrorPrefix: String) {
    val trimmedSource = source.trim()
    if (trimmedSource.isNotEmpty()) {
      val valid = runCatching { edu.zjnu.campus.data.UpdateRepository.resolveManifestUrl(trimmedSource) }.isSuccess
      if (!valid) {
        notify("更新源格式无效，请填 owner/repo 或 https:// 开头的 JSON 地址")
        return
      }
    }
    updateRepo.setUpdateSource(trimmedSource)
    updateRepo.setMirrorPrefix(mirrorPrefix)
    _ui.update {
      it.copy(
        updateSource = updateRepo.getUpdateSource(),
        updateMirrorPrefix = updateRepo.getMirrorPrefix(),
      )
    }
    notify("已保存云更新源设置")
  }

  fun toggleAutoCheckUpdate(enabled: Boolean) {
    updateRepo.setAutoCheckEnabled(enabled)
    _ui.update { it.copy(autoCheckUpdate = enabled) }
    notify(if (enabled) "已开启启动时自动检查更新" else "已关闭启动时自动检查更新")
  }

  fun checkForUpdate(silent: Boolean = false) {
    val nowMs = android.os.SystemClock.elapsedRealtime()
    if (!silent) {
      if (nowMs - lastManualCheckClickMs < 600L) return
      lastManualCheckClickMs = nowMs
    }
    if (_ui.value.availableUpdate != null) return
    if (updateCheckJob?.isActive == true || _ui.value.isCheckingUpdate) return

    // 同步置位 checking，彻底避免首帧并发点击或启动静默检查与手动检查竞态双弹
    _ui.update { it.copy(isCheckingUpdate = true) }
    updateCheckJob = viewModelScope.launch {
      try {
        updateRepo.checkForUpdate().fold(
          onSuccess = { result ->
            if (result.hasUpdate) {
              val versionKey = result.latest.versionName.ifBlank { result.latest.versionCode.toString() }
              val skipSilentRepeat = silent && lastAutoPromptedVersion == versionKey
              if (!skipSilentRepeat) {
                if (silent) {
                  lastAutoPromptedVersion = versionKey
                }
                _ui.update { cur ->
                  if (cur.availableUpdate != null) {
                    cur.copy(isCheckingUpdate = false)
                  } else {
                    cur.copy(
                      isCheckingUpdate = false,
                      availableUpdate = result,
                      updateDownloadState = UpdateDownloadState.Idle,
                    )
                  }
                }
              } else {
                _ui.update { it.copy(isCheckingUpdate = false) }
              }
            } else {
              _ui.update { it.copy(isCheckingUpdate = false) }
              if (!silent) {
                notify("当前已是最新版本 v${result.currentVersionName}")
              }
            }
          },
          onFailure = { e ->
            _ui.update { it.copy(isCheckingUpdate = false) }
            if (!silent) {
              notify(e.message ?: "检查更新失败")
            }
          },
        )
      } finally {
        _ui.update { if (it.isCheckingUpdate) it.copy(isCheckingUpdate = false) else it }
      }
    }
  }

  fun consumeAutoLaunchInstaller(versionKey: String): Boolean {
    if (autoLaunchedInstallerVersion == versionKey) return false
    autoLaunchedInstallerVersion = versionKey
    return true
  }

  fun startDownloadUpdate() {
    val target = _ui.value.availableUpdate ?: return
    autoLaunchedInstallerVersion = null
    updateDownloadJob?.cancel()
    updateDownloadJob = viewModelScope.launch {
      _ui.update {
        it.copy(
          updateDownloadState = UpdateDownloadState.Downloading(
            downloadedBytes = 0L,
            totalBytes = target.latest.sizeBytes,
            viaMirror = target.resolvedApkUrl.startsWith("https://dl.orlando1337.xyz/"),
            sourceLabel = if (target.resolvedApkUrl.startsWith("https://dl.orlando1337.xyz/")) "R2 镜像" else "GitHub 直连",
          ),
        )
      }
      updateRepo.downloadAndVerifyApk(
        result = target,
        onProgress = { dl, total, viaMirror, sourceLabel ->
          _ui.update {
            it.copy(updateDownloadState = UpdateDownloadState.Downloading(dl, total, viaMirror, sourceLabel))
          }
        },
        onVerifying = {
          _ui.update { it.copy(updateDownloadState = UpdateDownloadState.Verifying) }
        },
      ).fold(
        onSuccess = { apkFile ->
          _ui.update {
            it.copy(
              updateDownloadState = UpdateDownloadState.ReadyToInstall(
                apkPath = apkFile.absolutePath,
                versionName = target.latest.versionName,
              ),
            )
          }
        },
        onFailure = { e ->
          if (e is kotlinx.coroutines.CancellationException) {
            _ui.update { it.copy(updateDownloadState = UpdateDownloadState.Idle) }
          } else {
            _ui.update {
              it.copy(updateDownloadState = UpdateDownloadState.Failed(e.message ?: "下载更新失败"))
            }
          }
        },
      )
    }
  }

  fun cancelDownloadUpdate() {
    updateDownloadJob?.cancel()
    updateDownloadJob = null
    _ui.update { it.copy(updateDownloadState = UpdateDownloadState.Idle) }
  }

  fun dismissUpdateDialog() {
    updateDownloadJob?.cancel()
    updateDownloadJob = null
    autoLaunchedInstallerVersion = null
    _ui.update {
      it.copy(availableUpdate = null, updateDownloadState = UpdateDownloadState.Idle)
    }
  }

  fun canInstallPackages(): Boolean = updateRepo.canInstallPackages()

  fun createUnknownSourcesIntent(): Intent = updateRepo.createUnknownSourcesPermissionIntent()

  fun createInstallApkIntent(apkPath: String): Intent = updateRepo.createInstallApkIntent(File(apkPath))
}

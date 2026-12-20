package edu.zjnu.campus.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ==================== 认证与二验模型 ====================

data class MfaMethod(
  val type: String,
  val label: String,
  val authCodeTypeName: String?,
)

data class MfaChallenge(
  val reAuthUrl: String,
  val currentType: String,
  val isMultifactor: String,
  val isSleepAccount: String,
  val service: String,
  val reAuthUserId: String,
  val methods: List<MfaMethod>,
)

sealed interface LoginOutcome {
  data object LoggedIn : LoginOutcome
  data class MfaRequired(val challenge: MfaChallenge) : LoginOutcome
  data class CaptchaRequired(val message: String) : LoginOutcome
  data class Failed(val message: String) : LoginOutcome
}

enum class SessionCheckState {
  VALID,
  EXPIRED,
  NETWORK_ERROR,
}

// ==================== 课表模型 ====================

@Serializable
data class BellPeriod(
  val index: Int,
  val startTime: String,
  val endTime: String,
  val section: String,
)

@Serializable
data class CourseItem(
  val id: String,
  val name: String,
  val location: String,
  val teacher: String,
  val dayOfWeek: Int, // 1=周一 .. 7=周日
  val startPeriod: Int,
  val endPeriod: Int,
  val weeksText: String,
  val weeks: List<Int>,
  val campus: String = "",
  val credits: String = "",
  val category: String = "",
  val className: String = "",
)

@Serializable
data class SemesterOption(
  val xnm: String,
  val xqm: String,
  val label: String,
)

@Serializable
data class ScheduleSnapshot(
  val xnm: String,
  val xqm: String,
  val semesterLabel: String,
  val termStartDate: String, // YYYY-MM-DD (第1周周一)
  val lastSyncedEpochMs: Long,
  val bellSchedule: List<BellPeriod>,
  val courses: List<CourseItem>,
)

// ==================== 考试安排模型 ====================

@Serializable
data class ExamItem(
  val id: String,
  val courseCode: String = "",
  val courseName: String,
  val examTimeRaw: String = "",
  val examDate: String = "", // YYYY-MM-DD
  val startTime: String = "", // HH:mm
  val endTime: String = "", // HH:mm
  val location: String = "",
  val campus: String = "",
  val seatNumber: String = "",
  val examName: String = "",
  val examMode: String = "",
  val examNature: String = "",
  val teacher: String = "",
  val credits: String = "",
  val className: String = "",
  val note: String = "",
)

@Serializable
data class ExamSnapshot(
  val xnm: String,
  val xqm: String,
  val semesterLabel: String,
  val lastSyncedEpochMs: Long,
  val items: List<ExamItem>,
)

// ==================== 成绩与绩点模型 ====================

@Serializable
data class GradeItem(
  val id: String,
  val courseCode: String = "",
  val courseName: String,
  val xnm: String,
  val xqm: String,
  val semesterLabel: String,
  val scoreText: String,
  val numericScore: Double? = null,
  val gpa: Double? = null,
  val credits: Double = 0.0,
  val creditGpa: Double? = null,
  val courseNature: String = "",
  val courseCategory: String = "",
  val examNature: String = "",
  val teacher: String = "",
  val department: String = "",
  val jxbId: String = "",
  val className: String = "",
  val isDegreeCourse: Boolean = false,
  val isInvalid: Boolean = false,
  val remark: String = "",
  val isOverridden: Boolean = false,
  val coveredOriginalScore: String = "",
)

@Serializable
data class GradeSubItem(
  val name: String,
  val ratio: String = "",
  val score: String = "",
)

@Serializable
data class GradeSnapshot(
  val lastSyncedEpochMs: Long,
  val items: List<GradeItem>,
)

enum class GradeCourseFilter(val label: String) {
  ALL("全部"),
  REQUIRED("必修"),
  ELECTIVE("选修"),
}

data class GradeSummary(
  val weightedGpa: Double?,
  val weightedAvgScore: Double?,
  val earnedCredits: Double,
  val gpaCredits: Double,
  val courseCount: Int,
  val passedCount: Int,
  val excellentCount: Int,
  val goodCount: Int,
  val failedCount: Int,
)

// ==================== 体育场馆模型 ====================

data class VenueInfo(
  val id: Int,
  val name: String,
  val venueId: Int = 236,
)

data class VenueDate(
  val date: String,
  val week: String,
  val shortLabel: String,
)

data class FreeCourtCell(
  val seatNumber: String,
  val fieldId: String,
  val priceId: Int,
  val timeId: Int,
  val mealId: Int,
  val timePrice: String,
  val fieldType: String,
  val leftNum: Int,
)

data class TimeSlotAvailability(
  val timeRange: String,
  val startTime: String,
  val endTime: String,
  val freeCourts: List<FreeCourtCell>,
)

data class VenueDaySchedule(
  val venue: VenueInfo,
  val date: VenueDate,
  val totalFields: Int,
  val maxCourts: Int,
  val maxSlotsPerCourt: Int,
  val payListKeys: List<String>,
  val slots: List<TimeSlotAvailability>,
  val errorMessage: String? = null,
)

data class SelectedBookingCell(
  val venue: VenueInfo,
  val date: String,
  val timeRange: String,
  val cell: FreeCourtCell,
)

data class OrderPreview(
  val url: String,
  val jsonBody: String,
  val totalPrice: String,
  val warnings: List<String>,
)

data class MyBookingRecord(
  val id: String = "",
  val orderItemId: String = "",
  val title: String,
  val venueName: String = "",
  val courtField: String = "",
  val date: String = "",
  val timeText: String = "",
  val statusText: String = "",
  val orderStatus: Int = -1,
  val orderType: Int = 3,
  val courtNo: String = "",
  val canCancel: Boolean = false,
)

// ==================== 图书馆空间预约模型（人工确认单笔预约与取消） ====================

data class LibraryConfigInfo(
  val title: String = "图书馆空间预约",
  val startTime: String = "",
  val endTime: String = "",
  val closeTime: String = "",
  val newOpenTime: String = "",
  val cancelLimitMin: Int = -60,
  val casUrl: String = "",
)

data class LibraryDateSegment(
  val id: String,
  val start: String,
  val end: String,
) {
  val label: String get() = if (start.isNotBlank() && end.isNotBlank()) "$start–$end" else id
}

data class LibraryDateOption(
  val day: String,
  val shortLabel: String,
  val tipLabel: String,
  val segments: List<LibraryDateSegment> = emptyList(),
)

data class LibraryAreaNode(
  val id: String,
  val name: String,
  val fullPathName: String = "",
  val isValid: Boolean = true,
  val freeCount: Int? = null,
  val totalCount: Int? = null,
  val statusCode: Int? = null, // 0=暂停预约 1=空余 2=约满
  val children: List<LibraryAreaNode> = emptyList(),
)

data class LibrarySeatItem(
  val id: String,
  val name: String,
  val status: Int, // 1=空闲 7=暂离 2/10/11=已预约 6/8/9=使用中 3/4/5=关闭
  val statusLabel: String,
  val inLabel: Boolean = true,
) {
  val isFree: Boolean get() = status == 1 && inLabel
}

data class LibrarySeatBooking(
  val id: String,
  val spaceName: String,
  val seatName: String,
  val day: String,
  val startTime: String,
  val endTime: String,
  val statusCode: String,
  val statusName: String,
  val canCancelPreview: Boolean,
)

data class LibraryDryRunPreview(
  val title: String,
  val actionLabel: String,
  val endpointUrl: String,
  val summaryRows: List<Pair<String, String>>,
  val plainJsonBody: String,
  val encryptedJsonBody: String?,
  val noteText: String,
  val seatId: String = "",
  val segmentId: String = "",
)

// ==================== 云更新模型 ====================

@Serializable
data class R2LatestManifest(
  val tag: String = "",
  val version: String = "",
  val name: String = "",
  @SerialName("apk_name") val apkName: String = "",
  val url: String = "",
  @SerialName("latest_url") val latestUrl: String = "",
  val sha256: String = "",
  @SerialName("size_bytes") val sizeBytes: Long = 0L,
  val notes: String = "",
  @SerialName("published_at") val publishedAt: String = "",
)

@Serializable
data class GitHubReleaseApiResponse(
  @SerialName("tag_name") val tagName: String = "",
  val name: String = "",
  val body: String = "",
  @SerialName("published_at") val publishedAt: String = "",
  val assets: List<GitHubReleaseAsset> = emptyList(),
)

@Serializable
data class GitHubReleaseAsset(
  val name: String = "",
  @SerialName("browser_download_url") val browserDownloadUrl: String = "",
  val size: Long = 0L,
  val digest: String = "",
)

@Serializable
data class CloudReleaseInfo(
  val versionCode: Int = 0,
  val versionName: String,
  val apkUrl: String,
  val sha256: String = "",
  val sizeBytes: Long = 0L,
  val releaseNotes: String = "",
  val publishedAt: String = "",
  val forceUpdate: Boolean = false,
)

data class UpdateCheckResult(
  val currentVersionCode: Int,
  val currentVersionName: String,
  val latest: CloudReleaseInfo,
  val hasUpdate: Boolean,
  val resolvedApkUrl: String,
  val manifestSourceLabel: String,
  val displayName: String = latest.versionName,
  val fallbackApkUrl: String = "",
)

sealed interface UpdateDownloadState {
  data object Idle : UpdateDownloadState
  data class Downloading(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val viaMirror: Boolean,
    val sourceLabel: String = "",
  ) : UpdateDownloadState
  data object Verifying : UpdateDownloadState
  data class ReadyToInstall(val apkPath: String, val versionName: String) : UpdateDownloadState
  data class Failed(val message: String) : UpdateDownloadState
}

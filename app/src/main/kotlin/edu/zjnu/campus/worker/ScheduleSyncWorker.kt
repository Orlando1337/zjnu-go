package edu.zjnu.campus.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import edu.zjnu.campus.core.AppContainer
import java.util.concurrent.TimeUnit

/**
 * 后台只读自动同步课表 Worker：
 * 利用已保存的 WebVPN 可信会话定期从正方教务拉取最新课表并更新本地缓存。
 */
class ScheduleSyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val container = AppContainer.get(applicationContext)
    if (!container.scheduleRepository.isAutoSyncEnabled()) {
      return Result.success()
    }
    if (!container.cookieJar.hasAnyCookies()) {
      return Result.success()
    }
    val res = container.scheduleRepository.syncSchedule()
    return if (res.isSuccess) Result.success() else Result.retry()
  }

  companion object {
    private const val UNIQUE_WORK_NAME = "zjnu_schedule_auto_sync"

    fun schedulePeriodic(context: Context, intervalHours: Long = 12L) {
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
      val request = PeriodicWorkRequestBuilder<ScheduleSyncWorker>(intervalHours, TimeUnit.HOURS)
        .setConstraints(constraints)
        .build()
      WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        UNIQUE_WORK_NAME,
        ExistingPeriodicWorkPolicy.UPDATE,
        request,
      )
    }

    fun cancel(context: Context) {
      WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
  }
}

package edu.zjnu.campus.core

import android.content.Context
import edu.zjnu.campus.data.AuthRepository
import edu.zjnu.campus.data.ExamRepository
import edu.zjnu.campus.data.GradeRepository
import edu.zjnu.campus.data.LibraryRepository
import edu.zjnu.campus.data.ScheduleRepository
import edu.zjnu.campus.data.TycgRepository
import edu.zjnu.campus.data.UpdateRepository

class AppContainer private constructor(context: Context) {
  private val appContext = context.applicationContext
  val cookieJar: PersistentCookieJar = PersistentCookieJar.create(appContext)
  val httpClient = CampusHttp.buildClient(cookieJar)
  val authRepository = AuthRepository(httpClient, cookieJar)
  val scheduleRepository = ScheduleRepository(appContext, httpClient)
  val examRepository = ExamRepository(appContext, httpClient)
  val gradeRepository = GradeRepository(appContext, httpClient)
  val tycgRepository = TycgRepository(httpClient)
  val libraryRepository = LibraryRepository(httpClient)
  val updateRepository = UpdateRepository(appContext)

  companion object {
    @Volatile
    private var instance: AppContainer? = null

    fun get(context: Context): AppContainer =
      instance ?: synchronized(this) {
        instance ?: AppContainer(context).also { instance = it }
      }
  }
}

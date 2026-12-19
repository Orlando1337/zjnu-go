package edu.zjnu.campus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import edu.zjnu.campus.ui.CampusApp
import edu.zjnu.campus.ui.CampusViewModel
import edu.zjnu.campus.ui.theme.ZJNUCampusTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val vm: CampusViewModel = viewModel()
      val ui by vm.ui.collectAsStateWithLifecycle()
      ZJNUCampusTheme(themeMode = ui.themeMode) {
        CampusApp(vm = vm)
      }
    }
  }
}

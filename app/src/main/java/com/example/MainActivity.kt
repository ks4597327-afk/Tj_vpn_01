package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.authentication.AuthViewModel
import com.example.authentication.FirebaseAuthRepository
import com.example.data.UiPreferencesRepository
import com.example.data.firestore.FirestoreVpnRepository
import com.example.navigation.TjVpnAppShell
import com.example.ui.theme.TjVpnTheme
import com.example.ui.viewmodel.TjVpnMainViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val prefsRepo = remember(applicationContext) { UiPreferencesRepository(applicationContext) }
      val firestoreRepo =
        remember(applicationContext) { FirestoreVpnRepository(applicationContext) }
      val authRepo =
        remember(applicationContext, firestoreRepo) {
          FirebaseAuthRepository(applicationContext, firestoreRepo = firestoreRepo)
        }

      val authViewModel: AuthViewModel =
        viewModel(
          factory =
            object : ViewModelProvider.Factory {
              @Suppress("UNCHECKED_CAST")
              override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AuthViewModel(repository = authRepo) as T
              }
            }
        )

      val mainViewModel: TjVpnMainViewModel =
        viewModel(
          factory =
            object : ViewModelProvider.Factory {
              @Suppress("UNCHECKED_CAST")
              override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TjVpnMainViewModel(
                  firestoreRepo = firestoreRepo,
                  currentUserId = authRepo.currentSession.value?.uid,
                ) as T
              }
            }
        )

      LaunchedEffect(authViewModel) {
        authViewModel.attemptSilentAutoSignIn(this@MainActivity)
      }

      val isDarkTheme by prefsRepo.isDarkThemeFlow.collectAsStateWithLifecycle(initialValue = true)
      val notificationsEnabled by
        prefsRepo.notificationsEnabledFlow.collectAsStateWithLifecycle(initialValue = true)
      val scope = rememberCoroutineScope()

      TjVpnTheme(darkTheme = isDarkTheme) {
        TjVpnAppShell(
          isDarkTheme = isDarkTheme,
          onToggleTheme = { enabled -> scope.launch { prefsRepo.setDarkTheme(enabled) } },
          notificationsEnabled = notificationsEnabled,
          onToggleNotifications = { enabled ->
            scope.launch { prefsRepo.setNotificationsEnabled(enabled) }
          },
          authViewModel = authViewModel,
          mainViewModel = mainViewModel,
        )
      }
    }
  }
}

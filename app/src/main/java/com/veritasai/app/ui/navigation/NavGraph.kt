package com.veritasai.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.veritasai.app.ui.auth.AuthViewModel
import com.veritasai.app.ui.auth.ForgotPasswordScreen
import com.veritasai.app.ui.auth.LoginScreen
import com.veritasai.app.ui.auth.SignupScreen
import com.veritasai.app.ui.history.HistoryScreen
import com.veritasai.app.ui.history.HistoryViewModel
import com.veritasai.app.ui.home.HomeScreen
import com.veritasai.app.ui.onboarding.OnboardingScreen
import com.veritasai.app.ui.scan.image.ImageScanScreen
import com.veritasai.app.ui.scan.image.ImageScanViewModel
import com.veritasai.app.ui.scan.media.MediaScanScreen
import com.veritasai.app.ui.scan.media.MediaScanViewModel
import com.veritasai.app.ui.scan.sms.SmsScanScreen
import com.veritasai.app.ui.scan.sms.SmsScanViewModel
import com.veritasai.app.ui.scan.text.TextScanScreen
import com.veritasai.app.ui.scan.text.TextScanViewModel
import com.veritasai.app.ui.settings.SettingsScreen

/**
 * Navigation routes for the app.
 */
object Routes {
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val SIGNUP = "signup"
    const val FORGOT_PASSWORD = "forgot_password"
    const val HOME = "home"
    const val TEXT_SCAN = "text_scan"
    const val IMAGE_SCAN = "image_scan"
    const val MEDIA_SCAN = "media_scan"
    const val SMS_SCAN = "sms_scan"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
}

/**
 * Main navigation graph for the entire app.
 * Handles auth flow, onboarding, and all feature screens.
 */
@Composable
fun NavGraph() {
    val navController = rememberNavController()
    val authViewModel: AuthViewModel = viewModel()

    NavHost(
        navController = navController,
        startDestination = Routes.ONBOARDING
    ) {
        // ── Onboarding ───────────────────────────────────────────
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onGetStarted = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }

        // ── Authentication ───────────────────────────────────────
        composable(Routes.LOGIN) {
            LoginScreen(
                authViewModel = authViewModel,
                onNavigateToSignup = { navController.navigate(Routes.SIGNUP) },
                onNavigateToForgotPassword = { navController.navigate(Routes.FORGOT_PASSWORD) },
                onLoginSuccess = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                }
            )
        }

        composable(Routes.SIGNUP) {
            SignupScreen(
                authViewModel = authViewModel,
                onNavigateToLogin = { navController.popBackStack() },
                onSignupSuccess = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(Routes.SIGNUP) { inclusive = true }
                    }
                }
            )
        }

        composable(Routes.FORGOT_PASSWORD) {
            ForgotPasswordScreen(
                authViewModel = authViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // ── Home ─────────────────────────────────────────────────
        composable(Routes.HOME) {
            val homeViewModel: com.veritasai.app.ui.home.HomeViewModel = viewModel()
            HomeScreen(
                viewModel = homeViewModel,
                onNavigateToScan = { route -> navController.navigate(route) },
                onNavigateToHistory = { navController.navigate(Routes.HISTORY) }
            )
        }

        // ── Scan Screens ─────────────────────────────────────────
        composable(Routes.TEXT_SCAN) {
            val textScanViewModel: TextScanViewModel = viewModel()
            TextScanScreen(
                viewModel = textScanViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Routes.IMAGE_SCAN) {
            val imageScanViewModel: ImageScanViewModel = viewModel()
            ImageScanScreen(
                viewModel = imageScanViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Routes.MEDIA_SCAN) {
            val mediaScanViewModel: MediaScanViewModel = viewModel()
            MediaScanScreen(
                viewModel = mediaScanViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Routes.SMS_SCAN) {
            val smsScanViewModel: SmsScanViewModel = viewModel()
            SmsScanScreen(
                viewModel = smsScanViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // ── History ──────────────────────────────────────────────
        composable(Routes.HISTORY) {
            val historyViewModel: HistoryViewModel = viewModel()
            HistoryScreen(
                viewModel = historyViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // ── Settings ─────────────────────────────────────────────
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                onSignOut = {
                    authViewModel.signOut()
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
    }
}

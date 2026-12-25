package com.audiobook.player.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.audiobook.player.di.AppContainer
import com.audiobook.player.ui.library.LibraryScreen
import com.audiobook.player.ui.library.LibraryViewModel
import com.audiobook.player.ui.player.PlayerScreen
import com.audiobook.player.ui.player.PlayerViewModel
import com.audiobook.player.ui.settings.SettingsScreen
import com.audiobook.player.ui.settings.SettingsViewModel
import kotlinx.coroutines.flow.Flow

sealed interface AppRoute {
    val route: String

    data object Library : AppRoute {
        override val route: String = "library"
    }

    data object Player : AppRoute {
        const val ARG_BOOK_ID = "bookId"
        override val route: String = "player?$ARG_BOOK_ID={$ARG_BOOK_ID}"

        fun createRoute(bookId: String? = null): String = if (bookId.isNullOrBlank()) {
            "player"
        } else {
            "player?$ARG_BOOK_ID=${Uri.encode(bookId)}"
        }
    }

    data object Settings : AppRoute {
        override val route: String = "settings"
    }
}

sealed interface SafPickerResult {
    val permissionWarning: Boolean

    data class AddFile(
        val uri: Uri,
        override val permissionWarning: Boolean = false,
    ) : SafPickerResult

    data class AddFolder(
        val uri: Uri,
        override val permissionWarning: Boolean = false,
    ) : SafPickerResult

    data class RebindFile(
        val bookId: String,
        val uri: Uri,
        override val permissionWarning: Boolean = false,
    ) : SafPickerResult

    data class RebindFolder(
        val bookId: String,
        val uri: Uri,
        override val permissionWarning: Boolean = false,
    ) : SafPickerResult
}

@Composable
fun AppNavGraph(
    container: AppContainer,
    safResults: Flow<SafPickerResult>,
    onPickFile: () -> Unit,
    onPickFolder: () -> Unit,
    onRebindFile: (String) -> Unit,
    onRebindFolder: (String) -> Unit,
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = AppRoute.Library.route,
    ) {
        composable(route = AppRoute.Library.route) {
            val viewModel: LibraryViewModel = viewModel(
                factory = container.createLibraryViewModelFactory(),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(safResults, viewModel) {
                safResults.collect { result ->
                    viewModel.handleSafResult(result)
                }
            }

            LibraryScreen(
                uiState = uiState,
                events = viewModel.events,
                onSearchQueryChange = viewModel::onSearchQueryChange,
                onToggleSearch = viewModel::onToggleSearch,
                onFilterSelect = viewModel::onFilterSelect,
                onBookClick = { bookId ->
                    navController.navigate(AppRoute.Player.createRoute(bookId)) {
                        launchSingleTop = true
                    }
                },
                onMiniPlayerClick = {
                    navController.navigate(AppRoute.Player.createRoute()) {
                        launchSingleTop = true
                    }
                },
                onMiniPlayerPlayPause = viewModel::onToggleMiniPlayerPlayPause,
                onOpenSettings = {
                    navController.navigate(AppRoute.Settings.route) {
                        launchSingleTop = true
                    }
                },
                onShowAddDialog = viewModel::onShowAddDialog,
                onDismissDialog = viewModel::onDismissDialog,
                onAddFileClick = {
                    viewModel.onDismissDialog()
                    onPickFile()
                },
                onAddFolderClick = {
                    viewModel.onDismissDialog()
                    onPickFolder()
                },
                onRequestRescan = viewModel::onRequestRescan,
                onConfirmRescan = viewModel::onConfirmRescan,
                onRequestDelete = viewModel::onRequestDelete,
                onConfirmDelete = viewModel::onConfirmDelete,
                onUnavailableBookClick = viewModel::onUnavailableBookClick,
                onRebindFile = { bookId ->
                    viewModel.onDismissDialog()
                    onRebindFile(bookId)
                },
                onRebindFolder = { bookId ->
                    viewModel.onDismissDialog()
                    onRebindFolder(bookId)
                },
                onCancelScan = viewModel::onCancelScan,
                onRefreshAccessibility = viewModel::refreshAccessibility,
            )
        }

        composable(
            route = AppRoute.Player.route,
            arguments = listOf(
                navArgument(AppRoute.Player.ARG_BOOK_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString(AppRoute.Player.ARG_BOOK_ID)
            val viewModel: PlayerViewModel = viewModel(
                factory = container.createPlayerViewModelFactory(),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(bookId, viewModel) {
                viewModel.ensureBookLoaded(bookId)
            }

            PlayerScreen(
                uiState = uiState,
                events = viewModel.events,
                onNavigateBack = { navController.popBackStack() },
                onPlayPause = viewModel::onTogglePlayPause,
                onPreviousChapter = viewModel::onPreviousChapter,
                onNextChapter = viewModel::onNextChapter,
                onRewind = viewModel::onRewind,
                onForward = viewModel::onForward,
                onSeekToChapterPosition = viewModel::onSeekToChapterPosition,
                onOpenSheet = viewModel::onOpenSheet,
                onDismissSheet = viewModel::onDismissSheet,
                onSelectChapter = viewModel::onSelectChapter,
                onSpeedChange = viewModel::onSpeedChange,
                onSelectSleepTimer = viewModel::onSelectSleepTimer,
                onAddBookmark = viewModel::onAddBookmark,
                onSelectBookmark = viewModel::onSelectBookmark,
                onDeleteBookmark = viewModel::onDeleteBookmark,
                onDismissError = viewModel::onDismissError,
            )
        }

        composable(route = AppRoute.Settings.route) {
            val viewModel: SettingsViewModel = viewModel(
                factory = container.createSettingsViewModelFactory(),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            SettingsScreen(
                uiState = uiState,
                onNavigateBack = { navController.popBackStack() },
                onDefaultSpeedChange = viewModel::onDefaultSpeedChange,
                onRewindStepChange = viewModel::onRewindStepChange,
                onForwardStepChange = viewModel::onForwardStepChange,
                onSmartRewindEnabledChange = viewModel::onSmartRewindEnabledChange,
                onSmartRewindThresholdChange = viewModel::onSmartRewindThresholdChange,
                onSmartRewindAmountChange = viewModel::onSmartRewindAmountChange,
                onThemeModeChange = viewModel::onThemeModeChange,
            )
        }
    }
}

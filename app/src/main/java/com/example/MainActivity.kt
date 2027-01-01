package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.service.PlaybackService
import com.example.ui.MainViewModel
import com.example.ui.components.ImportProgressDialog
import com.example.ui.components.NightDivider
import com.example.ui.components.NightMessageBanner
import com.example.ui.screens.BookshelfScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TocScreen
import com.example.ui.theme.MoonYellow
import com.example.ui.theme.MoonYellowContainer
import com.example.ui.theme.NightBackground
import com.example.ui.theme.NightSurface
import com.example.ui.theme.NightAudiobookTheme
import com.example.ui.theme.WarmTextPrimary
import com.example.ui.theme.WarmTextSecondary

object AppRoutes {
    const val ROUTE_BOOKSHELF = "bookshelf"
    const val ROUTE_READER = "reader"
    const val ROUTE_TOC = "toc"
    const val ROUTE_SETTINGS = "settings"
}

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
    val testTag: String
)

private val NAV_TABS = listOf(
    NavTab(AppRoutes.ROUTE_BOOKSHELF, R.string.nav_bookshelf, Icons.Rounded.AutoStories, "nav_bookshelf"),
    NavTab(AppRoutes.ROUTE_READER, R.string.nav_reader, Icons.Rounded.Headphones, "nav_reader"),
    NavTab(AppRoutes.ROUTE_TOC, R.string.nav_toc, Icons.AutoMirrored.Rounded.FormatListBulleted, "nav_toc"),
    NavTab(AppRoutes.ROUTE_SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {

    private var openReaderSignal by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 全程固定深色系统栏，避免白底刺眼
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (intent?.getBooleanExtra(PlaybackService.EXTRA_OPEN_READER, false) == true) {
            openReaderSignal++
        }
        setContent {
            NightAudiobookTheme {
                NightAudiobookRoot(openReaderSignal = openReaderSignal)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(PlaybackService.EXTRA_OPEN_READER, false)) {
            openReaderSignal++
        }
    }
}

@Composable
fun NightAudiobookRoot(
    openReaderSignal: Int,
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.ROUTE_BOOKSHELF

    val books by viewModel.books.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val chapters by viewModel.activeChapters.collectAsStateWithLifecycle()
    val bookmarks by viewModel.activeBookmarks.collectAsStateWithLifecycle()
    val rules by viewModel.pronunciationRules.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val messageBanner by viewModel.messageBanner.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()

    // 系统通知权限（Android 13+），仅用于前台播放通知栏控制
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* 用户无论授权与否均正常继续使用应用 */ }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // 系统文件选择器多选导入 TXT / EPUB（零存储权限）
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importBooks(uris)
        }
    }

    // 本地备份导出
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackupToUri(uri)
    }

    // 本地备份恢复
    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackupFromUri(uri)
    }

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(openReaderSignal) {
        if (openReaderSignal > 0) {
            navigateTab(AppRoutes.ROUTE_READER)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(NightBackground),
        containerColor = NightBackground,
        contentColor = WarmTextPrimary,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            Column {
                NightDivider()
                NavigationBar(
                    containerColor = NightSurface,
                    tonalElevation = 0.dp
                ) {
                    NAV_TABS.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            modifier = Modifier.testTag(tab.testTag),
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MoonYellow,
                                selectedTextColor = MoonYellow,
                                indicatorColor = MoonYellowContainer,
                                unselectedIconColor = WarmTextSecondary,
                                unselectedTextColor = WarmTextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(NightBackground)
                .padding(innerPadding)
        ) {
            messageBanner?.let { msg ->
                NightMessageBanner(
                    message = msg,
                    onDismiss = viewModel::clearMessage,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                NavHost(
                    navController = navController,
                    startDestination = AppRoutes.ROUTE_BOOKSHELF
                ) {
                    composable(AppRoutes.ROUTE_BOOKSHELF) {
                        BookshelfScreen(
                            books = books,
                            playbackState = playbackState,
                            onImportClick = {
                                importLauncher.launch(
                                    arrayOf("text/plain", "application/epub+zip", "application/octet-stream", "*/*")
                                )
                            },
                            onOpenBook = { book ->
                                viewModel.openBook(book.id, autoPlay = false)
                                navigateTab(AppRoutes.ROUTE_READER)
                            },
                            onRenameBook = viewModel::renameBook,
                            onDeleteBook = viewModel::deleteBook
                        )
                    }

                    composable(AppRoutes.ROUTE_READER) {
                        ReaderScreen(
                            playbackState = playbackState,
                            settings = settings,
                            searchQuery = searchQuery,
                            searchResults = searchResults,
                            isSearching = isSearching,
                            onTogglePlay = {
                                if (!playbackState.isPlaying) {
                                    ensureNotificationPermission()
                                }
                                viewModel.togglePlayPause()
                            },
                            onPrevSentence = viewModel::prevSentence,
                            onNextSentence = viewModel::nextSentence,
                            onPrevChapter = viewModel::prevChapter,
                            onNextChapter = viewModel::nextChapter,
                            onJumpToSentence = { ch, sent ->
                                ensureNotificationPermission()
                                viewModel.jumpTo(ch, sent, autoPlay = true)
                            },
                            onSetRate = viewModel::setBookSpeechRate,
                            onSetSleepTimer = viewModel::setSleepTimer,
                            onCancelSleepTimer = viewModel::cancelSleepTimer,
                            onAddBookmark = viewModel::addCurrentBookmark,
                            onAdjustFontSize = viewModel::setFontSizeSp,
                            onRefreshTts = viewModel::refreshTtsVoices,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onPerformSearch = viewModel::performFullTextSearch,
                            onClearSearch = viewModel::clearSearch,
                            onGoToBookshelf = { navigateTab(AppRoutes.ROUTE_BOOKSHELF) },
                            onGoToToc = { navigateTab(AppRoutes.ROUTE_TOC) }
                        )
                    }

                    composable(AppRoutes.ROUTE_TOC) {
                        TocScreen(
                            playbackState = playbackState,
                            chapters = chapters,
                            bookmarks = bookmarks,
                            onSelectChapter = { ch ->
                                ensureNotificationPermission()
                                viewModel.jumpTo(ch.chapterIndex, 0, autoPlay = true)
                                navigateTab(AppRoutes.ROUTE_READER)
                            },
                            onSelectBookmark = { bm ->
                                ensureNotificationPermission()
                                viewModel.jumpTo(bm.chapterIndex, bm.sentenceIndex, autoPlay = true)
                                navigateTab(AppRoutes.ROUTE_READER)
                            },
                            onDeleteBookmark = viewModel::deleteBookmark,
                            onGoToBookshelf = { navigateTab(AppRoutes.ROUTE_BOOKSHELF) }
                        )
                    }

                    composable(AppRoutes.ROUTE_SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            playbackState = playbackState,
                            pronunciationRules = rules,
                            onFontSizeChange = viewModel::setFontSizeSp,
                            onLineSpacingChange = viewModel::setLineSpacing,
                            onHighlightChange = viewModel::setHighlightCurrentSentence,
                            onDefaultRateChange = viewModel::setDefaultSpeechRate,
                            onPitchChange = viewModel::setPitch,
                            onVoiceChange = viewModel::setDefaultVoice,
                            onDefaultSleepTimerChange = viewModel::setDefaultSleepTimer,
                            onPreviewSpeak = viewModel::previewSpeak,
                            onRefreshTts = viewModel::refreshTtsVoices,
                            onSaveRule = viewModel::upsertPronunciationRule,
                            onDeleteRule = viewModel::deletePronunciationRule,
                            onExportBackup = {
                                exportBackupLauncher.launch("夜里听书备份.json")
                            },
                            onRestoreBackup = {
                                restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
                            }
                        )
                    }
                }
            }
        }
    }

    importProgress?.let { progress ->
        ImportProgressDialog(progress = progress)
    }
}

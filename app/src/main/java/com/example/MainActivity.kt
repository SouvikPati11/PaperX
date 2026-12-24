package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.PdfDocumentEntity
import com.example.data.prefs.AppThemeMode
import com.example.ui.FileFilterTab
import com.example.ui.PaperXViewModel
import com.example.ui.components.ProcessingDialog
import com.example.ui.components.ShareQualityDialog
import com.example.ui.navigation.PaperXRoutes
import com.example.ui.screens.AllToolsScreen
import com.example.ui.screens.CompressToolScreen
import com.example.ui.screens.DataSafetyScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageToPdfScreen
import com.example.ui.screens.MergeToolScreen
import com.example.ui.screens.OpenSourceLicensesScreen
import com.example.ui.screens.PageOrganizerMode
import com.example.ui.screens.PageOrganizerScreen
import com.example.ui.screens.PdfEditorScreen
import com.example.ui.screens.PdfPreviewSaveScreen
import com.example.ui.screens.PdfReaderScreen
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.screens.ProtectPdfScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignaturesScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.SplitToolScreen
import com.example.ui.screens.WatermarkScreen
import com.example.ui.theme.PaperXRed
import com.example.ui.theme.PaperXTheme
import com.example.util.ShareExportUtils
import java.io.File

private data class BottomTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val incomingPdfUri: Uri? = if (intent?.action == Intent.ACTION_VIEW && intent.type == "application/pdf") {
            intent.data
        } else null

        val app = application as PaperXApp
        setContent {
            val vm: PaperXViewModel = viewModel(
                factory = PaperXViewModel.Factory(
                    repository = app.container.documentRepository,
                    prefsRepository = app.container.preferencesRepository,
                ),
            )
            val prefs by vm.preferences.collectAsStateWithLifecycle()
            val darkTheme = when (prefs.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            PaperXTheme(darkTheme = darkTheme) {
                PaperXRoot(vm = vm, darkTheme = darkTheme, incomingPdfUri = incomingPdfUri)
            }
        }
    }
}

@Composable
private fun PaperXRoot(
    vm: PaperXViewModel,
    darkTheme: Boolean,
    incomingPdfUri: Uri?,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val navEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navEntry?.destination?.route

    val allDocs by vm.allDocuments.collectAsStateWithLifecycle()
    val recentDocs by vm.recentDocuments.collectAsStateWithLifecycle()
    val favoriteDocs by vm.favoriteDocuments.collectAsStateWithLifecycle()
    val savedSignatures by vm.savedSignatures.collectAsStateWithLifecycle()
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val selectedTab by vm.selectedTab.collectAsStateWithLifecycle()
    val sortOrder by vm.sortOrder.collectAsStateWithLifecycle()
    val busyMessage by vm.busyMessage.collectAsStateWithLifecycle()
    val snackbarMessage by vm.snackbarMessage.collectAsStateWithLifecycle()
    val operationFeedback by vm.operationFeedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showDocPickerSheet by remember { mutableStateOf<((PdfDocumentEntity) -> Unit)?>(null) }
    var exportPendingFile by remember { mutableStateOf<File?>(null) }
    var shareTargetDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    val openPdfAndRead = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let {
            vm.importPdf(it) { imported ->
                navController.navigate(PaperXRoutes.reader(imported.id))
            }
        }
    }

    val importPdfOnly = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { vm.importPdf(it) }
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { destUri ->
        val src = exportPendingFile
        exportPendingFile = null
        if (destUri != null && src != null && src.exists()) {
            ShareExportUtils.exportToUri(context, src, destUri)
                .onSuccess { vm.postMessage("Exported PDF successfully") }
                .onFailure { vm.postMessage("Export failed: ${it.message}") }
        }
    }

    // Handle incoming ACTION_VIEW PDFs directly after splash
    var handledIncoming by remember { mutableStateOf(false) }
    LaunchedEffect(incomingPdfUri, currentRoute) {
        if (!handledIncoming && incomingPdfUri != null && currentRoute == PaperXRoutes.HOME) {
            handledIncoming = true
            vm.importPdf(incomingPdfUri) { doc ->
                navController.navigate(PaperXRoutes.reader(doc.id))
            }
        }
    }

    val tabs = remember {
        listOf(
            BottomTab(PaperXRoutes.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
            BottomTab(PaperXRoutes.FILES, "Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
            BottomTab(PaperXRoutes.FAVORITES, "Favorites", Icons.Rounded.Star, Icons.Outlined.StarOutline),
            BottomTab(PaperXRoutes.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
        )
    }
    val topLevelRoutes = remember { tabs.map { it.route }.toSet() }
    val showNavBar = currentRoute in topLevelRoutes

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = showNavBar && maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showNavBar && !useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(PaperXRoutes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PaperXRed,
                                    selectedTextColor = PaperXRed,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(bottom = if (showNavBar && !useRail) innerPadding.calculateBottomPadding() else 0.dp)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(PaperXRoutes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = PaperXRed,
                                    selectedTextColor = PaperXRed,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    val exportDoc: (PdfDocumentEntity) -> Unit = { doc ->
                        exportPendingFile = File(doc.filePath)
                        saveAsLauncher.launch(doc.displayName)
                    }
                    val shareDoc: (PdfDocumentEntity) -> Unit = { doc ->
                        shareTargetDoc = doc
                    }
                    val pickOrImportForEditor: () -> Unit = {
                        val unlocked = allDocs.filter { !it.isPasswordProtected }
                        if (unlocked.isEmpty()) {
                            openPdfAndRead.launch(arrayOf("application/pdf"))
                        } else {
                            showDocPickerSheet = { doc -> navController.navigate(PaperXRoutes.editor(doc.id)) }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = PaperXRoutes.SPLASH,
                    ) {
                        composable(PaperXRoutes.SPLASH) {
                            SplashScreen {
                                navController.navigate(PaperXRoutes.HOME) {
                                    popUpTo(PaperXRoutes.SPLASH) { inclusive = true }
                                }
                            }
                        }

                        composable(PaperXRoutes.HOME) {
                            HomeScreen(
                                searchQuery = searchQuery,
                                onSearchQueryChange = vm::setSearchQuery,
                                recentDocs = recentDocs,
                                allDocs = allDocs,
                                onReadPdf = { openPdfAndRead.launch(arrayOf("application/pdf")) },
                                onOpenDoc = { navController.navigate(PaperXRoutes.reader(it.id)) },
                                onMerge = { navController.navigate(PaperXRoutes.MERGE) },
                                onSplit = { navController.navigate(PaperXRoutes.split()) },
                                onCompress = { navController.navigate(PaperXRoutes.compress()) },
                                onImageToPdf = { navController.navigate(PaperXRoutes.IMAGE_TO_PDF) },
                                onScan = { navController.navigate(PaperXRoutes.scanner()) },
                                onRotate = { navController.navigate(PaperXRoutes.pageOrganizer("rotate")) },
                                onReorder = { navController.navigate(PaperXRoutes.pageOrganizer("reorder")) },
                                onEditPdf = pickOrImportForEditor,
                                onSignPdf = { navController.navigate(PaperXRoutes.SIGNATURES) },
                                onProtectPdf = { navController.navigate(PaperXRoutes.protect()) },
                                onDeletePages = { navController.navigate(PaperXRoutes.pageOrganizer("delete")) },
                                onSeeAllTools = { navController.navigate(PaperXRoutes.ALL_TOOLS) },
                                isDark = darkTheme,
                            )
                        }

                        composable(PaperXRoutes.ALL_TOOLS) {
                            AllToolsScreen(
                                onBack = { navController.popBackStack() },
                                onMerge = { navController.navigate(PaperXRoutes.MERGE) },
                                onSplit = { navController.navigate(PaperXRoutes.split()) },
                                onCompress = { navController.navigate(PaperXRoutes.compress()) },
                                onRotate = { navController.navigate(PaperXRoutes.pageOrganizer("rotate")) },
                                onCrop = { navController.navigate(PaperXRoutes.pageOrganizer("crop")) },
                                onDeletePages = { navController.navigate(PaperXRoutes.pageOrganizer("delete")) },
                                onReorder = { navController.navigate(PaperXRoutes.pageOrganizer("reorder")) },
                                onImageToPdf = { navController.navigate(PaperXRoutes.IMAGE_TO_PDF) },
                                onScan = { navController.navigate(PaperXRoutes.scanner()) },
                                onEdit = pickOrImportForEditor,
                                onSign = { navController.navigate(PaperXRoutes.SIGNATURES) },
                                onProtect = { navController.navigate(PaperXRoutes.protect()) },
                                onWatermark = { navController.navigate(PaperXRoutes.watermark()) },
                                isDark = darkTheme,
                            )
                        }

                        composable(PaperXRoutes.FILES) {
                            val base = when (selectedTab) {
                                FileFilterTab.ALL -> allDocs
                                FileFilterTab.RECENT -> recentDocs
                                FileFilterTab.FAVORITES -> favoriteDocs
                            }
                            FilesScreen(
                                title = "My Files",
                                documents = vm.filteredDocuments(base, searchQuery, sortOrder),
                                selectedTab = selectedTab,
                                showTabs = true,
                                searchQuery = searchQuery,
                                sortOrder = sortOrder,
                                onSelectTab = vm::setSelectedTab,
                                onSearchChange = vm::setSearchQuery,
                                onSortChange = vm::setSortOrder,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onOpenDoc = { navController.navigate(PaperXRoutes.reader(it.id)) },
                                onEditDoc = { navController.navigate(PaperXRoutes.editor(it.id)) },
                                onSplitDoc = { navController.navigate(PaperXRoutes.split(it.id)) },
                                onCompressDoc = { navController.navigate(PaperXRoutes.compress(it.id)) },
                                onRotateDoc = { navController.navigate(PaperXRoutes.pageOrganizer("rotate", it.id)) },
                                onCropDoc = { navController.navigate(PaperXRoutes.pageOrganizer("crop", it.id)) },
                                onProtectDoc = { navController.navigate(PaperXRoutes.protect(it.id)) },
                                onToggleFavorite = vm::toggleFavorite,
                                onRenameDoc = vm::renameDocument,
                                onDuplicateDoc = vm::duplicateDocument,
                                onShareDoc = shareDoc,
                                onExportDoc = exportDoc,
                                onDeleteDoc = vm::deleteDocument,
                            )
                        }

                        composable(PaperXRoutes.FAVORITES) {
                            FilesScreen(
                                title = "Favorites",
                                documents = vm.filteredDocuments(favoriteDocs, searchQuery, sortOrder),
                                selectedTab = FileFilterTab.FAVORITES,
                                showTabs = false,
                                searchQuery = searchQuery,
                                sortOrder = sortOrder,
                                onSelectTab = {},
                                onSearchChange = vm::setSearchQuery,
                                onSortChange = vm::setSortOrder,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onOpenDoc = { navController.navigate(PaperXRoutes.reader(it.id)) },
                                onEditDoc = { navController.navigate(PaperXRoutes.editor(it.id)) },
                                onSplitDoc = { navController.navigate(PaperXRoutes.split(it.id)) },
                                onCompressDoc = { navController.navigate(PaperXRoutes.compress(it.id)) },
                                onRotateDoc = { navController.navigate(PaperXRoutes.pageOrganizer("rotate", it.id)) },
                                onCropDoc = { navController.navigate(PaperXRoutes.pageOrganizer("crop", it.id)) },
                                onProtectDoc = { navController.navigate(PaperXRoutes.protect(it.id)) },
                                onToggleFavorite = vm::toggleFavorite,
                                onRenameDoc = vm::renameDocument,
                                onDuplicateDoc = vm::duplicateDocument,
                                onShareDoc = shareDoc,
                                onExportDoc = exportDoc,
                                onDeleteDoc = vm::deleteDocument,
                            )
                        }

                        composable(PaperXRoutes.SETTINGS) {
                            SettingsScreen(
                                preferences = prefs,
                                repository = vm.repository,
                                signatureCount = savedSignatures.size,
                                onSelectTheme = vm::setThemeMode,
                                onSelectCompression = vm::setDefaultCompression,
                                onSelectPageSize = vm::setDefaultPageSize,
                                onClearCache = vm::clearCache,
                                onOpenSignatures = { navController.navigate(PaperXRoutes.SIGNATURES) },
                                onOpenPrivacy = { navController.navigate(PaperXRoutes.PRIVACY) },
                                onOpenDataSafety = { navController.navigate(PaperXRoutes.DATA_SAFETY) },
                                onOpenLicenses = { navController.navigate(PaperXRoutes.LICENSES) },
                            )
                        }

                        composable(
                            route = PaperXRoutes.READER,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType }),
                        ) { entry ->
                            val docId = entry.arguments?.getLong("docId") ?: -1L
                            PdfReaderScreen(
                                docId = docId,
                                repository = vm.repository,
                                readerDarkMode = prefs.readerDarkMode,
                                onToggleReaderDarkMode = { vm.setReaderDarkMode(!prefs.readerDarkMode) },
                                onBack = { navController.popBackStack() },
                                onEdit = { id, page -> navController.navigate(PaperXRoutes.editor(id, page)) },
                                onOrganize = { id -> navController.navigate(PaperXRoutes.pageOrganizer("reorder", id)) },
                                onWatermark = { id -> navController.navigate(PaperXRoutes.watermark(id)) },
                                onExport = exportDoc,
                                onPostMessage = vm::postMessage,
                            )
                        }

                        composable(
                            route = PaperXRoutes.EDITOR,
                            arguments = listOf(
                                navArgument("docId") { type = NavType.LongType },
                                navArgument("page") { type = NavType.IntType; defaultValue = 0 },
                            ),
                        ) { entry ->
                            val docId = entry.arguments?.getLong("docId") ?: -1L
                            val initialPage = entry.arguments?.getInt("page") ?: 0
                            PdfEditorScreen(
                                docId = docId,
                                initialPage = initialPage,
                                repository = vm.repository,
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.PREVIEW_SAVE,
                            arguments = listOf(
                                navArgument("docId") { type = NavType.LongType },
                                navArgument("unsaved") { type = NavType.BoolType; defaultValue = true },
                            ),
                        ) { entry ->
                            val docId = entry.arguments?.getLong("docId") ?: -1L
                            val unsaved = entry.arguments?.getBoolean("unsaved") ?: true
                            PdfPreviewSaveScreen(
                                docId = docId,
                                initiallyUnsaved = unsaved,
                                defaultPageSize = prefs.defaultPageSize,
                                repository = vm.repository,
                                onSetBusy = vm::setBusy,
                                onPostMessage = vm::postMessage,
                                onOpenReader = { id ->
                                    navController.navigate(PaperXRoutes.reader(id))
                                },
                                onAddPageWithCamera = { id ->
                                    navController.navigate(PaperXRoutes.scanner(appendDocId = id))
                                },
                                onEditPage = { id, page -> navController.navigate(PaperXRoutes.editor(id, page)) },
                                onOrganize = { id -> navController.navigate(PaperXRoutes.pageOrganizer("reorder", id)) },
                                onWatermark = { id -> navController.navigate(PaperXRoutes.watermark(id)) },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.WATERMARK,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType; defaultValue = -1L }),
                        ) { entry ->
                            WatermarkScreen(
                                preselectedDocId = entry.arguments?.getLong("docId") ?: -1L,
                                availableDocs = allDocs,
                                repository = vm.repository,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.SCANNER,
                            arguments = listOf(navArgument("appendDocId") { type = NavType.LongType; defaultValue = -1L }),
                        ) { entry ->
                            val appendDocId = entry.arguments?.getLong("appendDocId") ?: -1L
                            ScannerScreen(
                                defaultPageSize = prefs.defaultPageSize,
                                repository = vm.repository,
                                appendToDocId = appendDocId,
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(PaperXRoutes.MERGE) {
                            MergeToolScreen(
                                availableDocs = allDocs,
                                repository = vm.repository,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.SPLIT,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType; defaultValue = -1L }),
                        ) { entry ->
                            SplitToolScreen(
                                preselectedDocId = entry.arguments?.getLong("docId") ?: -1L,
                                availableDocs = allDocs,
                                repository = vm.repository,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.COMPRESS,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType; defaultValue = -1L }),
                        ) { entry ->
                            CompressToolScreen(
                                preselectedDocId = entry.arguments?.getLong("docId") ?: -1L,
                                defaultLevel = prefs.defaultCompression,
                                availableDocs = allDocs,
                                repository = vm.repository,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(PaperXRoutes.IMAGE_TO_PDF) {
                            ImageToPdfScreen(
                                defaultPageSize = prefs.defaultPageSize,
                                repository = vm.repository,
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.PAGE_ORGANIZER,
                            arguments = listOf(
                                navArgument("mode") { type = NavType.StringType },
                                navArgument("docId") { type = NavType.LongType; defaultValue = -1L },
                            ),
                        ) { entry ->
                            PageOrganizerScreen(
                                mode = PageOrganizerMode.fromKey(entry.arguments?.getString("mode")),
                                preselectedDocId = entry.arguments?.getLong("docId") ?: -1L,
                                availableDocs = allDocs,
                                repository = vm.repository,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = PaperXRoutes.PROTECT,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType; defaultValue = -1L }),
                        ) { entry ->
                            ProtectPdfScreen(
                                preselectedDocId = entry.arguments?.getLong("docId") ?: -1L,
                                availableDocs = allDocs,
                                repository = vm.repository,
                                onImportPdf = { importPdfOnly.launch(arrayOf("application/pdf")) },
                                onSetBusy = vm::setBusy,
                                onComplete = vm::showFeedback,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(PaperXRoutes.SIGNATURES) {
                            SignaturesScreen(
                                signatures = savedSignatures,
                                repository = vm.repository,
                                onDeleteSignature = vm::deleteSignature,
                                onPostMessage = vm::postMessage,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(PaperXRoutes.PRIVACY) {
                            PrivacyPolicyScreen(onBack = { navController.popBackStack() })
                        }

                        composable(PaperXRoutes.DATA_SAFETY) {
                            DataSafetyScreen(onBack = { navController.popBackStack() })
                        }

                        composable(PaperXRoutes.LICENSES) {
                            OpenSourceLicensesScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }

    busyMessage?.let { ProcessingDialog(it) }

    LaunchedEffect(operationFeedback) {
        operationFeedback?.let { feedback ->
            vm.dismissFeedback()
            navController.navigate(PaperXRoutes.previewSave(feedback.document.id, unsaved = true))
        }
    }

    showDocPickerSheet?.let { onSelected ->
        val unlocked = allDocs.filter { !it.isPasswordProtected }
        AlertDialog(
            onDismissRequest = { showDocPickerSheet = null },
            title = { Text("Choose PDF to Edit") },
            text = {
                androidx.compose.foundation.layout.Column {
                    unlocked.take(6).forEach { doc ->
                        TextButton(
                            onClick = {
                                showDocPickerSheet = null
                                onSelected(doc)
                            },
                        ) {
                            Text(doc.displayName, maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showDocPickerSheet = null
                    importPdfOnly.launch(arrayOf("application/pdf"))
                }) { Text("Import New PDF") }
            },
            dismissButton = {
                TextButton(onClick = { showDocPickerSheet = null }) { Text("Cancel") }
            },
        )
    }

    shareTargetDoc?.let { target ->
        ShareQualityDialog(
            sourceFile = File(target.filePath),
            displayName = target.displayName,
            isPasswordProtected = target.isPasswordProtected,
            onDismiss = { shareTargetDoc = null },
        )
    }

}

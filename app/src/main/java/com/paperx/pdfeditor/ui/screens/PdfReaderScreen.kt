package com.paperx.pdfeditor.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.NativePdfRenderer
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.PdfSearchHit
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.components.PasswordPromptDialog
import com.paperx.pdfeditor.ui.components.ShareQualityDialog
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.ShareExportUtils
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    docId: Long,
    repository: DocumentRepository,
    readerDarkMode: Boolean,
    onToggleReaderDarkMode: () -> Unit,
    onBack: () -> Unit,
    onEdit: (Long, Int) -> Unit,
    onOrganize: (Long) -> Unit,
    onWatermark: (Long) -> Unit,
    onExport: (PdfDocumentEntity) -> Unit,
    onPostMessage: (String) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var doc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var activeFile by remember { mutableStateOf<File?>(null) }
    var unlockedPassword by remember { mutableStateOf<String?>(null) }
    var needsPassword by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var tempDecryptedFile by remember { mutableStateOf<File?>(null) }
    var renderer by remember { mutableStateOf<NativePdfRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var aspectRatios by remember { mutableStateOf<List<Float>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showShareQualityDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<PdfSearchHit>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    val currentPage by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)) }
    }

    val renderTargetWidth by remember {
        derivedStateOf {
            when {
                scale >= 2.2f -> 2800
                scale >= 1.4f -> 1920
                else -> 1280
            }
        }
    }

    val bookmarks by remember(docId) { repository.getBookmarks(docId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val isCurrentBookmarked = bookmarks.any { it.pageIndex == currentPage }

    LaunchedEffect(docId) {
        val loaded = repository.getById(docId)
        if (loaded == null) {
            loadError = "Document not found."
            isLoading = false
            return@LaunchedEffect
        }
        doc = loaded
        repository.markOpened(docId)
        val file = File(loaded.filePath)
        if (!file.exists()) {
            loadError = "PDF file is missing on device."
            isLoading = false
            return@LaunchedEffect
        }
        if (loaded.isPasswordProtected) {
            needsPassword = true
            isLoading = false
        } else {
            activeFile = file
        }
    }

    DisposableEffect(activeFile) {
        val file = activeFile
        if (file != null && file.exists()) {
            val r = runCatching { NativePdfRenderer(file) }.getOrNull()
            if (r != null) {
                renderer = r
                pageCount = r.pageCount
                loadError = null
            } else {
                loadError = "Unable to open this PDF."
                isLoading = false
            }
        }
        onDispose {
            renderer?.close()
            renderer = null
        }
    }

    LaunchedEffect(renderer) {
        val r = renderer ?: return@LaunchedEffect
        aspectRatios = r.getPageAspectRatios()
        isLoading = false
    }

    DisposableEffect(Unit) {
        onDispose {
            tempDecryptedFile?.let { file -> runCatching { file.delete() } }
            tempDecryptedFile = null
        }
    }

    val invertMatrix = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (readerDarkMode) Color(0xFF141518) else Color(0xFFECEFF3)),
    ) {
        PaperXTopBar(
            title = doc?.displayName ?: "PDF Reader",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { showSearchSheet = true },
                    enabled = activeFile != null,
                    modifier = Modifier.testTag("reader_search_btn"),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search text", tint = PaperXWhite)
                }
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.testTag("reader_more_btn"),
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = PaperXWhite)
                    }
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (readerDarkMode) "Light Reading Mode" else "Dark Reading Mode") },
                            leadingIcon = {
                                Icon(
                                    if (readerDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = null,
                                )
                            },
                            onClick = { showMoreMenu = false; onToggleReaderDarkMode() },
                        )
                        DropdownMenuItem(
                            text = { Text("Edit & Sign Page ${currentPage + 1}") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = { showMoreMenu = false; doc?.let { onEdit(it.id, currentPage) } },
                        )
                        DropdownMenuItem(
                            text = { Text("Organize & Add Pages") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesomeMotion, contentDescription = null) },
                            onClick = { showMoreMenu = false; doc?.let { onOrganize(it.id) } },
                        )
                        DropdownMenuItem(
                            text = { Text("Add Watermark") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.BrandingWatermark, contentDescription = null) },
                            onClick = { showMoreMenu = false; doc?.let { onWatermark(it.id) } },
                        )
                        DropdownMenuItem(
                            text = { Text("Bookmarks (${bookmarks.size})") },
                            leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null) },
                            onClick = { showMoreMenu = false; showBookmarksSheet = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Print PDF") },
                            leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null) },
                            enabled = resolvePrintablePdfFile(
                                isPasswordProtected = doc?.isPasswordProtected == true,
                                activeFile = activeFile,
                                originalFile = doc?.let { File(it.filePath) },
                            ) != null,
                            onClick = {
                                showMoreMenu = false
                                val printable = resolvePrintablePdfFile(
                                    isPasswordProtected = doc?.isPasswordProtected == true,
                                    activeFile = activeFile,
                                    originalFile = doc?.let { File(it.filePath) },
                                )
                                if (printable != null) {
                                    ShareExportUtils.printPdf(context, printable, doc?.displayName ?: "PaperX PDF")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Save As…") },
                            onClick = { showMoreMenu = false; doc?.let(onExport) },
                        )
                    }
                }
            },
        )

        // Continuous Vertical Scrolling PDF Canvas with Pinch-to-Zoom
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = nextScale
                        offsetX = if (nextScale > 1.02f) {
                            val maxOffset = (nextScale - 1f) * 460f
                            (offsetX + pan.x).coerceIn(-maxOffset, maxOffset)
                        } else {
                            0f
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                loadError != null -> Text(
                    text = loadError ?: "Error",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(24.dp),
                )
                isLoading -> CircularProgressIndicator(color = PaperXRed)
                pageCount > 0 -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                            )
                            .testTag("reader_continuous_list"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(count = pageCount, key = { it }) { pageIndex ->
                            val heightOverWidth = aspectRatios.getOrNull(pageIndex) ?: 1.414f
                            ContinuousPdfPageItem(
                                renderer = renderer,
                                pageIndex = pageIndex,
                                totalPages = pageCount,
                                heightOverWidth = heightOverWidth,
                                targetWidthPx = renderTargetWidth,
                                colorFilter = if (readerDarkMode) invertMatrix else null,
                            )
                        }
                    }
                }
            }

            // Floating compact page indicator & zoom reset pill
            if (pageCount > 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF374151).copy(alpha = 0.88f),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showJumpDialog = true }
                            .testTag("reader_page_indicator"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                            Text(
                                text = "${currentPage + 1} / $pageCount",
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperXWhite,
                            )
                        }
                    }
                    if (scale > 1.05f) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = PaperXRed.copy(alpha = 0.92f),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    scale = 1f
                                    offsetX = 0f
                                }
                                .testTag("reader_reset_zoom_btn"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                Text(
                                    text = "${(scale * 100).toInt()}% • Reset",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PaperXWhite,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Reader Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ReaderToolbarButton(
                    icon = if (isCurrentBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    label = "Bookmark",
                    tint = if (isCurrentBookmarked) PaperXRed else MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        val wasBookmarked = isCurrentBookmarked
                        val pageIdx = currentPage
                        scope.launch {
                            runCatching { repository.toggleBookmark(docId, pageIdx) }
                                .onSuccess {
                                    onPostMessage(
                                        if (wasBookmarked) "Bookmark removed" else "Bookmarked page ${pageIdx + 1}",
                                    )
                                }
                                .onFailure { err ->
                                    onPostMessage(err.message ?: "Failed to update bookmark.")
                                }
                        }
                    },
                )
                ReaderToolbarButton(
                    icon = Icons.Rounded.Search,
                    label = "Search",
                    onClick = { showSearchSheet = true },
                )
                ReaderToolbarButton(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    onClick = {
                        if (doc != null) showShareQualityDialog = true
                    },
                )
                ReaderToolbarButton(
                    icon = Icons.Rounded.Edit,
                    label = "Edit",
                    onClick = { doc?.let { onEdit(it.id, currentPage) } },
                )
            }
        }
    }

    if (needsPassword) {
        PasswordPromptDialog(
            title = "Password Protected",
            subtitle = "Enter the password to open \"${doc?.displayName ?: "this PDF"}\".",
            errorMessage = passwordError,
            onDismiss = {
                needsPassword = false
                onBack()
            },
            onConfirm = { entered ->
                val src = doc?.let { File(it.filePath) } ?: return@PasswordPromptDialog
                scope.launch {
                    val out = File(repository.tempDir, "unlocked_${System.currentTimeMillis()}.pdf")
                    val res = PdfBoxProcessor.decryptToTempFile(src, entered, out)
                    res.onSuccess { decrypted ->
                        tempDecryptedFile?.let { prev -> runCatching { prev.delete() } }
                        tempDecryptedFile = decrypted
                        unlockedPassword = entered
                        passwordError = null
                        needsPassword = false
                        activeFile = decrypted
                    }.onFailure {
                        runCatching { out.delete() }
                        passwordError = "Incorrect password. Please try again."
                    }
                }
            },
        )
    }

    if (showJumpDialog) {
        var pageInput by remember { mutableStateOf((currentPage + 1).toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Go to Page") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { pageInput = it.filter(Char::isDigit) },
                    label = { Text("Page (1–$pageCount)") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val num = pageInput.toIntOrNull()
                        if (num != null && num in 1..pageCount) {
                            scope.launch { listState.animateScrollToItem(num - 1) }
                        }
                        showJumpDialog = false
                    },
                ) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showSearchSheet) {
        ModalBottomSheet(onDismissRequest = { showSearchSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text("Search Inside PDF", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Keyword or phrase") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        color = PaperXRed,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val target = doc?.let { File(it.filePath) } ?: return@clickable
                                isSearching = true
                                scope.launch {
                                    searchResults = runCatching {
                                        PdfBoxProcessor.searchText(target, searchQuery, unlockedPassword)
                                    }.getOrDefault(emptyList())
                                    isSearching = false
                                }
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text("Find", color = PaperXWhite, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                when {
                    isSearching -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = PaperXRed)
                    }
                    searchResults.isEmpty() -> Text(
                        text = if (searchQuery.isBlank()) "Enter text to search offline across every page."
                        else "No matches found (scanned image-only PDFs contain no embedded text).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                    else -> LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(searchResults) { hit ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showSearchSheet = false
                                        scope.launch { listState.animateScrollToItem(hit.pageIndex) }
                                    }
                                    .padding(vertical = 10.dp),
                            ) {
                                Text(
                                    text = "Page ${hit.pageIndex + 1} (${hit.matchCount} match${if (hit.matchCount > 1) "es" else ""})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PaperXRed,
                                )
                                Text(
                                    text = hit.snippet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text("Bookmarks", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(10.dp))
                if (bookmarks.isEmpty()) {
                    Text(
                        "No bookmarks saved for this PDF yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    bookmarks.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showBookmarksSheet = false
                                    scope.launch { listState.animateScrollToItem(bm.pageIndex) }
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = PaperXRed)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(bm.label, style = MaterialTheme.typography.titleSmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (showShareQualityDialog) {
        val currentDoc = doc
        val targetFile = activeFile ?: currentDoc?.let { File(it.filePath) }
        if (currentDoc != null && targetFile != null && targetFile.exists()) {
            ShareQualityDialog(
                sourceFile = targetFile,
                displayName = currentDoc.displayName,
                isPasswordProtected = currentDoc.isPasswordProtected && unlockedPassword == null,
                password = null, // activeFile is already decrypted when unlocked
                onDismiss = { showShareQualityDialog = false },
            )
        }
    }
}

@Composable
private fun ContinuousPdfPageItem(
    renderer: NativePdfRenderer?,
    pageIndex: Int,
    totalPages: Int,
    heightOverWidth: Float,
    targetWidthPx: Int,
    colorFilter: ColorFilter?,
) {
    val widthOverHeight = (1f / heightOverWidth.coerceAtLeast(0.15f)).coerceIn(0.2f, 5.0f)
    var bitmap by remember(renderer, pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(renderer, pageIndex, targetWidthPx) {
        val r = renderer ?: return@LaunchedEffect
        bitmap = r.renderPage(pageIndex, targetWidthPx = targetWidthPx)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(widthOverHeight)
            .shadow(3.dp, RoundedCornerShape(2.dp))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "PDF page ${pageIndex + 1} of $totalPages",
                contentScale = ContentScale.FillWidth,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(
                color = PaperXRed,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun ReaderToolbarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

/**
 * Resolves the safe file to pass to Android's PrintManager.
 * For password-protected PDFs, strictly returns the unlocked temporary [activeFile] and never
 * falls back to the encrypted [originalFile].
 */
internal fun resolvePrintablePdfFile(
    isPasswordProtected: Boolean,
    activeFile: File?,
    originalFile: File?,
): File? {
    val candidate = if (isPasswordProtected) {
        activeFile
    } else {
        activeFile ?: originalFile
    }
    return candidate?.takeIf { it.exists() }
}

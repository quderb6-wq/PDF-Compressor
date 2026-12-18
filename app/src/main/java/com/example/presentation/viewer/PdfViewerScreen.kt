package com.example.presentation.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.utils.ShareAndOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private class PdfViewerSession(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    val pageCount: Int get() = renderer.pageCount
    private val mutex = Mutex()
    private val bitmapCache = object : LruCache<Int, Bitmap>(6) {}

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int = 1100): Bitmap? = withContext(Dispatchers.IO) {
        bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        mutex.withLock {
            bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }?.let { return@withLock it }
            runCatching {
                renderer.openPage(pageIndex).use { page ->
                    val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                    val w = targetWidthPx.coerceIn(480, 1440)
                    val h = (w * ratio).toInt().coerceIn(320, 2400)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmapCache.put(pageIndex, bmp)
                    bmp
                }
            }.getOrNull()
        }
    }

    fun close() {
        runCatching { bitmapCache.evictAll() }
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

private suspend fun openPdfSession(
    context: Context,
    uriString: String?,
    filePath: String?
): Result<PdfViewerSession> = withContext(Dispatchers.IO) {
    runCatching {
        val pfd = when {
            !filePath.isNullOrBlank() && File(filePath).exists() ->
                ParcelFileDescriptor.open(File(filePath), ParcelFileDescriptor.MODE_READ_ONLY)
            !uriString.isNullOrBlank() ->
                context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")
                    ?: error("Unable to open PDF descriptor.")
            else -> error("No PDF provided.")
        }
        val renderer = PdfRenderer(pfd)
        PdfViewerSession(pfd, renderer)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    uriString: String?,
    filePath: String?,
    title: String?,
    onNavigateBack: () -> Unit,
    onCompressThisPdf: ((String) -> Unit)? = null,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var session by remember { mutableStateOf<PdfViewerSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val listState = rememberLazyListState()

    val displayTitle = remember(title, uriString, filePath) {
        title?.takeIf { it.isNotBlank() }
            ?: filePath?.let { File(it).name }
            ?: "PDF Viewer"
    }

    LaunchedEffect(uriString, filePath) {
        isLoading = true
        loadError = null
        session?.close()
        session = null
        openPdfSession(context, uriString, filePath)
            .onSuccess {
                session = it
                isLoading = false
            }
            .onFailure {
                loadError = it.message ?: "Unable to render PDF (it may be encrypted or corrupted)."
                isLoading = false
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            session?.close()
        }
    }

    val currentPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex + 1 }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    session?.let { s ->
                        Text(
                            text = "Page $currentPageIndex of ${s.pageCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        zoomScale = (zoomScale - 0.4f).coerceAtLeast(1f)
                        if (zoomScale == 1f) panOffset = Offset.Zero
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out")
                }
                IconButton(
                    onClick = { zoomScale = (zoomScale + 0.4f).coerceAtMost(3f) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in")
                }
                if (!uriString.isNullOrBlank() && onCompressThisPdf != null) {
                    IconButton(
                        onClick = { onCompressThisPdf(uriString) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_compress_button")
                    ) {
                        Icon(Icons.Outlined.Compress, contentDescription = "Compress this PDF")
                    }
                }
                IconButton(
                    onClick = {
                        val shareUri = when {
                            !filePath.isNullOrBlank() && File(filePath).exists() ->
                                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(filePath))
                            !uriString.isNullOrBlank() -> Uri.parse(uriString)
                            else -> null
                        }
                        if (shareUri != null) {
                            ShareAndOpenHelper.sharePdf(context, shareUri, displayTitle).onFailure {
                                onShowSnackbar(it.message ?: "Unable to share PDF.")
                            }
                        }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share PDF")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> CircularProgressIndicator()
                loadError != null -> {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = loadError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                session != null -> {
                    val activeSession = session!!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.1f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            zoomScale = 2.2f
                                        }
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (zoomScale * zoom).coerceIn(1f, 3.2f)
                                    zoomScale = nextScale
                                    panOffset = if (nextScale > 1.02f) {
                                        panOffset + pan
                                    } else {
                                        Offset.Zero
                                    }
                                }
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = zoomScale <= 1.05f,
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                                .testTag("pdf_viewer_pages")
                        ) {
                            items(activeSession.pageCount) { pageIndex ->
                                val pageBitmap by produceState<Bitmap?>(initialValue = null, pageIndex, activeSession) {
                                    value = activeSession.renderPage(pageIndex)
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    shadowElevation = 2.dp,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (pageBitmap != null) {
                                        val bmp = pageBitmap!!
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${pageIndex + 1}",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(420.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                }
                            }
                        }

                        if (zoomScale > 1.05f) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(16.dp)
                            ) {
                                Text(
                                    text = "${(zoomScale * 100).toInt()}% • Double-tap to reset",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

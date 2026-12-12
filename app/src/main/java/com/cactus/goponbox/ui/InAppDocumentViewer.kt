package com.cactus.goponbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.cactus.goponbox.data.db.VaultFileEntity
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Full-screen zero-leak Compose viewer supporting in-memory images, text, audio/video
 * via [ByteArrayMediaDataSource], ephemeral `PdfRenderer` documents, and explicit
 * external-app fallback for unsupported formats.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppDocumentViewer(
    content: VaultViewerContent?,
    loadingDocument: VaultFileEntity? = null,
    isLoadingPreview: Boolean = false,
    onClose: () -> Unit,
    onLockVault: () -> Unit,
    onOpenExternally: (String) -> Unit,
    onEditNote: () -> Unit = {}
) {
    val displayDoc = content?.document ?: loadingDocument ?: return
    BackHandler(enabled = true, onBack = onClose)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close Viewer",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = displayDoc.originalName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val folderSegment = displayDoc.folderName
                            ?.takeIf { it.isNotBlank() }
                            ?.let { " • $it" }
                            .orEmpty()
                        val typeSegment = if (displayDoc.isNote) {
                            "Encrypted Note"
                        } else {
                            displayDoc.mimeType
                        }
                        Text(
                            text = "$typeSegment$folderSegment • ${formatReadableSize(displayDoc.fileSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (content != null && displayDoc.isNote) {
                        TextButton(onClick = onEditNote) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit Note",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit")
                        }
                    }
                    IconButton(onClick = onLockVault) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Lock Vault",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            if (isLoadingPreview || content == null) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Decrypting in memory...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                when (content) {
                    is VaultViewerContent.ImageContent -> InMemoryImageViewer(content)
                    is VaultViewerContent.PdfContent -> EphemeralPdfViewer(
                        content = content,
                        onOpenExternally = onOpenExternally
                    )
                    is VaultViewerContent.TextContent -> InMemoryTextViewer(content)
                    is VaultViewerContent.MediaContent -> InMemoryMediaViewer(
                        content = content,
                        onOpenExternally = onOpenExternally
                    )
                    is VaultViewerContent.UnsupportedContent -> UnsupportedFormatPreviewCard(
                        content = content,
                        onOpenExternally = onOpenExternally
                    )
                }
            }
        }
    }
}

@Composable
private fun InMemoryImageViewer(content: VaultViewerContent.ImageContent) {
    var decodedBitmap by remember(content) { mutableStateOf<ImageBitmap?>(null) }
    var isDecoding by remember(content) { mutableStateOf(true) }

    LaunchedEffect(content) {
        isDecoding = true
        val bitmap = withContext(Dispatchers.Default) {
            runCatching {
                MediaDecodeOptimizer.decodeSampledBitmap(content.bytes)?.asImageBitmap()
            }.getOrNull()
        }
        decodedBitmap = bitmap
        isDecoding = false
    }

    DisposableEffect(content) {
        onDispose {
            decodedBitmap = null
            content.bytes.fill(0)
        }
    }

    if (isDecoding) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val readyBitmap = decodedBitmap
    if (readyBitmap == null) {
        ViewerMessageState(
            title = "Unable to decode image",
            subtitle = "The image bytes could not be decoded as a supported bitmap format."
        )
        return
    }

    var scale by remember(content) { mutableFloatStateOf(1f) }
    var offset by remember(content) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(content) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val updatedScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = updatedScale
                    offset = if (updatedScale > 1f) offset + pan else Offset.Zero
                }
            }
            .pointerInput(content) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = readyBitmap,
            contentDescription = content.document.originalName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = if (scale > 1.01f) {
                    "${(scale * 100).toInt()}% • Double-tap to reset"
                } else {
                    "Pinch or double-tap to zoom • In-Memory"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun EphemeralPdfViewer(
    content: VaultViewerContent.PdfContent,
    onOpenExternally: (String) -> Unit
) {
    val pdfLock = remember(content) { Any() }
    val rendererResult = remember(content) {
        runCatching { PdfRenderer(content.ephemeralSession.descriptor) }
    }
    val renderer = rendererResult.getOrNull()

    if (renderer == null || renderer.pageCount <= 0) {
        DisposableEffect(content) {
            onDispose {
                synchronized(pdfLock) {
                    runCatching { renderer?.close() }
                    content.ephemeralSession.close()
                }
            }
        }
        UnsupportedFormatPreviewCard(
            content = VaultViewerContent.UnsupportedContent(content.document),
            titleOverride = "Unable to render PDF in-app",
            subtitleOverride = rendererResult.exceptionOrNull()?.message
                ?: "This PDF may be encrypted with a separate password or empty.",
            onOpenExternally = onOpenExternally
        )
        return
    }

    val pageCount = renderer.pageCount
    var pageIndex by remember(content) { mutableIntStateOf(0) }
    var renderedBitmap by remember(content) { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember(content) { mutableStateOf(true) }
    var scale by remember(content) { mutableFloatStateOf(1f) }
    var offset by remember(content) { mutableStateOf(Offset.Zero) }

    DisposableEffect(content) {
        onDispose {
            renderedBitmap = null
            synchronized(pdfLock) {
                runCatching { renderer?.close() }
                content.ephemeralSession.close()
            }
        }
    }

    LaunchedEffect(renderer, pageIndex) {
        isRendering = true
        val bitmap = withContext(Dispatchers.IO) {
            synchronized(pdfLock) {
                runCatching {
                    val page = renderer.openPage(pageIndex)
                    try {
                        val width = page.width.coerceAtLeast(1)
                        val height = page.height.coerceAtLeast(1)
                        val targetWidth = (width * 2).coerceIn(720, 1600)
                        val targetHeight = ((targetWidth.toLong() * height) / width)
                            .toInt()
                            .coerceAtLeast(1)
                        Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888).also { bmp ->
                            Canvas(bmp).drawColor(AndroidColor.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    } finally {
                        page.close()
                    }
                }.getOrNull()
            }
        }
        renderedBitmap = bitmap
        isRendering = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(content, pageIndex) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val updatedScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = updatedScale
                        offset = if (updatedScale > 1f) offset + pan else Offset.Zero
                    }
                }
                .pointerInput(content, pageIndex) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.2f
                            }
                        }
                    )
                }
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val currentBmp = renderedBitmap
            if (currentBmp != null) {
                Image(
                    bitmap = currentBmp.asImageBitmap(),
                    contentDescription = "${content.document.originalName} page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )
                if (isRendering) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (isRendering) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            } else {
                ViewerMessageState(
                    title = "Page render error",
                    subtitle = "Unable to render page ${pageIndex + 1}."
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        if (pageIndex > 0) {
                            pageIndex--
                            scale = 1f
                            offset = Offset.Zero
                        }
                    },
                    enabled = pageIndex > 0
                ) {
                    Icon(imageVector = Icons.Rounded.ChevronLeft, contentDescription = null)
                    Text("Previous")
                }

                Text(
                    text = "Page ${pageIndex + 1} of $pageCount",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                TextButton(
                    onClick = {
                        if (pageIndex < pageCount - 1) {
                            pageIndex++
                            scale = 1f
                            offset = Offset.Zero
                        }
                    },
                    enabled = pageIndex < pageCount - 1
                ) {
                    Text("Next")
                    Icon(imageVector = Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun InMemoryTextViewer(content: VaultViewerContent.TextContent) {
    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${content.lineCount} line${if (content.lineCount == 1) "" else "s"} • ${formatReadableSize(content.document.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (content.isTruncated) {
                        "Preview capped (512 KB)"
                    } else if (content.document.isNote) {
                        "Encrypted Note • In-Memory UTF-8"
                    } else {
                        "In-Memory UTF-8"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            SelectionContainer {
                Text(
                    text = content.text.ifEmpty { "(Empty text document)" },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 20.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
private fun InMemoryMediaViewer(
    content: VaultViewerContent.MediaContent,
    onOpenExternally: (String) -> Unit
) {
    val dataSource = remember(content) { ByteArrayMediaDataSource(content.bytes) }
    val player = remember(content) { MediaPlayer() }
    var isPrepared by remember(content) { mutableStateOf(false) }
    var isPlaying by remember(content) { mutableStateOf(false) }
    var durationMs by remember(content) { mutableIntStateOf(0) }
    var currentPosMs by remember(content) { mutableIntStateOf(0) }
    var isUserSeeking by remember(content) { mutableStateOf(false) }
    var videoAspectRatio by remember(content) { mutableFloatStateOf(16f / 9f) }
    var mediaError by remember(content) { mutableStateOf<String?>(null) }

    DisposableEffect(content) {
        runCatching {
            player.setDataSource(dataSource)
            player.setOnPreparedListener { mp ->
                durationMs = mp.duration.coerceAtLeast(0)
                isPrepared = true
                mp.start()
                isPlaying = true
            }
            player.setOnVideoSizeChangedListener { _, width, height ->
                if (width > 0 && height > 0) {
                    videoAspectRatio = (width.toFloat() / height.toFloat()).coerceIn(0.4f, 3.0f)
                }
            }
            player.setOnCompletionListener {
                isPlaying = false
                currentPosMs = durationMs
            }
            player.setOnErrorListener { _, what, extra ->
                isPrepared = false
                isPlaying = false
                mediaError = "Playback unsupported or failed (code=$what/$extra)."
                true
            }
            player.prepareAsync()
        }.onFailure { err ->
            mediaError = err.message ?: "Unable to initialize in-memory media player."
        }

        onDispose {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.setDisplay(null) }
            runCatching { player.release() }
            dataSource.close()
        }
    }

    LaunchedEffect(isPrepared, isPlaying, isUserSeeking) {
        while (isPrepared && isPlaying && !isUserSeeking) {
            currentPosMs = runCatching { player.currentPosition }.getOrDefault(currentPosMs)
            delay(250L)
        }
    }

    val errorText = mediaError
    if (errorText != null) {
        UnsupportedFormatPreviewCard(
            content = VaultViewerContent.UnsupportedContent(content.document),
            titleOverride = "Unable to play media in-app",
            subtitleOverride = errorText,
            onOpenExternally = onOpenExternally
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (content.isVideo) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(videoAspectRatio)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        runCatching { player.setDisplay(holder) }
                                    }

                                    override fun surfaceChanged(
                                        holder: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int
                                    ) = Unit

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        runCatching { player.setDisplay(null) }
                                    }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = content.document.originalName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "In-Memory AES-256-GCM Audio Stream",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Slider(
                    value = currentPosMs.coerceIn(0, durationMs.coerceAtLeast(1)).toFloat(),
                    onValueChange = { pos ->
                        isUserSeeking = true
                        currentPosMs = pos.toInt()
                    },
                    onValueChangeFinished = {
                        if (isPrepared) {
                            runCatching { player.seekTo(currentPosMs) }
                        }
                        isUserSeeking = false
                    },
                    valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                    enabled = isPrepared
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatMediaTime(currentPosMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FilledTonalIconButton(
                        onClick = {
                            if (isPrepared) {
                                if (isPlaying) {
                                    runCatching { player.pause() }
                                    isPlaying = false
                                } else {
                                    runCatching { player.start() }
                                    isPlaying = true
                                }
                            }
                        },
                        enabled = isPrepared,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play"
                        )
                    }

                    Text(
                        text = formatMediaTime(durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun UnsupportedFormatPreviewCard(
    content: VaultViewerContent.UnsupportedContent,
    onOpenExternally: (String) -> Unit,
    titleOverride: String? = null,
    subtitleOverride: String? = null
) {
    val doc = content.document
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = titleOverride ?: "Preview Not Supported In-App",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = doc.originalName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Type: ${doc.mimeType}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Size: ${formatReadableSize(doc.fileSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Status: AES-256-GCM Encrypted",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = subtitleOverride
                        ?: "Open externally via scoped FileProvider. Any temporary cache copy is deleted when the vault locks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = { onOpenExternally(doc.id) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Open with External App",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerMessageState(
    title: String,
    subtitle: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun formatMediaTime(millis: Int): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

package Shabaz.aura.ai.ui.support

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import Shabaz.aura.ai.data.support.SupportMessage
import Shabaz.aura.ai.data.support.SupportStorageService
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared fullscreen Support image gallery viewer supporting both touch (pinch zoom,
 * pan, double-tap zoom, swipe between images, swipe down to close) and desktop
 * interactions (mouse-wheel zoom, drag pan, prev/next arrows, Esc/back close).
 */
@Composable
internal fun SupportImageViewer(
    images: List<SupportMessage>,
    initialIndex: Int,
    storageService: SupportStorageService,
    onFeedback: (String) -> Unit,
    onClose: () -> Unit,
) {
    if (images.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val safeStart = initialIndex.coerceIn(0, images.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { images.size })
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var saving by remember { mutableStateOf(false) }

    fun resetZoom() {
        scale = 1f
        offset = Offset.Zero
    }

    LaunchedEffect(pagerState.currentPage) {
        resetZoom()
    }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onClose)

        val currentMsg = images.getOrNull(pagerState.currentPage) ?: images.first()
        var currentFile by remember(currentMsg.id) { mutableStateOf<File?>(null) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyUp) {
                        when (ev.key) {
                            Key.Escape -> {
                                onClose()
                                true
                            }
                            Key.DirectionLeft -> {
                                if (pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                if (pagerState.currentPage < images.lastIndex) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                                true
                            }
                            Key.Equals, Key.NumPadAdd -> {
                                scale = (scale + 0.5f).coerceIn(1f, 4f)
                                true
                            }
                            Key.Minus, Key.NumPadSubtract -> {
                                scale = (scale - 0.5f).coerceIn(1f, 4f)
                                if (scale <= 1.01f) offset = Offset.Zero
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                },
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = scale <= 1.05f,
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                val message = images[pageIndex]
                val loadedState by produceState<Pair<Bitmap?, String?>>(
                    initialValue = null to null,
                    message.id,
                    message.attachment?.storagePath,
                ) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val meta = message.attachment ?: error("Image metadata missing.")
                            val file = storageService.downloadAttachment(message.id, meta)
                            if (pageIndex == pagerState.currentPage) {
                                currentFile = file
                            }
                            val bmp = BitmapFactory.decodeFile(file.absolutePath)
                                ?: error("Unable to decode image.")
                            bmp to null
                        }.getOrElse { err ->
                            null to (err.message ?: "Could not load image.")
                        }
                    }
                }
                val bitmap = loadedState.first
                val error = loadedState.second

                LaunchedEffect(pagerState.currentPage, bitmap) {
                    if (pagerState.currentPage == pageIndex && bitmap != null) {
                        message.attachment?.let { meta ->
                            currentFile = storageService.hasCachedFile(meta, message.id)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pageIndex) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Scroll) {
                                        val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                        if (deltaY != 0f) {
                                            val factor = if (deltaY < 0f) 1.18f else 0.85f
                                            val next = (scale * factor).coerceIn(1f, 4f)
                                            scale = next
                                            if (next <= 1.02f) offset = Offset.Zero
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(pageIndex) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        resetZoom()
                                    } else {
                                        scale = 2.4f
                                    }
                                },
                            )
                        }
                        .pointerInput(pageIndex) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                val nextOffset = if (nextScale > 1.02f) {
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-650f, 650f),
                                        y = (offset.y + pan.y).coerceIn(-650f, 650f),
                                    )
                                } else {
                                    Offset.Zero
                                }
                                scale = nextScale
                                offset = nextOffset
                            }
                        }
                        .pointerInput(pageIndex, scale) {
                            var dragY = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dragY = 0f },
                                onDragEnd = {
                                    if (scale <= 1.05f && abs(dragY) > 150f) {
                                        onClose()
                                    }
                                },
                                onVerticalDrag = { _, amount ->
                                    if (scale <= 1.05f) dragY += amount
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        bitmap != null -> {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = message.attachment?.fileName ?: "Support image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    },
                            )
                        }
                        error != null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(24.dp),
                            ) {
                                Text(
                                    text = error,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        else -> {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }
            }

            // Top action bar: image info, Save, and X Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("support_image_viewer_close"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close image viewer",
                        tint = Color.White,
                    )
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = currentMsg.attachment?.fileName?.ifBlank { "Image" } ?: "Image",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} of ${images.size} · ${(scale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
                IconButton(
                    enabled = currentFile != null && !saving,
                    onClick = {
                        val file = currentFile ?: return@IconButton
                        val mime = currentMsg.attachment?.mimeType.orEmpty()
                        saving = true
                        scope.launch(Dispatchers.IO) {
                            val res = storageService.saveImageToGallery(file, mime)
                            withContext(Dispatchers.Main) {
                                saving = false
                                onFeedback(
                                    res.getOrElse { it.message ?: "Could not save image." },
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("support_image_viewer_save"),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Save image to device",
                            tint = Color.White,
                        )
                    }
                }
            }

            // Left / Right gallery arrows when multiple images exist
            if (images.size > 1) {
                if (pagerState.currentPage > 0) {
                    Surface(
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp)
                            .size(48.dp)
                            .testTag("support_image_viewer_prev"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Previous image",
                                tint = Color.White,
                            )
                        }
                    }
                }
                if (pagerState.currentPage < images.lastIndex) {
                    Surface(
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                            .size(48.dp)
                            .testTag("support_image_viewer_next"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Next image",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }

            // Bottom zoom controls + optional caption
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentMsg.text.isNotBlank()) {
                    Text(
                        text = currentMsg.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.14f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        IconButton(
                            onClick = {
                                scale = (scale - 0.5f).coerceIn(1f, 4f)
                                if (scale <= 1.02f) offset = Offset.Zero
                            },
                            modifier = Modifier.testTag("support_image_zoom_out"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomOut,
                                contentDescription = "Zoom out",
                                tint = Color.White,
                            )
                        }
                        TextButton(
                            onClick = ::resetZoom,
                            modifier = Modifier.testTag("support_image_zoom_reset"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Reset (${(scale * 100).toInt()}%)",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        IconButton(
                            onClick = { scale = (scale + 0.5f).coerceIn(1f, 4f) },
                            modifier = Modifier.testTag("support_image_zoom_in"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = "Zoom in",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

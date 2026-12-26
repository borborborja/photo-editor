package com.hinnka.mycamera.ui.gallery

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hinnka.mycamera.R
import com.hinnka.mycamera.gallery.GalleryManager
import com.hinnka.mycamera.ui.theme.AccentOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import java.io.File
import android.graphics.Bitmap
import android.net.Uri
import com.hinnka.mycamera.gallery.findBurstCover
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import com.hinnka.mycamera.gallery.MediaData
import com.hinnka.mycamera.viewmodel.GalleryViewModel
import kotlin.math.max
import kotlin.math.min
import com.hinnka.mycamera.ui.icons.AppIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BurstDetailScreen(
    viewModel: GalleryViewModel,
    photoId: String,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val photos by viewModel.photos.collectAsState()
    val photoData = photos.find { photo -> photo.id == photoId } ?: return
    var burstFiles by remember(photoId) { mutableStateOf<List<File>>(emptyList()) }
    var isLoading by remember(photoId) { mutableStateOf(true) }

    // Load burst files
    LaunchedEffect(photoId) {
        burstFiles = withContext(Dispatchers.IO) { GalleryManager.getBurstPhotos(context, photoId) }
        isLoading = false
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentOrange)
        }
        return
    }

    if (burstFiles.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_photos), color = Color.White)
        }
        LaunchedEffect(Unit) {
            onBack()
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { burstFiles.size })
    val currentFile = burstFiles.getOrNull(pagerState.currentPage)

    val mainPhotoFile = remember(photoId) { GalleryManager.getPhotoFile(context, photoId) }
    val refreshKey = viewModel.photoRefreshKeys[photoId] ?: 0L
    val cover by produceState<File?>(null, mainPhotoFile, burstFiles, refreshKey) {
        value = withContext(Dispatchers.IO) { findBurstCover(mainPhotoFile, burstFiles) }
    }
    val isMainPhoto = currentFile != null && currentFile == cover

    var showDeleteDialog by remember { mutableStateOf(false) }
    var isZoomed by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showExportAllDialog by remember { mutableStateOf(false) }
    var isSettingCover by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isSavingAll by remember { mutableStateOf(false) }
    val busy = isSaving || isSavingAll || isSettingCover || isDeleting

    fun export(frames: List<IndexedValue<File>>, all: Boolean) {
        if (busy || frames.isEmpty()) return
        isSavingAll = all
        isSaving = !all
        coroutineScope.launch {
            try {
                val success = viewModel.exportBurstFrames(photoData, frames)
                val message = when {
                    !success -> R.string.export_failed
                    all -> R.string.export_all_success
                    else -> R.string.export_success
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } finally {
                isSaving = false
                isSavingAll = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier,
                title = {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${burstFiles.size}",
                        color = Color.White
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.8f)
                )
            )
        },
        bottomBar = {
            Surface(
                color = Color.Black.copy(alpha = 0.8f),
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // 设为主图
                    IconButton(
                        enabled = !busy && currentFile != null && !isMainPhoto,
                        onClick = {
                            currentFile?.let { file ->
                                isSettingCover = true
                                viewModel.setMainBurstPhoto(photoData, file) { success ->
                                    isSettingCover = false
                                    val message = if (success) R.string.editor_burst_updated else R.string.editor_action_failed
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color.White.copy(alpha = 0.1f), CircleShape)
                    ) {
                        if (isSettingCover) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isMainPhoto) Icons.Default.Star else AppIcons.StarBorder,
                                contentDescription = stringResource(if (isMainPhoto) R.string.editor_burst_cover else R.string.editor_burst_select),
                                tint = if (isMainPhoto) AccentOrange else Color.White
                            )
                        }
                    }

                    // 导出
                    IconButton(
                        enabled = !busy && currentFile != null,
                        onClick = { currentFile?.let { showExportDialog = true } },
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color.White.copy(alpha = 0.1f), CircleShape)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = AccentOrange, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else Icon(
                            imageVector = AppIcons.Output,
                            contentDescription = stringResource(R.string.export),
                            tint = AccentOrange
                        )
                    }

                    // 导出全部
                    IconButton(
                        enabled = !busy,
                        onClick = { showExportAllDialog = true },
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color.White.copy(alpha = 0.1f), CircleShape)
                    ) {
                        if (isSavingAll) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                painterResource(R.drawable.ic_output_all),
                                contentDescription = stringResource(R.string.export_all),
                                tint = AccentOrange
                            )
                        }
                    }

                    // 删除
                    IconButton(
                        enabled = !busy && currentFile != null,
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color.Red.copy(alpha = 0.2f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete),
                            tint = Color.Red
                        )
                    }
                }
            }
        },
        containerColor = Color.Black,
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (burstFiles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.no_photos),
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 16.sp
                    )
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    key = { page -> if (page < burstFiles.size) burstFiles[page].absolutePath else page },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    userScrollEnabled = !isZoomed,
                    beyondViewportPageCount = 1
                ) { page ->
                    val photo = burstFiles.getOrNull(page)
                    if (photo != null) {
                        key(photo.absolutePath) {

                            var showOrigin by remember { mutableStateOf(false) }

                            Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        // 确认第一个手指按下，且当前只有一个指针
                                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                                        if (downEvent.type == PointerEventType.Press && downEvent.changes.size == 1) {
                                            val touchSlop = viewConfiguration.touchSlop
                                            val initialPosition = downEvent.changes[0].position
                                            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                            var upEvent: PointerEvent? = null
                                            var isMultiTouch = false
                                            var isMoved = false

                                            // 期间如果出现第二个手指，立即标志并退出
                                            withTimeoutOrNull(longPressTimeout) {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    if (event.changes.size > 1) {
                                                        isMultiTouch = true
                                                        break
                                                    }

                                                    val currentPosition = event.changes[0].position
                                                    if ((currentPosition - initialPosition).getDistance() > touchSlop) {
                                                        isMoved = true
                                                        break
                                                    }

                                                    if (event.type == PointerEventType.Release) {
                                                        upEvent = event
                                                        break
                                                    }
                                                }
                                            }

                                            // 如果不是多指操作，才根据结果执行逻辑
                                            if (!isMultiTouch && !isMoved) {
                                                if (upEvent == null) {
                                                    // 确认为长按
                                                    showOrigin = true
                                                    // 继续监控直到手指抬起，或者变成多指（开始缩放）
                                                    while (true) {
                                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                                        if (event.type == PointerEventType.Release || event.changes.size > 1) {
                                                            break
                                                        }
                                                    }
                                                    showOrigin = false
                                                }
                                            }
                                        }
                                    }
                                }
                            }) {
                                ZoomableImage(
                                    photo = photoData,
                                    photoFile = photo,
                                    showOrigin = showOrigin,
                                    isActive = page == pagerState.currentPage,
                                    viewModel = viewModel,
                                    onZoomChange = { zoomed ->
                                        if (page == pagerState.currentPage) {
                                            isZoomed = zoomed
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = !isZoomed) {
                    val lazyListState = rememberLazyListState()

                    LaunchedEffect(pagerState.currentPage) {
                        lazyListState.animateScrollToItem(max(0, pagerState.currentPage - 2))
                    }

                    LazyRow(
                        state = lazyListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(burstFiles) { index, file ->
                            val isSelected = pagerState.currentPage == index
                            val isThisMainPhoto = file == cover
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 0.dp,
                                        color = if (isSelected) AccentOrange else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    }
                            ) {
                                AsyncImage(
                                    model = file,
                                    contentDescription = stringResource(R.string.editor_burst_number, index + 1, burstFiles.size),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isThisMainPhoto) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = stringResource(R.string.editor_burst_cover),
                                        tint = AccentOrange,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 删除确认对话框
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.delete)) },
            text = {
                Text(stringResource(R.string.delete_confirm))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        val target = currentFile ?: return@TextButton
                        isDeleting = true
                        coroutineScope.launch {
                            try {
                                if (withContext(Dispatchers.IO) { target.delete() }) {
                                    burstFiles = burstFiles - target
                                    if (burstFiles.isEmpty()) viewModel.loadPhotos()
                                } else {
                                    Toast.makeText(context, R.string.editor_action_failed, Toast.LENGTH_SHORT).show()
                                }
                            } finally {
                                isDeleting = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.delete), color = Color.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            containerColor = Color(0xFF2D2D2D),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }

    // 导出确认对话框
    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.export)) },
            text = {
                Text(stringResource(R.string.export_confirm))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportDialog = false
                        currentFile?.let { export(listOf(IndexedValue(pagerState.currentPage, it)), all = false) }
                    }
                ) {
                    Text(stringResource(R.string.export), color = AccentOrange)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            containerColor = Color(0xFF2D2D2D),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }

    // 导出全部确认对话框
    if (showExportAllDialog) {
        AlertDialog(
            onDismissRequest = { showExportAllDialog = false },
            title = { Text(stringResource(R.string.export_all)) },
            text = {
                Text(stringResource(R.string.export_all_confirm))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportAllDialog = false
                        export(burstFiles.withIndex().toList(), all = true)
                    }
                ) {
                    Text(stringResource(R.string.export_all), color = AccentOrange)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportAllDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            containerColor = Color(0xFF2D2D2D),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }
}

/**
 * 可缩放的图片组件
 * 使用 Telephoto 库支持大尺寸图片查看
 */
@Composable
private fun ZoomableImage(
    photo: MediaData,
    photoFile: File,
    showOrigin: Boolean,
    isActive: Boolean,
    viewModel: GalleryViewModel,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var isLoading by remember { mutableStateOf(true) }
    val maxZoom = (min(photo.width, photo.height) / 300f).coerceIn(1f, 16f)
    val zoomableState = rememberZoomableImageState(
        zoomableState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = maxZoom))
    )

    LaunchedEffect(zoomableState.zoomableState.zoomFraction) {
        onZoomChange((zoomableState.zoomableState.zoomFraction ?: 0f) > 0.01f)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        var bitmap by remember(photoFile) { mutableStateOf<Bitmap?>(null) }
        var retry by remember(photoFile) { mutableIntStateOf(0) }
        val refreshKey = viewModel.photoRefreshKeys[photo.id] ?: 0L

        LaunchedEffect(photo.id, photo.metadata, showOrigin, refreshKey, photoFile, isActive, retry) {
            isLoading = bitmap == null
            val edge = if (isActive) 4096 else 1440
            bitmap = try {
                val frame = withContext(Dispatchers.IO) {
                    GalleryManager.loadBitmap(context, Uri.fromFile(photoFile), maxEdge = edge)
                }
                frame?.let {
                    viewModel.getPreviewBitmap(photo, showOrigin = showOrigin, bitmap = it, ignoreDenoise = !isActive, maxEdge = edge)
                }
            } catch (_: OutOfMemoryError) {
                null
            }
            isLoading = false
        }

        if (bitmap != null) {
            val imageModel = remember(photo.id, bitmap) {
                ImageRequest.Builder(context)
                    .data(bitmap)
                    .crossfade(false)
                    .build()
            }

            ZoomableAsyncImage(
                model = imageModel,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Fit,
                state = zoomableState,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isLoading) {
            CircularProgressIndicator(
                color = AccentOrange,
                modifier = Modifier.size(48.dp)
            )
        } else if (bitmap == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.refresh_failed), color = Color.White)
                TextButton(onClick = { retry++ }) {
                    Text(stringResource(R.string.depth_model_retry), color = AccentOrange)
                }
            }
        }
    }
}

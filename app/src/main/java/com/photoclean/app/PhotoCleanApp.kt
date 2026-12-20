package com.photoclean.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.photoclean.app.model.Stage
import com.photoclean.app.ui.components.StepBar
import com.photoclean.app.ui.screens.ProDialog
import com.photoclean.app.ui.screens.ReceiptScreen
import com.photoclean.app.ui.screens.ScanHomeScreen
import com.photoclean.app.ui.screens.SwipeReviewScreen
import com.photoclean.app.ui.screens.TrashConfirmScreen
import com.photoclean.app.ui.theme.LocalPalette
import com.photoclean.app.ui.theme.PhotoCleanTheme
import com.photoclean.app.util.MediaPermissions
import kotlinx.coroutines.launch

@Composable
fun PhotoCleanApp(vm: MainViewModel = viewModel()) {
    PhotoCleanTheme {
        PhotoCleanRoot(vm)
    }
}

@Composable
private fun PhotoCleanRoot(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showPro by remember { mutableStateOf(false) }

    // ViewModel 이벤트 → 스낵바
    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            scope.launch { snackbarHostState.showSnackbar(message) }
        }
    }

    // ---- 권한 상태 (화면에 돌아올 때마다 새로 확인) ----
    var permTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val hasFull = remember(permTick) { MediaPermissions.hasFullAccess(context) }
    val hasPartial = remember(permTick) { MediaPermissions.hasPartialAccess(context) }
    val hasAny = hasFull || hasPartial

    var scanAfterPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permTick++
        val anyGranted = result.values.any { it }
        if (anyGranted) {
            if (scanAfterPermission || state.analysis == null) {
                scanAfterPermission = false
                vm.scan()
            }
        } else {
            scanAfterPermission = false
            vm.emitEvent("사진을 살펴보려면 사진 읽기 권한이 필요해요.")
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) vm.importUris(uris)
    }

    // 권한이 있고 아직 스캔 결과가 없으면 자동으로 한 번 스캔한다. (실패 시 무한 재시도 방지용 플래그)
    var autoScanned by remember { mutableStateOf(false) }
    LaunchedEffect(state.analysis != null) {
        if (state.analysis != null) autoScanned = false
    }
    LaunchedEffect(hasAny, state.analysis == null, state.scanning) {
        if (!autoScanned && hasAny && state.analysis == null && !state.scanning) {
            autoScanned = true
            vm.scan()
        }
    }

    val requestPermission: () -> Unit = {
        scanAfterPermission = true
        try {
            permissionLauncher.launch(MediaPermissions.runtimePermissions())
        } catch (e: Exception) {
            scanAfterPermission = false
            vm.emitEvent("권한 요청 화면을 열지 못했어요.")
        }
    }

    val pickPhotos: () -> Unit = {
        try {
            pickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        } catch (e: Exception) {
            vm.emitEvent("사진 선택 화면을 열지 못했어요.")
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = p.bg,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(p.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "포",
                            color = p.onAccent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("포토클린", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = p.ink)
                    Spacer(Modifier.width(6.dp))
                    Text("v1.0", fontSize = 11.sp, color = p.ink2)
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.card2)
                            .border(1.dp, p.line, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("광고 0 · 서버 0", fontSize = 11.sp, color = p.ink2)
                    }
                }
                Spacer(Modifier.height(8.dp))
                StepBar(state = state, onSelect = { stage -> vm.goToStage(stage) })
            }
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .navigationBarsPadding()
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "정식 버전 9,900원 1회 · 구독 없음",
                    fontSize = 11.5.sp,
                    color = p.ink2
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            when (state.stage) {
                Stage.SCAN -> ScanHomeScreen(
                    state = state,
                    hasFullAccess = hasFull,
                    hasPartialAccess = hasPartial,
                    hasAnyAccess = hasAny,
                    onRequestPermission = requestPermission,
                    onPickPhotos = pickPhotos,
                    onScan = { vm.scan() },
                    onStartReview = { category -> vm.startReview(category) }
                )

                Stage.SWIPE -> SwipeReviewScreen(
                    state = state,
                    onDecide = { decision, targetId -> vm.decide(decision, targetId) },
                    onUndo = { vm.undo() },
                    onClearFilter = { vm.clearFilter() },
                    onGoTrash = { vm.goTrash() },
                    onBackToScan = { vm.goToStage(Stage.SCAN) },
                    onBulkTrashSelected = { ids -> vm.trashItems(ids) },
                    onOpenPro = { showPro = true }
                )

                Stage.TRASH -> TrashConfirmScreen(
                    state = state,
                    safeDelete = vm.safeDelete,
                    onRestoreItem = { id -> vm.restoreItem(id) },
                    onRestoreAll = { vm.restoreAll() },
                    onBackToSwipe = { vm.goToStage(Stage.SWIPE) },
                    onTrashConfirmed = { permanentlyDeleted -> vm.onTrashConfirmed(permanentlyDeleted) },
                    onMessage = { message -> vm.emitEvent(message) }
                )

                Stage.RECEIPT -> ReceiptScreen(
                    state = state,
                    safeDelete = vm.safeDelete,
                    onEmptyConfirmed = { vm.onEmptyConfirmed() },
                    onGoTrash = { vm.goTrash() },
                    onRestart = { vm.resetSession() },
                    onExportReport = { vm.exportReport(context) },
                    onOpenPro = { showPro = true },
                    onMessage = { message -> vm.emitEvent(message) }
                )
            }
        }
    }

    if (showPro) {
        ProDialog(
            isPro = state.isPro,
            onDismiss = { showPro = false },
            onPurchase = {
                if (activity != null) {
                    vm.launchPurchase(activity)
                } else {
                    vm.emitEvent("결제는 Play 스토어에서 설치한 앱에서만 진행할 수 있어요.")
                }
            },
            onRestore = {
                vm.refreshPurchases()
                vm.emitEvent("구매 내역을 확인하고 있어요…")
            }
        )
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

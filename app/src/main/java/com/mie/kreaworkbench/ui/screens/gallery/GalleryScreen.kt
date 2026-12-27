package com.mie.kreaworkbench.ui.screens.gallery

import android.app.Application
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.mie.kreaworkbench.KreaApp
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.ui.locale.str
import com.mie.kreaworkbench.data.db.ImageRow
import com.mie.kreaworkbench.ui.components.CacheManagementSheet
import com.mie.kreaworkbench.ui.components.GlassAlertDialog
import com.mie.kreaworkbench.ui.components.GlassDanger
import com.mie.kreaworkbench.ui.components.ImmersiveGlassFallback
import com.mie.kreaworkbench.ui.components.ImmersiveInk
import com.mie.kreaworkbench.ui.components.ImmersiveInkMuted
import com.mie.kreaworkbench.ui.components.LocalOverPhoto
import com.mie.kreaworkbench.ui.components.ImmersiveShadow
import com.mie.kreaworkbench.ui.components.LargeBarScaffold
import com.mie.kreaworkbench.ui.theme.solidSkin
import com.mie.kreaworkbench.ui.theme.pageBackground
import com.mie.kreaworkbench.ui.components.LocalToaster
import com.mie.kreaworkbench.ui.components.glassChipColors
import com.mie.kreaworkbench.ui.components.hazeSourceIfEnabled
import com.mie.kreaworkbench.ui.components.notify
import com.mie.kreaworkbench.ui.motion.pressScale
import com.mie.kreaworkbench.ui.motion.sharedImage
import com.mie.kreaworkbench.ui.motion.thumbRequest
import com.mie.kreaworkbench.ui.screens.gen.VideoThumbCell
import com.mie.kreaworkbench.util.SaveOutcome
import com.mie.kreaworkbench.util.persistDelete
import com.mie.kreaworkbench.util.saveImageIfNeeded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class GalleryModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as KreaApp).container
    var images by mutableStateOf<List<ImageRow>>(emptyList())
    var message by mutableStateOf("")

    /** 当前列表里还存在的行 id（选中态收敛用，round18）。 */
    val imagesIds: Set<Long> get() = images.mapTo(HashSet(images.size)) { it.id }

    init {
        viewModelScope.launch {
            safeReload()
            c.engine.revision.collect { safeReload() }
        }
    }

    /**
     * round19：收集器里必须就地吃掉异常。
     * `viewModelScope` 没有 CoroutineExceptionHandler，`reload()` 抛出的任何异常都会直接终结进程
     * ——上一轮真机就是这么死的（崩溃落在 CustomModel.reload 那条收集器上，而图库这边的
     * delete/save 明明都兜过底，唯独漏了收集器这条主路径）。
     */
    private suspend fun safeReload() {
        try {
            reload()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.e(TAG, "reload failed", t)
        }
    }

    suspend fun reload() {
        // 整个读取留在 IO 上（round18）：以前 withContext 只包住 db.images() 的返回，
        // 调用方在主线程上等这次切换；列表一大就卡。
        val loaded = withContext(Dispatchers.IO) {
            // 文本结果不进画廊（在生成页/查看页展示）；视频与图片都要求本地文件在
            c.db.images().filter { it.kind != "text" && File(it.localPath).exists() }
        }
        images = loaded
    }

    fun save(ids: List<Long>, toast: (String) -> Unit, done: () -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            var already = 0
            var saved = 0
            var failed = ""
            // viewModelScope 没有异常处理器：这里任何未捕获异常 = 整个进程闪退。
            // round18 真机就是这条路径上抛 CursorWindow 异常直接崩的，所以全兜底。
            try {
                withContext(Dispatchers.IO) {
                    ids.mapNotNull { c.db.image(it) }.forEach { row ->
                        when (val outcome = saveImageIfNeeded(app, row)) {
                            SaveOutcome.Already -> already++
                            is SaveOutcome.Saved -> {
                                c.db.markSaved(row.id, outcome.uri)
                                saved++
                            }
                            is SaveOutcome.Failed -> if (failed.isBlank()) failed = outcome.message
                        }
                    }
                }
                reload()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                failed = t.message ?: t.javaClass.simpleName
                Log.e(TAG, "save failed", t)
            }
            toast(
                when {
                    failed.isNotBlank() && saved == 0 && already == 0 -> failed
                    already > 0 && saved == 0 -> app.str(R.string.already_saved)
                    else -> app.str(R.string.saved_to_gallery)
                },
            )
            done()
        }
    }

    /**
     * 收藏/取消收藏（round34）：写一行库 + 就地改内存列表。
     * 不 bump revision——收藏不需要唤醒任何全表读观察者；查看页里的收藏才 bump（那里要同步图库）。
     */
    fun setFavorite(id: Long, favorite: Boolean) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { c.db.setFavorite(id, favorite) }
                images = images.map { if (it.id == id) it.copy(favorite = favorite) else it }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "setFavorite failed", t)
            }
        }
    }

    fun delete(ids: List<Long>, toast: (String) -> Unit, done: () -> Unit) {
        val app = getApplication<KreaApp>()
        viewModelScope.launch {
            var failure = ""
            try {
                val rows = withContext(Dispatchers.IO) { ids.mapNotNull { c.db.image(it) } }
                // round19：整批删完、写操作全部落地之后，才 bump 一次 revision。
                // round18 是「删第 1 张就 bump」——bump 把两个观察者的全表读叫起来之后，
                // 第 2~5 张还在写库，读游标与写事务在同一连接上并发，正是本轮真机崩溃的时序。
                // 现在批量删除期间不再唤醒任何读观察者，这个最坏窗口从源头消失。
                //
                // round19b：删除只动手机本地。直连 ComfyUI 之后远端删除本来就是空操作
                // （见 ComfyApi 老注释「ComfyUI 没有删文件接口」），弹窗里的服务器选项已下线，
                // 这里不再有任何「服务端失败」分支。
                rows.forEach { row -> persistDelete(app, row, bumpRevision = false) }
                c.engine.revision.update { it + 1 }
            } catch (t: Throwable) {
                // 删不掉就报出来，不能把整个 App 带走
                if (t is CancellationException) throw t
                failure = t.message ?: t.javaClass.simpleName
                Log.e(TAG, "delete failed", t)
            }
            try {
                reload()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (failure.isBlank()) failure = t.message ?: t.javaClass.simpleName
                Log.e(TAG, "reload after delete failed", t)
            }
            if (failure.isNotBlank()) toast(app.str(R.string.err_delete_failed, failure))
            done()
        }
    }
}

private const val TAG = "kwb-gallery"

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(onBack: () -> Unit, onOpen: (List<Long>, Int) -> Unit, vm: GalleryModel = viewModel()) {
    // r45：多选集合进 rememberSaveable——旋转重建后选中不丢
    var selected by rememberSaveable(stateSaver = listSaver<Set<Long>, Long>(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(setOf<Long>()) }
    var confirm by remember { mutableStateOf(false) }
    var cache by remember { mutableStateOf(false) }
    val selecting = selected.isNotEmpty()
    // 四档分类：全部 / 图片 / 视频 / 收藏（round34）；文本行本来就不进画廊
    var filter by rememberSaveable { mutableStateOf("all") }
    val filtered = remember(vm.images, filter) {
        when (filter) {
            "image" -> vm.images.filter { it.kind == "image" }
            "video" -> vm.images.filter { it.kind == "video" }
            "fav" -> vm.images.filter { it.favorite }
            else -> vm.images
        }
    }
    val ctx = LocalContext.current
    val groups = remember(filtered, ctx) {
        filtered.groupBy { dayLabel(it.createdAt, ctx) }.toList()
    }
    val listState = rememberLazyListState()
    val groupSizes = remember(groups) { groups.map { it.second.size } }
    val headerIndices = remember(groupSizes) { galleryGroupHeaderIndices(groupSizes) }
    val toaster = LocalToaster.current
    val layoutDirection = LocalLayoutDirection.current
    // 列表与选中态同步（round18）：删除、缓存淘汰、引擎重下都会让行从列表里消失，
    // 而 selected 只在 done() 里整体清空。中间的窗口里标题「已选 N」和保存/删除按钮
    // 拿到的都是已经不存在的 id。这里按当前列表收敛一次。
    LaunchedEffect(vm.images) {
        if (selected.isNotEmpty()) selected = selected.filterTo(HashSet()) { it in vm.imagesIds }
    }
    BackHandler(enabled = selecting) { selected = emptySet() }
    Box(Modifier.fillMaxSize()) {
        // r27.2：共享背景已提到 AppNav 根，图库不再自己挂一份（那样每次进入都会先空一下再解码）。
        // 这里只留深色遮罩：把根背景压暗，白字和玻璃顶栏才站得住；没图时底下就是根背景的兜底渐变。
        // r46：经典主题换实心页底（白字体系随之跟主题）。
        Box(Modifier.fillMaxSize().background(if (solidSkin()) pageBackground() else Color.Black.copy(alpha = 0.62f)))
        LargeBarScaffold(
            title = if (selecting) stringResource(R.string.gallery_selected, selected.size) else stringResource(R.string.title_gallery),
            onBack = { if (selecting) selected = emptySet() else onBack() },
            blur = true,
            immersive = true,
            actions = {
                if (!selecting) {
                    TextButton(
                        onClick = { cache = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = ImmersiveInk),
                    ) { Text(stringResource(R.string.cache_title)) }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize()) {
                // 分类条（direct12）：全部 / 图片 / 视频，rememberSaveable 记住本次会话的选择
                Row(
                    Modifier.fillMaxWidth().padding(
                        start = padding.calculateStartPadding(layoutDirection) + 12.dp,
                        end = padding.calculateEndPadding(layoutDirection) + 12.dp,
                        top = padding.calculateTopPadding() + 4.dp,
                        bottom = 4.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text(stringResource(R.string.label_all)) }, colors = glassChipColors())
                    FilterChip(selected = filter == "image", onClick = { filter = "image" }, label = { Text(stringResource(R.string.label_images)) }, colors = glassChipColors())
                    FilterChip(selected = filter == "video", onClick = { filter = "video" }, label = { Text(stringResource(R.string.label_videos)) }, colors = glassChipColors())
                    FilterChip(selected = filter == "fav", onClick = { filter = "fav" }, label = { Text(stringResource(R.string.label_favorites)) }, colors = glassChipColors())
                }
                Box(Modifier.weight(1f).fillMaxSize()) {
                AnimatedContent(
                    targetState = filtered.isEmpty(),
                    label = "gallery-body",
                    modifier = Modifier.fillMaxSize(),
                ) { empty ->
                    if (empty) {
                        Text(
                            if (filter == "fav") stringResource(R.string.gallery_empty_favorites) else stringResource(R.string.gallery_empty),
                            modifier = Modifier.padding(20.dp),
                            color = ImmersiveInkMuted,
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().hazeSourceIfEnabled(),
                            contentPadding = PaddingValues(
                                start = padding.calculateStartPadding(layoutDirection) + 12.dp,
                                // r74：右侧让出日期圆点条热区，避免抢走右列爱心点击
                                end = padding.calculateEndPadding(layoutDirection) + 40.dp,
                                top = 4.dp,
                                bottom = padding.calculateBottomPadding() + if (selecting) 96.dp else 24.dp,
                            ),
                        ) {
                            groups.forEach { (label, rows) ->
                                item(key = "h-$label") {
                                    Text(
                                        label,
                                        color = ImmersiveInk,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.titleSmall.copy(shadow = ImmersiveShadow),
                                        modifier = Modifier.animateItem().padding(vertical = 8.dp),
                                    )
                                }
                                rows.chunked(3).forEach { chunk ->
                                    item(key = "r-${chunk.first().id}") {
                                        Row(Modifier.fillMaxWidth().animateItem()) {
                                            chunk.forEach { img ->
                                                val flat = filtered
                                                val index = flat.indexOfFirst { it.id == img.id }
                                                Cell(
                                                    img,
                                                    selecting,
                                                    img.id in selected,
                                                    Modifier.weight(1f),
                                                    onClick = {
                                                        if (selecting) {
                                                            selected = if (img.id in selected) selected - img.id else selected + img.id
                                                        } else {
                                                            onOpen(flat.map { it.id }, index)
                                                        }
                                                    },
                                                    onLong = { selected = selected + img.id },
                                                    onFavorite = { vm.setFavorite(img.id, !img.favorite) },
                                                )
                                            }
                                            repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(8.dp)) }
                        }
                    }
                }
                if (!filtered.isEmpty() && groups.size > 1 && !selecting) {
                    GalleryDateRail(
                        labels = groups.map { it.first },
                        counts = groupSizes,
                        listState = listState,
                        headerIndices = headerIndices,
                    )
                }
                }
            }
        }
        // 只在有选中项时才组合工具栏：HorizontalFloatingToolbar 的折叠态仍会留一个空胶囊。
        AnimatedVisibility(
            visible = selecting,
            enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
        ) {
            HorizontalFloatingToolbar(
                expanded = true,
                // r27：深色玻璃胶囊，白字白图标；浅色主题下也不会出现"浅底白字"
                colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                    toolbarContainerColor = ImmersiveGlassFallback,
                    toolbarContentColor = ImmersiveInk,
                ),
            ) {
                TextButton(
                    onClick = {
                        vm.save(selected.toList(), { notify(toaster, ctx, it) }) { selected = emptySet() }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ImmersiveInk),
                ) {
                    Icon(Lucide.Download, null, modifier = Modifier.padding(end = 4.dp), tint = ImmersiveInk)
                    Text(stringResource(R.string.action_save_album))
                }
                TextButton(
                    onClick = { confirm = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = ImmersiveInk),
                ) {
                    Icon(Lucide.Trash2, null, modifier = Modifier.padding(end = 4.dp), tint = ImmersiveInk)
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    }
    if (cache) CacheManagementSheet(onDismiss = { cache = false })
    if (confirm) {
        // round19b：弹窗不再问「是否同时删除服务器上的文件」。直连 ComfyUI 之后手机端根本没有
        // 删除远端资源的能力（ComfyApi.deleteRemoteImage 一直是个空实现），那个勾选框纯属历史遗留。
        // 现在只做一次确认，并说清这一批要删几个文件。
        GlassAlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.gallery_delete_title)) },
            text = { Text(stringResource(R.string.gallery_delete_body, selected.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.delete(selected.toList(), { notify(toaster, ctx, it) }) {
                        selected = emptySet()
                    }
                }) { Text(stringResource(R.string.action_delete), color = GlassDanger) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Cell(
    img: ImageRow,
    selecting: Boolean,
    checked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLong: () -> Unit,
    onFavorite: () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    // 格子里的爱心/勾选直接压在缩略图上：经典主题里也保持白（压图白字），不跟主题。
    CompositionLocalProvider(LocalOverPhoto provides true) {
    Box(
        modifier
            .pressScale(press)
            .padding(3.dp)
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .sharedImage("gal_img_${img.id}")
            .combinedClickable(
                interactionSource = press,
                indication = null,
                onClick = onClick,
                onLongClick = onLong,
            ),
    ) {
        if (img.kind == "video") {
            // 视频格：首帧缩略图 + 播放图标 + 时长角标
            VideoThumbCell(img)
        } else {
            AsyncImage(
                model = thumbRequest(LocalContext.current, File(img.localPath), img.id),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!selecting) {
            // 收藏爱心（round34）：右上角暗底小圆片，沿用查看页玻璃条的深色玻璃语言；
            // 收藏后换暖红，空心/实心两态，不弹窗
            IconButton(
                onClick = onFavorite,
                modifier = Modifier.align(Alignment.TopEnd).size(36.dp),
            ) {
                Icon(
                    Lucide.Heart,
                    contentDescription = stringResource(if (img.favorite) R.string.gallery_fav_remove else R.string.gallery_fav_add),
                    tint = if (img.favorite) GlassDanger else ImmersiveInk,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(6.dp),
                )
            }
        }
        if (selecting) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onClick() },
                // 亮图缩略图上也要看得清：白底 + 黑勾
                colors = CheckboxDefaults.colors(
                    checkedColor = ImmersiveInk,
                    checkmarkColor = Color.Black,
                    uncheckedColor = ImmersiveInk,
                ),
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
    }
}

private fun dayLabel(ms: Long, context: Context): String {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (date) {
        today -> context.str(R.string.gallery_today)
        today.minusDays(1) -> context.str(R.string.gallery_yesterday)
        else -> date.toString()
    }
}

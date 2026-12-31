@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mie.kreaworkbench.ui.screens.custom
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronUp

import android.content.res.Configuration
import android.net.Uri
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Video
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.workflows.LoraEntry
import com.mie.kreaworkbench.data.workflows.ImportedWorkflowMeta
import com.mie.kreaworkbench.data.workflows.Specs
import com.mie.kreaworkbench.data.workflows.VIDEO_SIZE_720P
import com.mie.kreaworkbench.data.workflows.VIDEO_SIZE_SOURCE
import com.mie.kreaworkbench.data.workflows.RESOLUTION_ASPECT_LABELS
import com.mie.kreaworkbench.data.workflows.clampResolutionMegapixels
import com.mie.kreaworkbench.data.workflows.clampResolutionMultiple
import com.mie.kreaworkbench.data.workflows.officialResolutionSize
import com.mie.kreaworkbench.data.workflows.parseSizeLiteral
import com.mie.kreaworkbench.data.workflows.isTextToImageWorkflow
import com.mie.kreaworkbench.data.workflows.isUsableLoraFile
import com.mie.kreaworkbench.data.workflows.loraSlotNumber
import com.mie.kreaworkbench.data.workflows.loraStrengthKey
import com.mie.kreaworkbench.data.workflows.loraTriggerKey
import com.mie.kreaworkbench.data.workflows.sanitizeLoraTriggerInput
import com.mie.kreaworkbench.data.workflows.shownHelp
import com.mie.kreaworkbench.data.workflows.videoSourceWarnLimit
import com.mie.kreaworkbench.ui.components.CompactMenuField
import com.mie.kreaworkbench.ui.components.CompactTextField
import com.mie.kreaworkbench.ui.components.GlassDanger
import com.mie.kreaworkbench.ui.components.ImmersiveHairline
import com.mie.kreaworkbench.ui.components.ImmersiveInk
import com.mie.kreaworkbench.ui.components.ImmersiveInkMuted
import com.mie.kreaworkbench.ui.components.ImmersiveShadow
import com.mie.kreaworkbench.ui.components.LocalGlassChrome
import com.mie.kreaworkbench.ui.components.PromptField
import com.mie.kreaworkbench.ui.components.glassChipColors
import com.mie.kreaworkbench.ui.components.glassSliderColors
import com.mie.kreaworkbench.ui.components.glassSwitchColors
import com.mie.kreaworkbench.ui.components.glassTextFieldColors
import com.mie.kreaworkbench.ui.locale.knownText
import com.mie.kreaworkbench.ui.locale.workflowLabel
import com.mie.kreaworkbench.util.VIDEO_WARN_BYTES
import com.mie.kreaworkbench.util.VideoThumb
import com.mie.kreaworkbench.util.formatBytes
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/**
 * 生成页（CustomScreen）与设置页（ModelsScreen）共用的 spec 控件，禁止复制两份。
 * 生成分工：生成页渲染 text/prompt_pool/image_sizes/int_random/file:image，
 * 设置页渲染 model/select/int/float/bool——类型分支在同一份代码里，页面只按 type 过滤。
 */

/** 单个 spec 的控件。onPickAlbum / onPickGallerySheet 由页面提供（file:image 用）；
 *  onPickVideo / onPickVideoGallery 同理（file:video 用，round17），默认空实现，现有调用点不用改。
 *  belowMainPrompt 传给主提示词（mainPromptKey() 命中的 prompt_pool）行，用于挂抽卡共享筛选。
 *  cardTitle 与字段标签相同时不画小号标签（卡片标题已经是这几个字）。 */
@Composable
fun SpecRow(
    vm: CustomModel,
    spec: JSONObject,
    onPickAlbum: () -> Unit,
    onPickGallerySheet: () -> Unit,
    belowMainPrompt: (@Composable () -> Unit)? = null,
    @StringRes cardTitle: Int? = null,
    onPickVideo: () -> Unit = {},
    onPickVideoGallery: () -> Unit = {},
    allowDraw: Boolean = false,
    /** r62：显示用标题覆盖（「编辑提示词」多框时传「正向提示词」/ 友好标签 /「提示词」）。 */
    titleOverride: String? = null,
    inlineBatch: (@Composable () -> Unit)? = null,
) {
    val key = Specs.key(spec)
    val type = Specs.type(spec)
    val scheme = MaterialTheme.colorScheme
    // 玻璃卡里（LocalGlassChrome = true）文字走首页那套白字：主标签纯白、副文浅白。
    // 非玻璃（SpecRow 的默认用法）仍旧读主题色，不能改成永远白字。
    val glassy = LocalGlassChrome.current
    val labelInk = if (glassy) ImmersiveInk else scheme.onSurface
    val metaInk = if (glassy) ImmersiveInkMuted else scheme.onSurfaceVariant
    // 警告小字：玻璃上用浅红（和弹窗里的危险色同一支），深底上才看得清
    val errInk = if (glassy) GlassDanger else scheme.error
    val rawLabel = Specs.label(spec)
    // r60：主标签字段名优先——旧定义里「节点标题 · 字段」痕迹（node_title 存盘已剥）在显示层还原成字段名，
    // 用户改名的短名原样显示；与导入页共用 Specs.displayFieldLabel
    val label = titleOverride ?: knownText(Specs.displayFieldLabel(rawLabel, Specs.field(spec), Specs.nodeTitle(spec)))
    // 提示词卡里的主提示词不再重复显示字段名（导入时自动生成的「节点标题 · prompt」之类），与 Krea2 一致只留卡片标题
    val isMainPrompt = (type == "text" || type == "prompt_pool") && key == vm.mainPromptKey()
    val showLabel = when {
        titleOverride != null -> true
        cardTitle == null -> true
        cardTitle == R.string.label_prompt && isMainPrompt -> false
        cardTitle == R.string.label_seed && type == "int_random" -> false
        inlineBatch != null -> false
        else -> rawLabel != stringZh(cardTitle)
    }
    val sharedFilter = vm.usesSharedFilter(spec)
    // LoRA 单加载器（round16）：model spec 命中的开关；非 model / 非 LoRA 加载器为 null
    val loraEntry = if (type == "model") vm.loraEntryForSpec(spec) else null
    val loraOn = loraEntry?.let { vm.loraOn[it.key] ?: it.defaultOn } ?: true
    val loraDim = loraEntry != null && !loraOn
    val loraCd = if (loraEntry != null) stringResource(R.string.lora_toggle_cd) else ""
    // 模型类 spec 不显示说明（旧定义里每个模型都带同一句 wf_help_model，重复占位）
    val helpRaw = if (type == "model") "" else shownHelp(spec, vm.outputKind)
    val help = if (compactHint(helpRaw)) knownText(helpRaw) else ""
    // 抽卡只在文生图、且当前库有条目时出现。判定只走 isTextToImageWorkflow。
    val hasLib by vm.hasPromptLibrary.collectAsState()
    val drawOk = allowDraw && hasLib && isTextToImageWorkflow(vm.outputKind, vm.specs)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        // model 行不依赖 showLabel（round16：模型卡的 cardTitle 为 null 本来就显示标签）；
        // LoRA 单加载器在标签行右侧放开关
        if (showLabel || type == "model") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = labelInk)
                Spacer(Modifier.weight(1f))
                if (loraEntry != null) {
                    Switch(
                        checked = loraOn,
                        onCheckedChange = { vm.setLoraOn(loraEntry.key, it) },
                        modifier = Modifier.semantics { contentDescription = loraCd },
                        colors = specSwitchColors(),
                    )
                }
            }
        }
        if (help.isNotBlank()) {
            Text(help, fontSize = 11.sp, color = metaInk)
        }
        Spacer(Modifier.height(6.dp))
        when (type) {
            "text", "prompt_pool" -> {
                val fill = stringResource(R.string.fill_field, knownText(rawLabel))
                PromptField(
                    value = vm.textValues[key].orEmpty(),
                    onValueChange = {
                        vm.setText(key, it, Specs.maxChars(spec))
                        vm.persist()
                    },
                    placeholder = Specs.defaultText(spec).ifBlank { fill },
                )
                if (drawOk) {
                    // 与底部「生成」按钮同规格（整行宽、56dp 高、16dp 圆角），Outlined 样式区分主次
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { vm.draw(key) },
                        enabled = vm.drawingKey.isEmpty(),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            if (vm.drawingKey == key) stringResource(R.string.state_drawing) else stringResource(R.string.action_draw),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.primary,
                        )
                    }
                    // 备选数小字（round11）：该槽实际生效筛选下的池大小——prompt_pool 槽=共享筛选后，
                    // text 槽=全库（与抽卡按槽型分流一致）；不含被冷却冻结的卡，数字不随抽卡跳动。
                    // null=尚未算出，不显示避免闪 0。与 help 行同风格（11sp / onSurfaceVariant）
                    val poolSize = (if (sharedFilter) vm.drawPoolSize else vm.libraryPoolSize).collectAsState()
                    poolSize.value?.let { n ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            pluralStringResource(R.plurals.draw_pool_count, n, n),
                            fontSize = 11.sp,
                            color = metaInk,
                        )
                    }
                }
                // r14fix3：原条件要求 type=="prompt_pool"，主提示词是 text 型（如 Qwen 的
                // TextEncodeQwenImage21.prompt）时筛选框不出；现在主提示词槽不论类型都挂
                if (drawOk && belowMainPrompt != null && isMainPrompt && sharedFilter) {
                    // 抽卡按钮（56dp）与筛选行（40dp）之间留正常间距，此前 0 间距贴死视觉上重叠
                    Spacer(Modifier.height(12.dp))
                    belowMainPrompt()
                }
            }
            "select" -> {
                // 选项三级来源：①kwb_combo 在线实时 → ②definition 的 choices → ③无选项时退化为
                // 可编辑输入框（round13 第 4 项：不再退成只读文本）
                val online = vm.comboChoices[key].orEmpty()
                val fromDef = Specs.choices(spec)
                val choices = when {
                    online.isNotEmpty() -> online.map { it to it }
                    fromDef.isNotEmpty() -> fromDef
                    else -> emptyList()
                }
                val value = vm.textValues[key].orEmpty()
                val labels = choices.map { it.first }
                val idx = choices.indexOfFirst { it.second == value }
                val please = stringResource(R.string.please_select)
                val shown = when {
                    idx >= 0 -> labels[idx]
                    choices.isEmpty() -> value.ifBlank { please }
                    else -> please
                }
                if (choices.isEmpty()) {
                    // 选项拿不到（/object_info 失败且 definition 也没写 choices）：可编辑输入框，
                    // 已填的值原样保留；拉取失败过的槽位给出说明
                    CompactTextField(
                        value = value,
                        onValueChange = { vm.setText(key, it); vm.persist() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (key in vm.choiceLoadFailed) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.choices_not_loaded),
                            fontSize = 11.sp,
                            color = metaInk,
                        )
                    }
                } else {
                    CompactMenuField(
                        value = shown,
                        options = labels,
                        modifier = Modifier.fillMaxWidth(),
                    ) { i ->
                        choices.getOrNull(i)?.let {
                            vm.setText(key, it.second)
                            vm.persist()
                        }
                    }
                    if (value.isNotBlank() && idx < 0) {
                        Spacer(Modifier.height(4.dp))
                        // 已填的值不在新拉到的列表里：标红提示，值保留不静默替换（round13 第 7 项）
                        Text(
                            stringResource(R.string.value_not_in_list),
                            fontSize = 11.sp,
                            color = errInk,
                        )
                    }
                }
            }
            "model" -> {
                val value = vm.textValues[key].orEmpty()
                val choices = vm.modelChoices[key].orEmpty()
                val found = value.isNotBlank() && value in choices
                // 关闭时下拉框与强度行整体变淡；下拉框仍可操作，强度框禁用（值保留不清空）
                val dimMod = if (loraDim) Modifier.alpha(0.5f) else Modifier
                // 选项没拉到（/object_info 失败）：退化为可编辑输入框，值保留；不再弹一个
                // 只有占位项的空下拉（round13 第 4 项）
                if (choices.isEmpty()) {
                    CompactTextField(
                        value = value,
                        onValueChange = { vm.setText(key, it, 400); vm.persist() },
                        modifier = Modifier.fillMaxWidth().then(dimMod),
                    )
                    if (key in vm.choiceLoadFailed) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.choices_not_loaded),
                            fontSize = 11.sp,
                            color = metaInk,
                        )
                    } else {
                        // 服务器答上来了但这类模型一个都没有（内置模板的空占位落在这一支）：
                        // 就地提示要装哪类模型（r35）
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.model_kind_missing, label),
                            fontSize = 11.sp,
                            color = metaInk,
                        )
                    }
                } else {
                    // 空值显示「请选择」；有值但不在本机列表才显示「本机未找到」（r43：整段标红）
                    val please = stringResource(R.string.please_select)
                    val placeholder = if (value.isBlank()) please else stringResource(R.string.model_missing, value)
                    val labels = if (found) choices else listOf(placeholder) + choices
                    CompactMenuField(
                        value = if (found) value else placeholder,
                        options = labels,
                        modifier = Modifier.fillMaxWidth().then(dimMod),
                        valueColor = if (value.isNotBlank() && !found) errInk else null,
                    ) { i ->
                        val chosen = if (found) {
                            choices.getOrNull(i)
                        } else {
                            // 第 0 项是占位（请选择/本机未找到），不选
                            if (i == 0) null else choices.getOrNull(i - 1)
                        }
                        chosen?.let {
                            vm.setText(key, it)
                            vm.persist()
                        }
                    }
                }
                if (loraEntry != null) {
                    Spacer(Modifier.height(6.dp))
                    LoraDetailsCollapsible(vm, loraEntry, enabled = loraOn)
                }
            }
            "int" -> {
                // 与下拉框同款紧凑外观（40dp/12dp 圆角），不再用高 56dp 的 OutlinedTextField
                CompactTextField(
                    value = vm.textValues[key].orEmpty(),
                    onValueChange = { vm.setIntText(key, it); vm.persist() },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Number,
                )
                RangeHint(spec)
            }
            "int_random" -> {
                // 一行紧凑布局：细长数字框 + 「随机/固定」互斥小按钮（选中高亮，代替旧开关）。
                // 随机=只读（长按可全选复制），生成完由 CustomModel 回填实际提交的种子；
                // 固定=锁定当前显示值，允许手动编辑
                val random = vm.randomOn[key] ?: Specs.randomDefault(spec)
                val seedFieldShape = RoundedCornerShape(12.dp)
                val seedFill = if (glassy) Color.White.copy(alpha = 0.12f) else null
                val seedStroke = if (glassy) Color.White.copy(alpha = 0.50f) else null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CompactTextField(
                        value = vm.textValues[key].orEmpty(),
                        onValueChange = { if (!random) vm.setIntText(key, it) },
                        readOnly = random,
                        modifier = Modifier.weight(1f),
                        keyboardType = KeyboardType.Number,
                        fillOverride = seedFill,
                        strokeOverride = seedStroke,
                        centered = true,
                    )
                    @Composable
                    fun SeedModeButton(label: String, selected: Boolean, onClick: () -> Unit) {
                        val btnBg = when {
                            glassy && selected -> Color.White.copy(alpha = 0.28f)
                            glassy -> Color.White.copy(alpha = 0.08f)
                            selected -> scheme.primaryContainer
                            else -> scheme.surfaceBright
                        }
                        val btnBorder = when {
                            glassy && selected -> Color.White.copy(alpha = 0.72f)
                            glassy -> Color.White.copy(alpha = 0.42f)
                            selected -> scheme.primary
                            else -> scheme.outlineVariant.copy(alpha = 0.5f)
                        }
                        val btnInk = when {
                            glassy && selected -> Color.White
                            glassy -> ImmersiveInkMuted
                            selected -> scheme.onPrimaryContainer
                            else -> scheme.onSurfaceVariant
                        }
                        Box(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(seedFieldShape)
                                .background(btnBg)
                                .border(1.dp, btnBorder, seedFieldShape)
                                .clickable(onClick = onClick)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = btnInk,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    SeedModeButton(
                        label = stringResource(R.string.label_random),
                        selected = random,
                        onClick = { if (!random) { vm.setRandom(key, true); vm.persist() } },
                    )
                    SeedModeButton(
                        label = stringResource(R.string.label_fixed),
                        selected = !random,
                        onClick = { if (random) { vm.setRandom(key, false); vm.persist() } },
                    )
                }
            }
            "float" -> {
                val min = Specs.min(spec) ?: 0.0
                val max = Specs.max(spec) ?: 1.0
                val step = Specs.step(spec) ?: 0.05
                val value = (vm.textValues[key]?.toDoubleOrNull() ?: Specs.defaultNumber(spec)).coerceIn(min, max)
                val intervals = ((max - min) / step).roundToInt().coerceAtLeast(1)
                Slider(
                    value = value.toFloat(),
                    onValueChange = {
                        val snapped = (min + ((it.toDouble() - min) / step).roundToInt() * step).coerceIn(min, max)
                        vm.setFloatText(key, trimNum(snapped))
                        vm.persist()
                    },
                    valueRange = min.toFloat()..max.toFloat(),
                    steps = (intervals - 1).coerceAtLeast(0),
                    colors = specSliderColors(),
                )
                CompactTextField(
                    value = vm.textValues[key].orEmpty(),
                    onValueChange = { vm.setFloatText(key, it); vm.persist() },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Decimal,
                )
            }
            "bool" -> {
                Switch(
                    checked = vm.boolValues[key] ?: Specs.defaultBool(spec),
                    onCheckedChange = { vm.setBool(key, it); vm.persist() },
                    colors = specSwitchColors(),
                )
            }
            "image_sizes" -> {
                if (vm.outputKind == "video") {
                    VideoSizeRow(vm, spec)
                } else {
                    // r63：图片尺寸改为 ComfyUI 官方 ResolutionSelector 同款（比例 + 百万像素 + 对齐倍数），
                    // 保留「自定义」精确宽高入口；不再使用写死预设下拉。
                    ResolutionSelectorRow(vm, spec, inlineBatch = inlineBatch)
                }
            }
            "file:image" -> {
                val model: Any? = vm.sourceUri?.let { Uri.parse(it) } ?: vm.sourcePath?.let { File(it) }
                if (model != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(model).size(800).build(),
                        contentDescription = stringResource(R.string.card_reference),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)),
                    )
                    Text("${vm.srcW} × ${vm.srcH}", style = MaterialTheme.typography.labelSmall, color = metaInk)
                } else {
                    Text(stringResource(R.string.no_image_yet), color = metaInk, style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    OutlinedButton(onClick = onPickAlbum) { Text(stringResource(R.string.pick_album)) }
                    Spacer(Modifier.padding(6.dp))
                    OutlinedButton(onClick = onPickGallerySheet) { Text(stringResource(R.string.pick_from_gallery)) }
                }
            }
            "file:video" -> {
                // 参考视频（round17）：首帧缩略图（取不到用视频图标占位）+ 元信息 + 大视频提醒
                val hasVideo = vm.videoUri != null || vm.videoPath != null
                if (hasVideo) {
                    val thumb = vm.videoThumb
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = stringResource(R.string.card_reference_video),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(16.dp)),
                        )
                    } else {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(scheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Lucide.Video, contentDescription = stringResource(R.string.card_reference_video))
                        }
                    }
                    val meta = videoMetaText(vm)
                    if (meta.isNotBlank()) {
                        Text(stringResource(R.string.video_meta, meta), fontSize = 11.sp, color = metaInk)
                    }
                    if (vm.videoSize >= VIDEO_WARN_BYTES) {
                        Text(
                            stringResource(R.string.video_large_warn, formatBytes(vm.videoSize)),
                            fontSize = 11.sp,
                            color = errInk,
                        )
                    }
                } else {
                    Text(stringResource(R.string.no_video_yet), color = metaInk, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(6.dp))
                // 按钮行用 FlowRow：窄屏放不下自动换行
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onPickVideo) { Text(stringResource(R.string.pick_video)) }
                    OutlinedButton(onClick = onPickVideoGallery) { Text(stringResource(R.string.pick_from_gallery)) }
                    if (hasVideo) {
                        TextButton(onClick = { vm.clearVideo() }) { Text(stringResource(R.string.action_clear)) }
                    }
                }
            }
        }
    }
}

/** 参考视频元信息行：文件名 · 大小 · 时长 · 宽×高；取不到的项省略。 */
private fun videoMetaText(vm: CustomModel): String = buildList {
    if (vm.videoName.isNotBlank()) add(vm.videoName)
    formatBytes(vm.videoSize).takeIf { it.isNotBlank() }?.let { add(it) }
    VideoThumb.durationLabel(vm.videoDurationMs).takeIf { it.isNotBlank() }?.let { add(it) }
    if (vm.videoW > 0 && vm.videoH > 0) add("${vm.videoW}×${vm.videoH}")
}.joinToString(" · ")

/**
 * LoRA 强度行（round16）：每个强度字段一个等宽数字框，单加载器与 Power 槽共用。
 * entry 没有强度字段（Power 槽缺 strength）就不画。关闭时整行变淡、框禁用（值保留不清空）。
 * 同一工作流有 ≥2 个 LoRA 开关时，标签后追加节点标题方便区分；标题等于 classType 时不追加。
 */
@Composable
fun LoraStrengthRow(vm: CustomModel, entry: LoraEntry, enabled: Boolean) {
    if (entry.strengthFields.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    // 玻璃卡里的副文用浅白（与 SpecRow 同一套），非玻璃仍是主题色
    val metaInk = if (LocalGlassChrome.current) ImmersiveInkMuted else scheme.onSurfaceVariant
    val errInk = if (LocalGlassChrome.current) GlassDanger else scheme.error
    val alphaMod = if (enabled) Modifier else Modifier.alpha(0.5f)
    val suffix = if (vm.loraEntries.size >= 2 && entry.nodeTitle != entry.classType) " · ${entry.nodeTitle}" else ""
    val single = entry.strengthFields.size == 1
    Row(
        modifier = alphaMod.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        for (f in entry.strengthFields) {
            val sk = loraStrengthKey(entry.key, f)
            val raw = vm.loraStrength[sk].orEmpty()
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(strengthLabelRes(f, single)) + suffix,
                    style = MaterialTheme.typography.labelMedium,
                    color = metaInk,
                )
                Spacer(Modifier.height(4.dp))
                CompactTextField(
                    value = raw,
                    onValueChange = { vm.setLoraStrength(sk, it) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Decimal,
                    enabled = enabled,
                )
                if (raw.toDoubleOrNull() == null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.lora_strength_invalid),
                        fontSize = 11.sp,
                        color = errInk,
                    )
                }
            }
        }
    }
}

/**
 * r68：LoRA 触发词输入框，放在强度行下面。
 * 绑定按 LoRA 文件名全局保存；开关关闭仍可编辑，当前无文件/None/连线输入时禁用。
 */
@Composable
private fun LoraTriggerRow(vm: CustomModel, fileName: String) {
    val scheme = MaterialTheme.colorScheme
    val metaInk = if (LocalGlassChrome.current) ImmersiveInkMuted else scheme.onSurfaceVariant
    val usable = isUsableLoraFile(fileName)
    val fileKey = if (usable) loraTriggerKey(fileName) else ""
    val stored = if (usable) vm.loraTriggerForFile(fileName) else ""
    var draft by remember(fileKey) { mutableStateOf(stored) }
    LaunchedEffect(fileKey, stored) {
        if (draft.trim() != stored) {
            draft = stored
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.lora_trigger_label),
            style = MaterialTheme.typography.labelMedium,
            color = metaInk,
        )
        Spacer(Modifier.height(4.dp))
        CompactTextField(
            value = if (usable) draft else "",
            onValueChange = { raw ->
                val cleaned = sanitizeLoraTriggerInput(raw)
                draft = cleaned
                vm.setLoraTrigger(fileName, cleaned)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = usable,
            placeholder = if (usable) "" else stringResource(R.string.lora_trigger_need_file),
        )
    }
}

/** 强度框的小标签：只有一框时一律「强度」；多框时模型 / CLIP 分开。 */
private fun strengthLabelRes(field: String, single: Boolean): Int = when {
    single -> R.string.lora_strength
    field == "strength_model" -> R.string.lora_strength_model
    field == "strength_clip" || field == "strengthTwo" || field == "clip_strength" -> R.string.lora_strength_clip
    else -> R.string.lora_strength
}

/**
 * 没有对应 model spec 的 LoRA 行（round16 + r59）：导入时没勾文件字段的单加载器，以及所有 Power 槽。
 * 第一行标题「LoRA」/「LoRA N」（同节点多槽时按槽号）+ 右侧开关；第二行文件下拉（交互对齐
 * model 行：请选择 / 本机未找到 / 拉取失败退化输入框，r59）；第三行强度行；添加出来的槽带「删除」。
 * 单加载器文件字段是连线时保持只读「（连线输入）」，不给下拉（连线不能覆盖）。
 */
@Composable
private fun LoraDetailsCollapsible(vm: CustomModel, entry: LoraEntry, enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val glassy = LocalGlassChrome.current
    val metaInk = if (glassy) ImmersiveInkMuted else scheme.onSurfaceVariant
    var detailsOpen by remember(entry.key) { mutableStateOf(false) }
    val curFile = vm.loraFileOf(entry)
    val strengthSummary = entry.strengthFields
        .mapNotNull { f -> vm.loraStrength[loraStrengthKey(entry.key, f)]?.takeIf { it.isNotBlank() } }
        .joinToString("/")
        .ifBlank { "1.0" }
    val triggerSummary = if (isUsableLoraFile(curFile)) vm.loraTriggerForFile(curFile) else ""
    val strengthLabel = stringResource(R.string.lora_strength)
    val triggerLabel = stringResource(R.string.lora_trigger_label)
    val triggerNone = stringResource(R.string.lora_trigger_none)
    val summaryText = if (triggerSummary.isNotBlank()) {
        "$strengthLabel $strengthSummary · $triggerLabel：$triggerSummary"
    } else {
        "$strengthLabel $strengthSummary · $triggerNone"
    }
    val stripShape = RoundedCornerShape(10.dp)
    val stripBg = if (glassy) Color(0x18FFFFFF) else scheme.surfaceContainerHighest.copy(alpha = 0.55f)
    val stripBorder = if (glassy) Color(0x28FFFFFF) else scheme.outlineVariant.copy(alpha = 0.5f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier else Modifier.alpha(0.55f))
            .clip(stripShape)
            .background(stripBg)
            .border(0.6.dp, stripBorder, stripShape)
            .clickable { detailsOpen = !detailsOpen }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = summaryText,
            fontSize = 12.sp,
            color = metaInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = if (detailsOpen) Lucide.ChevronUp else Lucide.ChevronDown,
            contentDescription = null,
            tint = metaInk,
            modifier = Modifier.size(16.dp),
        )
    }
    AnimatedVisibility(visible = detailsOpen) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            LoraStrengthRow(vm, entry, enabled = enabled)
            Spacer(Modifier.height(6.dp))
            LoraTriggerRow(vm, curFile)
        }
    }
}

@Composable
fun LoraToggleRow(vm: CustomModel, entry: LoraEntry) {
    val scheme = MaterialTheme.colorScheme
    val glassy = LocalGlassChrome.current
    val labelInk = if (glassy) ImmersiveInk else scheme.onSurface
    val metaInk = if (glassy) ImmersiveInkMuted else scheme.onSurfaceVariant
    val errInk = if (glassy) GlassDanger else scheme.error
    val on = vm.loraOn[entry.key] ?: entry.defaultOn
    val cd = stringResource(R.string.lora_toggle_cd)
    val linked = stringResource(R.string.lora_linked)
    val added = entry.key in vm.loraAdded
    // 同节点有多个槽（含添加出来的）时按槽号显示「LoRA 1」「LoRA 2」；只有一个仍叫「LoRA」
    val slotCount = vm.loraEntries.count { it.nodeId == entry.nodeId && it.slot != null }
    val title = if (slotCount >= 2 && entry.slot != null) {
        stringResource(R.string.lora_slot_label, loraSlotNumber(entry.slot) ?: 0)
    } else {
        "LoRA"
    }
    // 单加载器且工作流里文件是连线（fileName 空）→ 只读；Power 槽与有文件名的单加载器 → 下拉
    val fileEditable = entry.slot != null || entry.fileName.isNotBlank()
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = labelInk)
            Spacer(Modifier.weight(1f))
            Switch(
                checked = on,
                onCheckedChange = { vm.setLoraOn(entry.key, it) },
                modifier = Modifier.semantics { contentDescription = cd },
                colors = specSwitchColors(),
            )
        }
        if (fileEditable) {
            val value = vm.loraFile[entry.key].orEmpty()
            val choices = vm.loraChoices
            val found = value.isNotBlank() && value in choices
            val dimMod = if (on) Modifier else Modifier.alpha(0.5f)
            if (choices.isEmpty()) {
                CompactTextField(
                    value = value,
                    onValueChange = {
                        vm.setLoraFile(entry.key, it)
                        vm.persist()
                    },
                    modifier = Modifier.fillMaxWidth().then(dimMod),
                )
                if (vm.loraChoicesFailed) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.choices_not_loaded),
                        fontSize = 11.sp,
                        color = metaInk,
                    )
                }
            } else {
                val please = stringResource(R.string.please_select)
                val placeholder = if (value.isBlank()) please else stringResource(R.string.model_missing, value)
                val labels = if (found) choices else listOf(placeholder) + choices
                CompactMenuField(
                    value = if (found) value else placeholder,
                    options = labels,
                    modifier = Modifier.fillMaxWidth().then(dimMod),
                    valueColor = if (value.isNotBlank() && !found) errInk else null,
                ) { i ->
                    val chosen = if (found) {
                        choices.getOrNull(i)
                    } else {
                        if (i == 0) null else choices.getOrNull(i - 1)
                    }
                    chosen?.let {
                        vm.setLoraFile(entry.key, it)
                        vm.persist()
                    }
                }
            }
        } else {
            Text("$linked · ${entry.nodeTitle}", fontSize = 11.sp, color = metaInk)
        }
        Spacer(Modifier.height(6.dp))
        LoraDetailsCollapsible(vm, entry, enabled = on)
        if (added) {
            TextButton(onClick = { vm.removeLoraSlot(entry.key) }) {
                Text(stringResource(R.string.lora_remove))
            }
        }
    }
}

/**
 * r64：官方英文比例 label → 当前应用语言的显示文案；对不上的值原样显示。
 * 存档和状态里始终保留官方英文 label，只有界面显示走这里。
 */
@Composable
private fun resolutionAspectDisplayLabel(label: String): String {
    val res = when (label) {
        "1:1 (Square)" -> R.string.res_aspect_square
        "2:3 (Portrait Photo)" -> R.string.res_aspect_portrait_photo
        "3:2 (Photo)" -> R.string.res_aspect_photo
        "3:4 (Portrait Standard)" -> R.string.res_aspect_portrait_standard
        "4:3 (Standard)" -> R.string.res_aspect_standard
        "9:16 (Portrait Widescreen)" -> R.string.res_aspect_portrait_widescreen
        "16:9 (Widescreen)" -> R.string.res_aspect_widescreen
        "21:9 (Ultrawide)" -> R.string.res_aspect_ultrawide
        else -> null
    }
    return if (res != null) stringResource(res) else label
}

/**
 * r63：ComfyUI 官方 ResolutionSelector 同款选择器（图片尺寸行）。
 * 三行参数：aspect_ratio（官方英文 8 项下拉）、megapixels（0.1–16.0，两位小数）、
 * multiple（8–128，步进 4；默认露出）；一行结果「输出 W × H」实时按官方公式计算。
 * 「自定义」保留：输入精确宽高即当前尺寸（提交照旧 align16）；处于自定义时三项显示按该宽高反推的值，
 * 用户改任意一项就切回选择器状态。宽高只在本地算，不往工作流插节点。
 */
@Composable
private fun ResolutionSelectorRow(vm: CustomModel, spec: JSONObject, inlineBatch: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val glassy = LocalGlassChrome.current
    val labelInk = if (glassy) ImmersiveInk else scheme.onSurface
    val metaInk = if (glassy) ImmersiveInkMuted else scheme.onSurfaceVariant
    val state = vm.resolutionState
    if (state == null) {
        val sel = vm.sizesSelected.singleOrNull()
        if (sel == null) {
            Text(
                stringResource(R.string.size_unset, spec.optString("default")),
                fontSize = 11.sp,
                color = metaInk,
            )
        }
        return
    }
    val key = Specs.key(spec)
    val sel = vm.sizesSelected.singleOrNull()
    val labels = RESOLUTION_ASPECT_LABELS
    val displayLabels = labels.map { resolutionAspectDisplayLabel(it) }
    var mpText by remember(key) { mutableStateOf(trimNum(state.megapixels)) }
    var mulText by remember(key) { mutableStateOf(state.multiple.toString()) }
    var mpFocused by remember(key) { mutableStateOf(false) }
    var mulFocused by remember(key) { mutableStateOf(false) }
    // 外部状态变化（换比例 / 自定义反推 / 恢复存档）时同步输入框文字；正在输入的等价值不打断
    LaunchedEffect(state.megapixels) {
        val parsed = mpText.toDoubleOrNull()
        if (parsed == null || !parsed.isFinite() || clampResolutionMegapixels(parsed) != state.megapixels) {
            mpText = trimNum(state.megapixels)
        }
    }
    LaunchedEffect(state.multiple) {
        if (mulText.toIntOrNull() != state.multiple) mulText = state.multiple.toString()
    }
    // 失焦时把显示文字归一到当前已夹紧的值（越界输入夹到范围内展示）
    LaunchedEffect(mpFocused) {
        if (!mpFocused) vm.resolutionState?.let { mpText = trimNum(it.megapixels) }
    }
    LaunchedEffect(mulFocused) {
        if (!mulFocused) vm.resolutionState?.let { mulText = it.multiple.toString() }
    }

    val unifiedFill = if (glassy) Color.White.copy(alpha = 0.12f) else null
    val unifiedStroke = if (glassy) Color.White.copy(alpha = 0.50f) else null
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier.weight(1.55f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.res_aspect_ratio),
                style = MaterialTheme.typography.labelMedium,
                color = metaInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            CompactMenuField(
                value = resolutionAspectDisplayLabel(state.aspect),
                options = displayLabels,
                modifier = Modifier.fillMaxWidth(),
                centered = true,
            ) { i ->
                labels.getOrNull(i)?.let { vm.setResolutionAspect(it) }
            }
        }
        Column(
            modifier = Modifier.weight(0.75f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.res_megapixels),
                style = MaterialTheme.typography.labelMedium,
                color = metaInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            CompactTextField(
                value = mpText,
                onValueChange = { raw ->
                    val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' }.take(6)
                    mpText = filtered
                    val v = filtered.toDoubleOrNull()
                    if (v != null && v.isFinite()) vm.setResolutionMegapixels(v)
                },
                modifier = Modifier.fillMaxWidth().onFocusChanged { mpFocused = it.isFocused },
                keyboardType = KeyboardType.Decimal,
                fillOverride = unifiedFill,
                strokeOverride = unifiedStroke,
                centered = true,
            )
        }
        Column(
            modifier = Modifier.weight(0.75f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.res_multiple),
                style = MaterialTheme.typography.labelMedium,
                color = metaInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            CompactTextField(
                value = mulText,
                onValueChange = { raw ->
                    val filtered = raw.filter { ch -> ch.isDigit() }.take(3)
                    mulText = filtered
                    val v = filtered.toIntOrNull()
                    if (v != null) vm.setResolutionMultiple(v)
                },
                modifier = Modifier.fillMaxWidth().onFocusChanged { mulFocused = it.isFocused },
                keyboardType = KeyboardType.Number,
                fillOverride = unifiedFill,
                strokeOverride = unifiedStroke,
                centered = true,
            )
        }
    }
    val outSize = if (state.custom) {
        parseSizeLiteral(sel) ?: officialResolutionSize(state.aspect, state.megapixels, state.multiple)
    } else {
        officialResolutionSize(state.aspect, state.megapixels, state.multiple)
    }

    var customW by remember(key) { mutableStateOf("") }
    var customH by remember(key) { mutableStateOf("") }
    var expanded by remember(key) { mutableStateOf(false) }
    // 进入自定义状态（包括旧存档迁移成自定义）：展开并回填当前精确宽高
    LaunchedEffect(state.custom) {
        if (state.custom) {
            val parts = sel?.split("x", "X", "×")
            if (parts != null && parts.size == 2) {
                customW = parts[0]
                customH = parts[1]
                expanded = true
            }
        }
    }
    fun applyCustom() {
        val w = customW.toIntOrNull() ?: return
        val h = customH.toIntOrNull() ?: return
        if (w < 16 || h < 16) return
        val wc = clamp16(w, Specs.widthRange(spec))
        val hc = clamp16(h, Specs.heightRange(spec))
        val size = "${wc}x${hc}"
        val cur = vm.resolutionState ?: return
        if (size != sel || !cur.custom) {
            vm.setCustomImageSize(size)
            vm.persist()
        }
    }
    Spacer(Modifier.height(8.dp))
    val dimBoxShape = RoundedCornerShape(12.dp)
    val dimBoxFill = if (glassy) Color.White.copy(alpha = 0.12f) else scheme.surfaceBright
    val dimBoxBorder = if (glassy) Color.White.copy(alpha = 0.50f) else scheme.outlineVariant.copy(alpha = 0.5f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(dimBoxShape)
                .background(dimBoxFill)
                .border(1.dp, dimBoxBorder, dimBoxShape)
                .clickable {
                    if (!expanded && customW.isBlank() && customH.isBlank()) {
                        val parts = sel?.split("x", "X", "×")
                        if (parts != null && parts.size == 2) {
                            customW = parts[0]
                            customH = parts[1]
                        }
                    }
                    expanded = !expanded
                }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (outSize != null) "${outSize.first} × ${outSize.second}" else stringResource(R.string.label_custom),
                style = MaterialTheme.typography.labelMedium,
                color = labelInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (inlineBatch != null) {
            Box(modifier = Modifier.weight(1f)) {
                inlineBatch()
            }
        }
    }
    AnimatedVisibility(visible = expanded) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            OutlinedTextField(
                value = customW,
                onValueChange = { customW = it.filter { ch -> ch.isDigit() }.take(4); applyCustom() },
                label = { Text(stringResource(R.string.label_width), color = metaInk) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = labelInk),
                colors = specFieldColors(),
            )
            Text("×", color = metaInk)
            OutlinedTextField(
                value = customH,
                onValueChange = { customH = it.filter { ch -> ch.isDigit() }.take(4); applyCustom() },
                label = { Text(stringResource(R.string.label_height), color = metaInk) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = labelInk),
                colors = specFieldColors(),
            )
        }
    }
}

/** 视频输出尺寸：只有自定义（默认 720P）和保持参考图原始分辨率。没有预设。 */
@Composable
private fun VideoSizeRow(vm: CustomModel, spec: JSONObject) {
    val scheme = MaterialTheme.colorScheme
    // 视频尺寸行也可能画在玻璃卡里（生成页参数抽屉），文字跟着玻璃白化
    val glassy = LocalGlassChrome.current
    val labelInk = if (glassy) ImmersiveInk else scheme.onSurface
    val metaInk = if (glassy) ImmersiveInkMuted else scheme.onSurfaceVariant
    val errInk = if (glassy) GlassDanger else scheme.error
    val sel = vm.sizesSelected.singleOrNull()
    val source = sel == VIDEO_SIZE_SOURCE
    var customW by remember(Specs.key(spec)) { mutableStateOf("1280") }
    var customH by remember(Specs.key(spec)) { mutableStateOf("720") }
    LaunchedEffect(sel) {
        if (sel != null && sel != VIDEO_SIZE_SOURCE) {
            val p = sel.split("x", "X", "×")
            if (p.size == 2 && p[0].isNotBlank() && p[1].isNotBlank()) {
                customW = p[0]
                customH = p[1]
            }
        }
    }
    fun commitCustom() {
        val w = customW.toIntOrNull() ?: return
        val h = customH.toIntOrNull() ?: return
        if (w < 16 || h < 16) return
        val size = "${clamp16(w, Specs.widthRange(spec))}x${clamp16(h, Specs.heightRange(spec))}"
        if (size != vm.sizesSelected.singleOrNull()) {
            vm.setSize(size)
            vm.persist()
        }
    }
    val sizeCustom = stringResource(R.string.size_custom)
    val sizeSource = stringResource(R.string.size_source)
    CompactMenuField(
        value = if (source) sizeSource else sizeCustom,
        options = listOf(sizeCustom, sizeSource),
        modifier = Modifier.fillMaxWidth(),
    ) { i ->
        if (i == 1) {
            if (!source) {
                vm.setSize(VIDEO_SIZE_SOURCE)
                vm.persist()
            }
        } else if (source) {
            if (customW.isBlank() || customH.isBlank()) {
                customW = "1280"
                customH = "720"
            }
            commitCustom()
            if (vm.sizesSelected.singleOrNull() == VIDEO_SIZE_SOURCE) {
                vm.setSize(VIDEO_SIZE_720P)
                vm.persist()
            }
        }
    }
    if (source) {
        Spacer(Modifier.height(8.dp))
        val (maxW, maxH) = videoSourceWarnLimit(spec)
        val tooBig = vm.srcW > 0 && vm.srcH > 0 && (vm.srcW > maxW || vm.srcH > maxH)
        when {
            tooBig -> Text(
                stringResource(R.string.video_size_warn, vm.srcW, vm.srcH, maxW, maxH),
                fontSize = 11.sp,
                color = errInk,
            )
            vm.srcW > 0 && vm.srcH > 0 -> Text(
                stringResource(R.string.video_size_use, vm.srcW, vm.srcH),
                fontSize = 11.sp,
                color = metaInk,
            )
            else -> Text(
                stringResource(R.string.video_size_fallback),
                fontSize = 11.sp,
                color = metaInk,
            )
        }
    } else {
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            OutlinedTextField(
                value = customW,
                onValueChange = { customW = it.filter { ch -> ch.isDigit() }.take(4); commitCustom() },
                label = { Text(stringResource(R.string.label_width), color = metaInk) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = labelInk),
                colors = specFieldColors(),
            )
            Text("×", color = metaInk)
            OutlinedTextField(
                value = customH,
                onValueChange = { customH = it.filter { ch -> ch.isDigit() }.take(4); commitCustom() },
                label = { Text(stringResource(R.string.label_height), color = metaInk) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = labelInk),
                colors = specFieldColors(),
            )
        }
    }
}

/** 抽卡共享筛选（r21 收窄）：只保留分类下拉（「全部」及各类）。
 *  包含/排除基本不用，UI 默认不渲染；vm.drawInc / vm.drawExc 状态字段保留
 *  （空串即无筛选），抽卡过滤管线不用动，哪天要找回入口再加回两个 MiniField 即可。 */
@Composable
fun DrawFilterRow(vm: CustomModel) {
    val labels = drawCategoryLabels(vm.drawCategories)
    val idx = vm.drawCategories.indexOfFirst { it.second == vm.drawCat }.coerceAtLeast(0)
    val all = stringResource(R.string.label_all)
    CompactMenuField(
        value = labels.getOrElse(idx) { all },
        options = labels,
        modifier = Modifier.fillMaxWidth(),
    ) { i ->
        vm.drawCategories.getOrNull(i)?.let { vm.onDrawCat(it.second) }
    }
}

/** 生成页空状态（r38 E6 重做，模型页未选工作流时同用）：深色铺底/沉浸风格保持。
 *  按配置进度显示两种状态——没配服务器：引导去配置；配好了：直接列当前内置模板点选。
 *  两种状态底部都有「导入自己的工作流」小字入口。 */
@Composable
fun WorkflowEmptyState(
    serverReady: Boolean,
    builtins: List<ImportedWorkflowMeta>,
    onConfigureServer: () -> Unit,
    onPickWorkflow: (String) -> Unit,
    onGoImport: () -> Unit,
    immersive: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (immersive) ImmersiveInk else scheme.onSurface
    val muted = if (immersive) ImmersiveInkMuted else scheme.onSurfaceVariant
    val titleStyle = MaterialTheme.typography.titleMedium.copy(shadow = if (immersive) ImmersiveShadow else null)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!serverReady) {
            Text(stringResource(R.string.empty_state_no_server), style = titleStyle, color = ink)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.empty_state_no_server_body),
                fontSize = 12.sp,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onConfigureServer,
                shape = RoundedCornerShape(16.dp),
                colors = if (immersive) {
                    ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = ImmersiveInk,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                border = if (immersive) BorderStroke(1.dp, ImmersiveHairline) else null,
            ) {
                Text(stringResource(R.string.empty_state_configure_server))
            }
        } else {
            Text(stringResource(R.string.empty_state_pick_template), style = titleStyle, color = ink)
            Spacer(Modifier.height(12.dp))
            if (builtins.isEmpty()) {
                Text(
                    stringResource(R.string.empty_state_no_builtins),
                    fontSize = 12.sp,
                    color = muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    builtins.forEach { meta ->
                        EmptyTemplateRow(
                            label = workflowLabel(meta),
                            immersive = immersive,
                            onClick = { onPickWorkflow(meta.id) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.empty_state_import_own),
            fontSize = 12.sp,
            color = muted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onGoImport)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** r38 E6：空状态的模板行——与库页内置分组同款极简白字行，点击选中。 */
@Composable
private fun EmptyTemplateRow(label: String, immersive: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (immersive) ImmersiveInk else MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 控件下的说明只留很短的用法提示。长句是内部说明，不挂到界面上。 */
private fun compactHint(text: String): Boolean =
    text.isNotBlank() && text.codePointCount(0, text.length) <= 10

fun trimNum(d: Double): String =
    if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()

private fun clamp16(value: Int, range: IntRange): Int =
    ((value / 16) * 16).coerceIn(range.first, range.last)

@Composable
private fun RangeHint(spec: JSONObject) {
    val min = Specs.min(spec)
    val max = Specs.max(spec)
    if (min != null || max != null) {
        Text(
            stringResource(
                R.string.range_hint,
                min?.toInt()?.toString() ?: "-∞",
                max?.toInt()?.toString() ?: "∞",
            ),
            fontSize = 11.sp,
            color = if (LocalGlassChrome.current) ImmersiveInkMuted else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun drawCategoryLabels(categories: List<Pair<String, String>>): List<String> {
    val all = stringResource(R.string.label_all)
    val out = ArrayList<String>(categories.size)
    for (pair in categories) {
        if (pair.second.isEmpty()) {
            out.add(all)
        } else {
            out.add(
                stringResource(
                    R.string.category_count,
                    knownText(pair.second),
                    pair.first.toIntOrNull() ?: 0,
                ),
            )
        }
    }
    return out
}

@Composable
private fun stringZh(@StringRes id: Int): String {
    val base = LocalContext.current.applicationContext
    val zh = remember(base) {
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList.forLanguageTags("zh"))
        base.createConfigurationContext(config)
    }
    return zh.getString(id)
}

@Composable
private fun specFieldColors() =
    if (LocalGlassChrome.current) glassTextFieldColors() else OutlinedTextFieldDefaults.colors()

@Composable
private fun specSwitchColors() =
    if (LocalGlassChrome.current) glassSwitchColors() else SwitchDefaults.colors()

@Composable
private fun specSliderColors() =
    if (LocalGlassChrome.current) glassSliderColors() else SliderDefaults.colors()

@Composable
private fun specChipColors() =
    if (LocalGlassChrome.current) glassChipColors() else FilterChipDefaults.filterChipColors()

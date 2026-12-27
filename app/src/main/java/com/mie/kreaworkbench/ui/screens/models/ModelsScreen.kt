package com.mie.kreaworkbench.ui.screens.models

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.modelDisplayName
import com.mie.kreaworkbench.ui.theme.isClassic
import com.mie.kreaworkbench.ui.theme.isPile
import com.mie.kreaworkbench.ui.theme.pileColors
import com.mie.kreaworkbench.ui.theme.solidSkin
import com.mie.kreaworkbench.ui.components.AppTab
import com.mie.kreaworkbench.ui.components.ChoicePickerSheet
import com.mie.kreaworkbench.ui.components.CompactTextField
import com.mie.kreaworkbench.ui.components.GlassAlertDialog
import com.mie.kreaworkbench.ui.components.GlassCard
import com.mie.kreaworkbench.ui.components.GlassDanger
import com.mie.kreaworkbench.ui.components.ImmersiveHairline
import com.mie.kreaworkbench.ui.components.ImmersiveInk
import com.mie.kreaworkbench.ui.components.ImmersiveInkMuted
import com.mie.kreaworkbench.ui.components.LocalGlassFields
import com.mie.kreaworkbench.ui.components.ScreenHeader
import com.mie.kreaworkbench.ui.components.LocalToaster
import com.mie.kreaworkbench.ui.components.notify
import com.mie.kreaworkbench.ui.motion.LocalExtraBottom
import com.mie.kreaworkbench.ui.nav.NavModel
import com.mie.kreaworkbench.ui.screens.custom.CustomModel
import com.mie.kreaworkbench.ui.screens.custom.LoraToggleRow
import com.mie.kreaworkbench.ui.screens.custom.SpecRow
import com.mie.kreaworkbench.ui.locale.knownText
import com.mie.kreaworkbench.ui.screens.custom.WorkflowEmptyState
import com.mie.kreaworkbench.data.workflows.Specs
import com.mie.kreaworkbench.data.workflows.loraLoaderActive
import com.mie.kreaworkbench.data.workflows.loraSlotNumber
import com.mie.kreaworkbench.data.workflows.loraUpstreamName
import com.mie.kreaworkbench.data.workflows.isSamplerNode
import com.mie.kreaworkbench.data.workflows.samplerCardTitles

/**
 * 「模型和采样」页签 = 当前工作流的设置页：渲染 model/select/int/float/bool 五类 spec，
 * 与生成页（CustomScreen）共用同一个 CustomModel 实例和数据（viewModel() Activity 作用域）。
 * 没有保存按钮：改动即 300ms 防抖自动落盘 last_values.json（复用表单 VM 的 persist/persistNow）。
 * 顶部「刷新」（round13 第 7 项）：清模型目录缓存重拉 /object_info + 本页全部下拉选项，
 * 等价于 PC 浏览器对 ComfyUI 按 Ctrl+R 后重开参数面板；已填参数值保留，失败保留旧数据。
 *
 * r28.1：卡里不再铺实心内衬，`SpecRow` / `LoraToggleRow` 直接走玻璃白字；
 * 卡片传 `glassFields = true`，让下拉也换成玻璃底（生成页参数抽屉的卡片不传，保持 r26.1 外观）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModelsScreen(vm: CustomModel = viewModel(), nav: NavModel = viewModel()) {
    val wf by nav.workflow.collectAsState()
    // r38 E6：空状态与生成页一致——按配置进度引导，列当前内置模板
    val serverReady by nav.serverReady.collectAsState()
    val builtins by nav.builtins.collectAsState()
    // 切换工作流时设置页跟着切（与生成页同款 bind，boundId 去重）
    LaunchedEffect(wf) { if (wf.isNotBlank()) vm.bind(wf) }
    // 离开「模型和采样」页前立刻刷盘挂起的 LoRA 触发词绑定
    DisposableEffect(Unit) {
        onDispose { vm.flushLoraTriggers() }
    }
    var confirmRestore by remember { mutableStateOf(false) }
    val toaster = LocalToaster.current
    val context = androidx.compose.ui.platform.LocalContext.current

    val currentName = if (vm.displayName.isBlank()) "…" else knownText(vm.displayName)
    // r13fix2：与生成/工作流/设置三个 tab 一样用 ScreenHeader 渲染主标题（不再用 LargeBarScaffold，
    // 其 LargeFlexibleTopAppBar 顶部固有一行 64dp 小栏，会把大标题整体往下压），刷新按钮放在同一行右侧
    CompositionLocalProvider(LocalGlassFields provides !solidSkin()) {
        Column(Modifier.fillMaxSize().then(if (isPile()) Modifier.background(pileColors().page) else Modifier)) {
            if (isPile()) {
                com.mie.kreaworkbench.ui.components.PileHeader(
                    stringResource(R.string.title_models),
                    badge = currentName.takeIf { wf.isNotBlank() && currentName != "…" },
                    actions = {
                    IconButton(
                        onClick = {
                            if (!vm.refreshing) {
                                vm.refreshAll { err ->
                                    if (err == null) {
                                        notify(toaster, context, context.getString(R.string.refresh_done))
                                    } else {
                                        notify(toaster, context, context.getString(R.string.refresh_failed, err))
                                    }
                                }
                            }
                        },
                        enabled = !vm.refreshing,
                    ) {
                        if (vm.refreshing) {
                            ContainedLoadingIndicator(Modifier.size(24.dp))
                        } else {
                            Icon(Lucide.RefreshCw, contentDescription = stringResource(R.string.action_refresh), tint = pileColors().ink)
                        }
                    }
                })
            } else {
            ScreenHeader(stringResource(R.string.title_models), ink = ImmersiveInk, actions = {
                IconButton(
                    onClick = {
                        if (!vm.refreshing) {
                            vm.refreshAll { err ->
                                if (err == null) {
                                    notify(toaster, context, context.getString(R.string.refresh_done))
                                } else {
                                    notify(toaster, context, context.getString(R.string.refresh_failed, err))
                                }
                            }
                        }
                    },
                    enabled = !vm.refreshing,
                ) {
                    if (vm.refreshing) {
                        ContainedLoadingIndicator(Modifier.size(24.dp))
                    } else {
                        Icon(Lucide.RefreshCw, contentDescription = stringResource(R.string.action_refresh), tint = ImmersiveInk)
                    }
                }
            })
            }
            Column(
                Modifier
                    .weight(1f)
                    .then(
                        if (isPile() && wf.isNotBlank()) Modifier
                        else Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    ),
            ) {
                if (wf.isBlank()) {
                    // 无选中工作流或没有任何导入工作流 → 空状态（压在深色薄遮罩上，白字）
                    // r38 E6：与生成页同一份空状态——按配置进度引导，可直接点内置模板
                    WorkflowEmptyState(
                        serverReady = serverReady,
                        builtins = builtins,
                        onConfigureServer = { nav.openOnboarding() },
                        onPickWorkflow = { id -> nav.pickWorkflow(id) },
                        onGoImport = { nav.tab = AppTab.WORKFLOWS },
                        immersive = !solidSkin(),
                    )
                } else {
                    // 顶部当前工作流名（只读，不加切换入口）
                    if (!isPile()) {
                    Text(
                        stringResource(R.string.current_workflow, currentName),
                        style = MaterialTheme.typography.labelMedium,
                        color = ImmersiveInkMuted,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                    )
                    }
                    if (vm.loading) {
                        ContainedLoadingIndicator(
                            Modifier.padding(bottom = 8.dp).size(48.dp).align(Alignment.CenterHorizontally),
                        )
                    }
                    // 分工路由：模型（type==model）与参数（select/int/float/bool），平铺不折叠；
                    // kwb_gen 的 int（帧数/帧率）在生成页，不进设置页
                    // r66：LoRA 不再混在模型卡里；模型卡只留非 LoRA 的模型类 spec。
                    val wfJson = vm.workflowJson
                    val modelSpecs = vm.specs
                        .filter { Specs.type(it) == "model" && vm.loraEntryForSpec(it) == null }
                        .sortedBy { Specs.modelTier(it) }
                    val modelHead = modelSpecs.filter { Specs.modelTier(it) < 4 }
                    val modelTail = modelSpecs.filter { Specs.modelTier(it) >= 4 }
                    // r66：只显示生效的加载器；按节点分组，节点号数字升序。
                    val loraCards = if (wfJson == null) emptyList() else {
                        vm.loraEntries
                            .filter { loraLoaderActive(wfJson, it.nodeId) }
                            .groupBy { it.nodeId }
                            .entries
                            .sortedWith(compareBy({ it.key.toIntOrNull() ?: Int.MAX_VALUE }, { it.key }))
                            .map { (nodeId, rows) -> Triple(nodeId, rows, loraUpstreamName(wfJson, nodeId)) }
                    }
                    // 被自动强度框接管的强度参数不再显示（值照旧写入，提交时被 LoRA 层覆盖）
                    // r65：接了线的 ResolutionSelector 的 aspect_ratio / megapixels / multiple 已由内置选择器接管，藏显示
                    val hiddenByResolutionTakeover = vm.resolutionTakeoverHiddenKeys()
                    val allParamSpecs = vm.specs.filter {
                        Specs.type(it) in setOf("select", "int", "float", "bool") && !it.optBoolean("kwb_gen") &&
                            Specs.key(it) !in vm.loraManaged && Specs.key(it) !in hiddenByResolutionTakeover
                    }
                    // r66：采样器参数按主节点分卡；mirror_to 不参与分组，卡内保持原 paramSpecs 顺序。
                    val samplerCards = if (wfJson == null) emptyList() else {
                        val grouped = allParamSpecs
                            .filter { isSamplerNode(wfJson, Specs.nodeId(it)) }
                            .groupBy { Specs.nodeId(it) }
                        val ids = grouped.keys.sortedWith(
                            compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }),
                        )
                        val titles = samplerCardTitles(wfJson, ids)
                        ids.map { nodeId -> Triple(nodeId, grouped.getValue(nodeId), titles.getValue(nodeId)) }
                    }
                    val paramSpecs = if (wfJson == null) {
                        allParamSpecs
                    } else {
                        allParamSpecs.filterNot { isSamplerNode(wfJson, Specs.nodeId(it)) }
                    }
                    val hasModelCard = modelSpecs.isNotEmpty()
                    if (isPile()) {
                        val colors = pileColors()
                        val loraOnCount = vm.loraEntries.count { vm.loraOn[it.key] != false }
                        val sampleLast = true
                        com.mie.kreaworkbench.ui.components.PileDeck(lastFill = true) {
                            if (hasModelCard) {
                                com.mie.kreaworkbench.ui.components.PileSheet(
                                    stringResource(R.string.label_model),
                                    colors.pistachio,
                                    16.dp,
                                    fill = loraCards.isEmpty() && paramSpecs.isEmpty() && samplerCards.isEmpty(),
                                    bottomPad = if (loraCards.isEmpty() && paramSpecs.isEmpty() && samplerCards.isEmpty()) LocalExtraBottom.current else 58.dp,
                                ) {
                                    if (vm.choicesFromCache) {
                                        Text(stringResource(R.string.choice_cache_stale), fontSize = 11.sp, color = colors.ink)
                                        Spacer(Modifier.height(4.dp))
                                    }
                                    modelHead.forEach { spec -> PileModelRow(vm, spec) }
                                    modelTail.forEach { spec -> PileModelRow(vm, spec) }
                                }
                            }
                            if (loraCards.isNotEmpty()) {
                                val loraLast = paramSpecs.isEmpty() && samplerCards.isEmpty()
                                com.mie.kreaworkbench.ui.components.PileSheet(
                                    stringResource(R.string.pile_tab_lora, loraOnCount, vm.loraEntries.size.coerceAtLeast(1)),
                                    colors.mint,
                                    129.dp,
                                    deep = colors.mintDeep,
                                    fill = loraLast,
                                    bottomPad = if (loraLast) LocalExtraBottom.current else 58.dp,
                                ) {
                                    loraCards.forEachIndexed { index, (nodeId, rows, upstreamName) ->
                                        Text(
                                            stringResource(R.string.lora_card_after, upstreamName),
                                            color = colors.ink.copy(alpha = 0.55f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        if (!hasModelCard && index == 0 && vm.choicesFromCache) {
                                            Text(stringResource(R.string.choice_cache_stale), fontSize = 11.sp, color = colors.ink)
                                        }
                                        if (rows.any { it.slot != null }) {
                                            rows.sortedBy { loraSlotNumber(it.slot) ?: Int.MAX_VALUE }
                                                .forEach { entry -> com.mie.kreaworkbench.ui.screens.custom.PileLoraRow(vm, entry) }
                                            TextButton(onClick = { vm.addLoraSlot(nodeId) }) {
                                                Text(stringResource(R.string.lora_add), color = colors.ink)
                                            }
                                        } else {
                                            val entry = rows.first()
                                            com.mie.kreaworkbench.ui.screens.custom.PileLoraRow(vm, entry)
                                        }
                                    }
                                }
                            }
                            com.mie.kreaworkbench.ui.components.PileSheet(
                                stringResource(R.string.pile_tab_sample),
                                colors.coral,
                                242.dp,
                                deep = colors.coralDeep,
                                fill = sampleLast,
                                bottomPad = LocalExtraBottom.current,
                            ) {
                                PileParamGrid(vm, paramSpecs)
                                samplerCards.forEach { (_, specs, title) ->
                                    Text(title, color = colors.ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                                    PileParamGrid(vm, specs)
                                }
                                Spacer(Modifier.height(12.dp))
                                com.mie.kreaworkbench.ui.components.PileOutlineButton(
                                    stringResource(R.string.restore_defaults),
                                    onClick = { confirmRestore = true },
                                )
                            }
                        }
                    } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (hasModelCard) {
                            GlassCard(padding = 12.dp, glassFields = true) {
                                Text(stringResource(R.string.label_model), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ImmersiveInk)
                                Spacer(Modifier.height(4.dp))
                                // r42：下拉选项还在用本地缓存时提示一句，联网刷新成功后自动消失
                                if (vm.choicesFromCache) {
                                    Text(stringResource(R.string.choice_cache_stale), fontSize = 11.sp, color = ImmersiveInkMuted)
                                    Spacer(Modifier.height(4.dp))
                                }
                                modelHead.forEach { spec -> SpecRow(vm, spec, {}, {}) }
                                modelTail.forEach { spec -> SpecRow(vm, spec, {}, {}) }
                            }
                        }
                        loraCards.forEachIndexed { index, (nodeId, rows, upstreamName) ->
                            GlassCard(padding = 12.dp, glassFields = true) {
                                Text(
                                    stringResource(R.string.lora_card_after, upstreamName),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ImmersiveInk,
                                )
                                Spacer(Modifier.height(4.dp))
                                // 模型卡不在时，把缓存提示挂到第一张 LoRA 卡顶部。
                                if (!hasModelCard && index == 0 && vm.choicesFromCache) {
                                    Text(stringResource(R.string.choice_cache_stale), fontSize = 11.sp, color = ImmersiveInkMuted)
                                    Spacer(Modifier.height(4.dp))
                                }
                                if (rows.any { it.slot != null }) {
                                    rows.sortedBy { loraSlotNumber(it.slot) ?: Int.MAX_VALUE }
                                        .forEach { entry -> LoraToggleRow(vm, entry) }
                                    TextButton(onClick = { vm.addLoraSlot(nodeId) }) {
                                        Text(stringResource(R.string.lora_add))
                                    }
                                } else {
                                    val entry = rows.first()
                                    val spec = vm.specs.firstOrNull { vm.loraEntryForSpec(it)?.key == entry.key }
                                    if (spec != null) SpecRow(vm, spec, {}, {}) else LoraToggleRow(vm, entry)
                                }
                            }
                        }
                        if (paramSpecs.isNotEmpty()) {
                            GlassCard(padding = 12.dp, glassFields = true) {
                                Text(stringResource(R.string.label_params), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ImmersiveInk)
                                Spacer(Modifier.height(4.dp))
                                paramSpecs.forEach { spec -> SpecRow(vm, spec, {}, {}) }
                            }
                        }
                        samplerCards.forEach { (_, specs, title) ->
                            GlassCard(padding = 12.dp, glassFields = true) {
                                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ImmersiveInk)
                                Spacer(Modifier.height(4.dp))
                                specs.forEach { spec -> SpecRow(vm, spec, {}, {}) }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    val restoreShape = RoundedCornerShape(22.dp)
                    Button(
                        onClick = { confirmRestore = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp).clip(restoreShape),
                        shape = restoreShape,
                        // r46：经典下走 Material 默认按钮色（白玻璃底在实心卡上看不见）。
                        colors = if (isClassic()) ButtonDefaults.buttonColors()
                        else ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.18f),
                            contentColor = ImmersiveInk,
                        ),
                        border = if (isClassic()) null else BorderStroke(1.dp, ImmersiveHairline),
                    ) {
                        // r48：文字跟 Button 的 contentColor（经典=onPrimary，毛玻璃=ImmersiveInk），不显式覆写。
                        Text(stringResource(R.string.restore_defaults), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                    }
                    if (vm.message.isNotBlank() && !isPile()) {
                        Spacer(Modifier.height(8.dp))
                        Text(vm.message, color = GlassDanger)
                    }
                    if (!isPile()) {
                        Spacer(Modifier.height(24.dp + LocalExtraBottom.current))
                    }
                }
            }
        }
    }

    if (confirmRestore) {
        GlassAlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text(stringResource(R.string.restore_defaults)) },
            text = { Text(stringResource(R.string.restore_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    vm.restoreDefaults()
                }) { Text(stringResource(R.string.restore_defaults)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun PileParamGrid(vm: CustomModel, specs: List<org.json.JSONObject>) {
    val fats = specs.filter { Specs.type(it) == "int" || Specs.type(it) == "float" }
    val rest = specs.filterNot { Specs.type(it) == "int" || Specs.type(it) == "float" }
    fats.chunked(2).forEach { pair ->
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { spec ->
                Box(Modifier.weight(1f)) { PileParamRow(vm, spec) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    rest.forEach { spec -> PileParamRow(vm, spec) }
}

@Composable
private fun PileParamRow(vm: CustomModel, spec: org.json.JSONObject) {
    val type = Specs.type(spec)
    val key = Specs.key(spec)
    val field = Specs.field(spec)
    val label = when (field) {
        "steps" -> stringResource(R.string.pile_param_steps)
        "cfg" -> stringResource(R.string.pile_param_cfg)
        else -> knownText(Specs.displayFieldLabel(Specs.label(spec), field, Specs.nodeTitle(spec)))
    }
    if (type == "int" || type == "float") {
        val min = (Specs.min(spec) ?: if (type == "int") 0.0 else 0.0)
        val max = (Specs.max(spec) ?: if (type == "int") 50.0 else 10.0)
        val step = Specs.step(spec) ?: if (type == "int") 1.0 else 0.1
        val value = (vm.textValues[key]?.toDoubleOrNull() ?: Specs.defaultNumber(spec)).coerceIn(min, max)
        val text = if (type == "int") value.toInt().toString() else String.format("%.2f", value)
        com.mie.kreaworkbench.ui.components.PileFatSlider(
            title = label,
            value = value.toFloat(),
            valueText = text,
            onValueChange = { raw ->
                val snapped = (min + kotlin.math.round((raw.toDouble() - min) / step) * step).coerceIn(min, max)
                if (type == "int") vm.setIntText(key, snapped.toInt().toString())
                else vm.setFloatText(key, com.mie.kreaworkbench.ui.screens.custom.trimNum(snapped))
                vm.persist()
            },
            valueRange = min.toFloat()..max.toFloat(),
            stacked = true,
        )
    } else if (type == "bool") {
        com.mie.kreaworkbench.ui.components.PileSwitchRow(
            label,
            vm.boolValues[key] ?: Specs.defaultBool(spec),
        ) { vm.setBool(key, it); vm.persist() }
    } else {
        SpecRow(vm, spec, {}, {})
    }
}

@Composable
private fun PileModelRow(vm: CustomModel, spec: org.json.JSONObject) {
    val colors = pileColors()
    val key = Specs.key(spec)
    val label = knownText(Specs.displayFieldLabel(Specs.label(spec), Specs.field(spec), Specs.nodeTitle(spec)))
    val value = vm.textValues[key].orEmpty()
    val choices = vm.modelChoices[key].orEmpty()
    val found = value.isNotBlank() && value in choices
    var open by remember { mutableStateOf(false) }
    val please = stringResource(R.string.please_select)
    val missing = stringResource(R.string.model_missing, value)
    val shown = when {
        choices.isEmpty() -> value
        found -> modelDisplayName(value)
        value.isBlank() -> please
        else -> missing
    }
    val err = value.isNotBlank() && choices.isNotEmpty() && !found
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(76.dp),
            )
            if (choices.isEmpty()) {
                CompactTextField(
                    value = value,
                    onValueChange = { vm.setText(key, it, 400); vm.persist() },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    shown,
                    color = if (err) colors.coralDeep else colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { open = true },
                )
                Icon(
                    Lucide.ChevronDown,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { open = true },
                )
            }
        }
        if (choices.isEmpty() && key in vm.choiceLoadFailed) {
            Text(stringResource(R.string.choices_not_loaded), fontSize = 11.sp, color = colors.ink.copy(alpha = 0.55f))
        } else if (choices.isEmpty()) {
            Text(stringResource(R.string.model_kind_missing, label), fontSize = 11.sp, color = colors.ink.copy(alpha = 0.55f))
        }
    }
    if (open) {
        val labels = if (found) choices else listOf(if (value.isBlank()) please else missing) + choices
        ChoicePickerSheet(
            options = labels,
            selected = if (found) choices.indexOf(value) else 0,
            onDismiss = { open = false },
        ) { i ->
            open = false
            val chosen = if (found) choices.getOrNull(i) else if (i == 0) null else choices.getOrNull(i - 1)
            chosen?.let {
                vm.setText(key, it)
                vm.persist()
            }
        }
    }
}

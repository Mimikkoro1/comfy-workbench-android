package com.mie.kreaworkbench.ui.screens.custom

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.db.ImageRow
import com.mie.kreaworkbench.data.modelDisplayName
import com.mie.kreaworkbench.data.modelFileName
import com.mie.kreaworkbench.data.workflows.Specs
import com.mie.kreaworkbench.data.workflows.loraStrengthKey
import com.mie.kreaworkbench.ui.components.ChoicePickerSheet
import com.mie.kreaworkbench.ui.components.LocalPileGenBridge
import com.mie.kreaworkbench.ui.components.PileDeck
import com.mie.kreaworkbench.ui.components.PileDockOverlap
import com.mie.kreaworkbench.ui.components.PileFatSlider
import com.mie.kreaworkbench.ui.components.PileGenerateUi
import com.mie.kreaworkbench.ui.components.PileSheet
import com.mie.kreaworkbench.ui.components.PileSwitch
import com.mie.kreaworkbench.ui.components.PromptField
import com.mie.kreaworkbench.ui.components.PublishPileGenerate
import com.mie.kreaworkbench.ui.motion.LocalExtraBottom
import com.mie.kreaworkbench.ui.theme.SystemBarAppearance
import com.mie.kreaworkbench.ui.theme.pileColors
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun PileCustomPage(
    vm: CustomModel,
    prompts: List<JSONObject>,
    negatives: List<JSONObject>,
    images: List<JSONObject>,
    videos: List<JSONObject>,
    media: List<ImageRow>,
    summary: String,
    gachaOn: Boolean,
    drawKey: String?,
    libraryLine: String,
    livePreview: android.graphics.Bitmap?,
    livePreviewOn: Boolean,
    failedLine: String?,
    generate: PileGenerateUi,
    chromeVisible: Boolean,
    imeVisible: Boolean = false,
    onGallery: () -> Unit,
    onPickImage: () -> Unit,
    onPickGallery: () -> Unit,
    onPickVideo: () -> Unit,
    onPickVideoGallery: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenTemp: () -> Unit,
    onMore: () -> Unit,
    onLivePreview: (Boolean) -> Unit,
    gachaSummary: String,
    tempPrompt: String,
) {
    val colors = pileColors()
    val bridge = LocalPileGenBridge.current
    DisposableEffect(Unit) {
        onDispose {
            bridge.generate = null
            bridge.onGear = null
        }
    }
    PublishPileGenerate(if (chromeVisible && !imeVisible) generate else null, onMore)
    SystemBarAppearance(dark = true)
    val preview = livePreview?.takeIf { livePreviewOn }
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val shots = media.take(4)
    if (picked > shots.lastIndex) picked = 0
    val heroFile = shots.getOrNull(picked)?.localPath ?: media.firstOrNull()?.localPath
    Box(Modifier.fillMaxSize().background(Color(0xFF1B2320))) {
        PileHero(preview = preview, path = heroFile)
        if (!chromeVisible) return@Box
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth())
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = (LocalExtraBottom.current - PileDockOverlap).coerceAtLeast(0.dp)),
            ) {
                PileDeck(
                    modifier = Modifier.fillMaxWidth(),
                    firstTop = 31.dp,
                    lastFill = false,
                    scroll = false,
                ) {
                    PileSheet(
                        if (media.isEmpty()) stringResource(R.string.title_gallery) else stringResource(R.string.pile_tab_gallery, media.size),
                        colors.sky,
                        242.dp,
                        deep = colors.skyDeep,
                    ) {
                        PileGalleryStrip(
                            shots = shots,
                            selected = picked,
                            onPick = { index ->
                                if (index == picked) onGallery() else picked = index
                            },
                            onGallery = onGallery,
                        )
                    }
                    PileSheet(
                        stringResource(R.string.label_prompt),
                        colors.yellow,
                        16.dp,
                        deep = colors.yellowDeep,
                        bottomPad = 30.dp,
                    ) {
                        if (vm.loading) {
                            Text(stringResource(R.string.state_loading), color = colors.ink, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                        }
                        if (!failedLine.isNullOrBlank()) {
                            Text(failedLine, color = colors.coralDeep, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
                        }
                        if (vm.message.isNotBlank()) {
                            Text(vm.message, color = colors.coralDeep, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
                        }
                        if (gachaOn) {
                            Text(
                                gachaSummary,
                                color = colors.ink,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenFilters).padding(vertical = 4.dp),
                            )
                            if (tempPrompt.isNotBlank()) {
                                Text(
                                    tempPrompt,
                                    color = colors.ink,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 23.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenTemp).padding(bottom = 4.dp),
                                )
                            }
                        } else {
                            val spec = prompts.firstOrNull()
                            if (spec != null) {
                                val key = Specs.key(spec)
                                PromptField(
                                    value = vm.textValues[key].orEmpty(),
                                    onValueChange = {
                                        vm.setText(key, it, Specs.maxChars(spec))
                                        vm.persist()
                                    },
                                    minLines = 2,
                                    maxLines = 3,
                                    compact = true,
                                )
                            }
                            if (drawKey != null) {
                                Spacer(Modifier.height(6.dp))
                                PileDrawChip(
                                    drawing = vm.drawingKey.isNotEmpty(),
                                    libraryLine = libraryLine,
                                    onDraw = { vm.draw(drawKey) },
                                    onOpenLibrary = onOpenLibrary,
                                )
                            }
                        }
                        if (summary.isNotBlank()) {
                            PileSummaryLine(summary, Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PileDrawChip(
    drawing: Boolean,
    libraryLine: String,
    onDraw: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val colors = pileColors()
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.glaze)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (drawing) stringResource(R.string.state_drawing) else stringResource(R.string.action_draw),
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(enabled = !drawing, onClick = onDraw),
        )
        Text(
            libraryLine,
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onOpenLibrary),
        )
    }
}

@Composable
private fun PileSummaryLine(summary: String, modifier: Modifier = Modifier) {
    val colors = pileColors()
    val sep = " · "
    val cut = summary.indexOf(sep)
    val head = if (cut >= 0) summary.substring(0, cut) else summary
    val rest = if (cut >= 0) summary.substring(cut) else ""
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            modelDisplayName(head),
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (rest.isNotBlank()) {
            Text(
                rest,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PileHero(preview: android.graphics.Bitmap?, path: String?) {
    Box(Modifier.fillMaxSize().background(Color(0xFF1B2320))) {
        when {
            preview != null -> Image(
                bitmap = preview.asImageBitmap(),
                contentDescription = stringResource(R.string.settings_live_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            !path.isNullOrBlank() -> AsyncImage(
                model = File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PileGalleryStrip(
    shots: List<ImageRow>,
    selected: Int,
    onPick: (Int) -> Unit,
    onGallery: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(74.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (shots.isEmpty()) {
            Box(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(18.dp)).background(pileColors().glaze).clickable(onClick = onGallery),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.gallery_empty_short), color = pileColors().ink, fontWeight = FontWeight.SemiBold)
            }
        } else {
            repeat(4) { index ->
                val img = shots.getOrNull(index)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(18.dp))
                        .background(pileColors().glaze)
                        .then(if (img != null) Modifier.clickable { onPick(index) } else Modifier.clickable(onClick = onGallery)),
                ) {
                    if (img != null) {
                        AsyncImage(
                            model = File(img.localPath),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(if (index == selected) 1f else 0.82f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PileLoraRow(vm: CustomModel, entry: com.mie.kreaworkbench.data.workflows.LoraEntry) {
    val colors = pileColors()
    val on = vm.loraOn[entry.key] ?: entry.defaultOn
    val file = vm.loraFileOf(entry).ifBlank { entry.fileName }.ifBlank { "LoRA" }
    val field = entry.strengthFields.firstOrNull()
    val sk = field?.let { loraStrengthKey(entry.key, it) }
    val raw = sk?.let { vm.loraStrength[it] }.orEmpty()
    val value = raw.toFloatOrNull() ?: (field?.let { entry.strengthDefaults[it] } ?: 1.0).toFloat()
    val max = maxOf(2f, value, 1f)
    val choices = vm.loraChoices
    val canPick = (entry.slot != null || entry.fileName.isNotBlank()) && choices.isNotEmpty()
    var pickOpen by remember { androidx.compose.runtime.mutableStateOf(false) }
    val trigger = vm.loraTriggerForFile(file).trim()
    Column(Modifier.fillMaxWidth().alpha(if (on) 1f else 0.55f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PileFatSlider(
                title = modelFileName(file),
                value = value.coerceIn(0f, max),
                valueText = String.format("%.2f", value),
                onValueChange = { v ->
                    if (sk != null) {
                        val snapped = ((v / 0.05f).roundToInt() * 0.05f)
                        vm.setLoraStrength(sk, trimNum(snapped.toDouble()))
                    }
                },
                enabled = on,
                valueRange = 0f..max,
                modifier = Modifier.weight(1f),
                onTitleClick = if (canPick) ({ pickOpen = true }) else null,
            )
            PileSwitch(
                checked = on,
                onCheckedChange = { vm.setLoraOn(entry.key, it) },
                contentDescription = stringResource(R.string.lora_toggle_cd),
            )
        }
        if (entry.strengthFields.size > 1) {
            entry.strengthFields.drop(1).forEach { extra ->
                val extraKey = loraStrengthKey(entry.key, extra)
                val extraRaw = vm.loraStrength[extraKey].orEmpty()
                val extraVal = extraRaw.toFloatOrNull() ?: (entry.strengthDefaults[extra] ?: 1.0).toFloat()
                Spacer(Modifier.height(8.dp))
                PileFatSlider(
                    title = extra,
                    value = extraVal.coerceIn(0f, maxOf(2f, extraVal)),
                    valueText = String.format("%.2f", extraVal),
                    onValueChange = { v ->
                        val snapped = ((v / 0.05f).roundToInt() * 0.05f)
                        vm.setLoraStrength(extraKey, trimNum(snapped.toDouble()))
                    },
                    enabled = on,
                    valueRange = 0f..maxOf(2f, extraVal),
                )
            }
        }
        if (trigger.isNotBlank()) {
            Text(
                trigger,
                color = colors.ink,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    if (pickOpen) {
        ChoicePickerSheet(
            options = choices,
            selected = choices.indexOf(file),
            onDismiss = { pickOpen = false },
        ) { i ->
            pickOpen = false
            choices.getOrNull(i)?.let {
                val spec = vm.specs.firstOrNull { spec -> vm.loraEntryForSpec(spec)?.key == entry.key }
                if (spec != null) vm.setText(Specs.key(spec), it) else vm.setLoraFile(entry.key, it)
                vm.persist()
            }
        }
    }
}

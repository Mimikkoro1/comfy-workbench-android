package com.mie.kreaworkbench.data.workflows

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * r60：行主标题显示规则——参数字段名优先。导入页与生成页共用 Specs.displayFieldLabel：
 * 旧定义（label 仍是「节点标题 · 字段」）在显示层还原成字段名，不必重新导入；
 * 用户改名 / 人工短名（含「种子值」等中文短标签）原样显示。
 */
class DisplayFieldLabelTest {

    @Test
    fun blankOrSameAsFieldShowsField() {
        assertEquals("unet_name", Specs.displayFieldLabel("", "unet_name"))
        assertEquals("unet_name", Specs.displayFieldLabel("   ", "unet_name"))
        assertEquals("unet_name", Specs.displayFieldLabel("unet_name", "unet_name"))
    }

    @Test
    fun nodeTitlePrefixedLabelCollapsesToField() {
        // 导入自动生成痕迹：完整等于「节点标题 · 字段」（r60 之前的兜底格式）
        assertEquals(
            "unet_name",
            Specs.displayFieldLabel("① Models · Enzino H3 · unet_name", "unet_name", "① Models · Enzino H3"),
        )
        // 节点标题里有「 · 」也不影响
        assertEquals(
            "steps",
            Specs.displayFieldLabel("KSampler · 采样 · steps", "steps", "KSampler · 采样"),
        )
    }

    @Test
    fun trailingFieldMarkerCollapsesToField() {
        // 旧定义存盘时 node_title 已被 buildDefinition 剥掉，只靠结尾痕迹识别
        assertEquals("denoise", Specs.displayFieldLabel("2 — image to image · denoise", "denoise"))
        assertEquals("prompt", Specs.displayFieldLabel("编辑指令 · prompt", "prompt"))
        // 没有节点标题也不误伤：字段名自身出现在结尾
        assertEquals("seed", Specs.displayFieldLabel("seed", "seed"))
    }

    @Test
    fun recognizedShortLabelsStayUnchanged() {
        // 已识别的短中文标签不改回英文字段名
        assertEquals("种子值", Specs.displayFieldLabel("种子值", "seed"))
        assertEquals("提示词", Specs.displayFieldLabel("提示词", "text"))
        assertEquals("负向提示词", Specs.displayFieldLabel("负向提示词", "text"))
        assertEquals("LoRA", Specs.displayFieldLabel("LoRA", "lora_name"))
        assertEquals("输出尺寸", Specs.displayFieldLabel("输出尺寸", "sizes"))
        assertEquals("参考视频", Specs.displayFieldLabel("参考视频", "video"))
        assertEquals("帧数", Specs.displayFieldLabel("帧数", "length"))
    }

    @Test
    fun userRenameKeepsPriority() {
        // 用户改名的自定义名称原样显示（不以「 · 字段」结尾、不等于字段名）
        assertEquals("我的底模", Specs.displayFieldLabel("我的底模", "ckpt_name", "Checkpoint"))
        assertEquals("强度", Specs.displayFieldLabel("强度", "strength_model"))
    }

    @Test
    fun fieldBlankFallsBackToLabel() {
        // field 为空（异常数据）：label 不是自动生成痕迹就原样显示
        assertEquals("自定义名", Specs.displayFieldLabel("自定义名", ""))
        // 空字段 + 空标签 → 空串（调用方各自兜底，Specs.label 已有 ifBlank{field}）
        assertEquals("", Specs.displayFieldLabel("", ""))
    }
}

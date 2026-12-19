package com.mie.kreaworkbench.data.workflows

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r62：提示词正负向按连线识别（promptRoleOf）+ 已导入定义的运行时纠正（correctPromptRoles）。
 */
class PromptRoleTest {

    /** Krea2 式：7 → KSampler.positive；7 → ConditioningZeroOut 8 → KSampler.negative → 必须判 POSITIVE。 */
    private val krea2ZeroOut = JSONObject(
        """
        {
          "7":{"class_type":"CLIPTextEncode","_meta":{"title":"提示词"},"inputs":{"text":"a cat","clip":["5",0]}},
          "8":{"class_type":"ConditioningZeroOut","_meta":{"title":"空负向"},"inputs":{"conditioning":["7",0]}},
          "12":{"class_type":"KSampler","_meta":{"title":"采样"},"inputs":{"positive":["7",0],"negative":["8",0]}}
        }
        """.trimIndent(),
    )

    /** Moss 式：正向 4 → positive，负向 5 → negative。 */
    private val moss = JSONObject(
        """
        {
          "4":{"class_type":"CLIPTextEncode","_meta":{"title":"正向提示词"},"inputs":{"text":"a cat","clip":["2",0]}},
          "5":{"class_type":"CLIPTextEncode","_meta":{"title":"CLIP文本编码"},"inputs":{"text":"worst quality","clip":["2",0]}},
          "7":{"class_type":"KSampler","inputs":{"positive":["4",0],"negative":["5",0]}}
        }
        """.trimIndent(),
    )

    @Test
    fun krea2ZeroOutPositiveWins() {
        assertEquals(PromptRole.POSITIVE, promptRoleOf(krea2ZeroOut, "7"))
        assertEquals(PromptRole.NEGATIVE, promptRoleOf(krea2ZeroOut, "8"))
    }

    @Test
    fun mossPositiveAndNegative() {
        assertEquals(PromptRole.POSITIVE, promptRoleOf(moss, "4"))
        assertEquals(PromptRole.NEGATIVE, promptRoleOf(moss, "5"))
    }

    @Test
    fun sameNodeFeedingBothIsPositive() {
        val wf = JSONObject(
            """
            {"5":{"class_type":"TextEncodeQwenImage21","inputs":{"prompt":"x"}},
             "7":{"class_type":"KSampler","inputs":{"positive":["5",0],"negative":["5",0]}}}
            """.trimIndent(),
        )
        assertEquals(PromptRole.POSITIVE, promptRoleOf(wf, "5"))
    }

    @Test
    fun upstreamTextNodeFollowsToEncoderRole() {
        val wf = JSONObject(
            """
            {
              "10":{"class_type":"PrimitiveStringMultiline","inputs":{"value":"a cat on the roof"}},
              "11":{"class_type":"PrimitiveStringMultiline","inputs":{"value":"worst quality"}},
              "1":{"class_type":"CLIPTextEncode","inputs":{"text":["10",0]}},
              "2":{"class_type":"CLIPTextEncode","inputs":{"text":["11",0]}},
              "3":{"class_type":"KSampler","inputs":{"positive":["1",0],"negative":["2",0]}}
            }
            """.trimIndent(),
        )
        assertEquals(PromptRole.POSITIVE, promptRoleOf(wf, "10"))
        assertEquals(PromptRole.NEGATIVE, promptRoleOf(wf, "11"))
    }

    @Test
    fun cycleAndDisconnectedReturnNull() {
        val cyclic = JSONObject(
            """
            {"1":{"class_type":"SomeConditioningNode","inputs":{"conditioning":["2",0]}},
             "2":{"class_type":"SomeConditioningNode","inputs":{"conditioning":["1",0]}}}
            """.trimIndent(),
        )
        assertNull(promptRoleOf(cyclic, "1"))
        assertNull(promptRoleOf(krea2ZeroOut, "12"))
        assertNull(promptRoleOf(JSONObject("""{"1":{"class_type":"CLIPTextEncode","inputs":{"text":"x"}}}"""), "1"))
        assertNull(promptRoleOf(krea2ZeroOut, "missing"))
    }

    @Test
    fun importMossNegativeByLinkNotTitle() {
        val specMap = inferSpecs(moss).associateBy { Specs.key(it.spec) }
        val neg = specMap.getValue("5|text").spec
        assertEquals("text", neg.optString("type"))
        assertTrue("kwb_negative", neg.optBoolean("kwb_negative"))
        assertEquals("负向提示词", neg.optString("label"))
        assertTrue("enabled", neg.optBoolean("enabled"))
        // 短文本（11 字符）但连线是正向 → prompt_pool / enabled
        val pos = specMap.getValue("4|text").spec
        assertEquals("prompt_pool", pos.optString("type"))
        assertEquals("提示词", pos.optString("label"))
        assertTrue("enabled", pos.optBoolean("enabled"))
        assertFalse(pos.optBoolean("kwb_negative"))
    }

    @Test
    fun importUpstreamTextNodeAsPrompt() {
        val wf = JSONObject(
            """
            {
              "10":{"class_type":"PrimitiveStringMultiline","_meta":{"title":"文本"},"inputs":{"value":"short"}},
              "1":{"class_type":"CLIPTextEncode","inputs":{"text":["10",0]}},
              "3":{"class_type":"KSampler","inputs":{"positive":["1",0],"negative":["1",0]}}
            }
            """.trimIndent(),
        )
        // 编码节点的 text 是连线 → 不产生候选；上游文本节点的 value 才是提示词
        val m = inferSpecs(wf).associateBy { Specs.key(it.spec) }
        assertFalse(m.containsKey("1|text"))
        val s = m.getValue("10|value").spec
        assertEquals("prompt_pool", s.optString("type"))
        assertEquals("提示词", s.optString("label"))
        assertTrue(s.optBoolean("enabled"))
    }

    @Test
    fun runtimeCorrectionAddsNegativeWithoutRewritingDisk() {
        val neg = JSONObject("""{"node_id":"5","field":"text","type":"prompt_pool","label":"提示词","default":"worst quality"}""")
        val pos = JSONObject("""{"node_id":"4","field":"text","type":"text","label":"text","default":"cat","kwb_negative":true}""")
        val other = JSONObject("""{"node_id":"99","field":"text","type":"text","label":"note","default":"hello"}""")
        val corrected = correctPromptRoles(listOf(neg, pos, other), moss)
        assertTrue("负向被补标", corrected[0].optBoolean("kwb_negative"))
        assertEquals("提示词", corrected[0].optString("label"))
        assertEquals("prompt_pool", corrected[0].optString("type"))
        assertFalse("误标被去掉", corrected[1].has("kwb_negative"))
        assertTrue("判不出的保持原样", corrected[2] === other)
        // 复制的 spec 不改原对象（内存纠正不回写原定义）
        assertFalse(neg.optBoolean("kwb_negative"))
        assertTrue(pos.optBoolean("kwb_negative"))
    }

    @Test
    fun negativePromptFieldStaysNegativeOnSharedQwenNode() {
        val wf = JSONObject(
            """
            {"5":{"class_type":"TextEncodeQwenImage21","inputs":{"prompt":"x","negative_prompt":"bad"}},
             "7":{"class_type":"KSampler","inputs":{"positive":["5",0],"negative":["5",0]}}}
            """.trimIndent(),
        )
        val neg = JSONObject("""{"node_id":"5","field":"negative_prompt","type":"text","label":"负向提示词","kwb_negative":true}""")
        val pos = JSONObject("""{"node_id":"5","field":"prompt","type":"prompt_pool","label":"提示词"}""")
        assertEquals(PromptRole.NEGATIVE, specPromptRole(wf, neg))
        assertEquals(PromptRole.POSITIVE, specPromptRole(wf, pos))
        val corrected = correctPromptRoles(listOf(neg, pos), wf)
        assertTrue(corrected[0].optBoolean("kwb_negative"))
        assertFalse(corrected[1].optBoolean("kwb_negative"))
    }

    private fun builtin(name: String): JSONObject {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(5) {
            val f = File(dir, "src/main/assets/builtin_templates/$name")
            if (f.isFile) return JSONObject(f.readText())
            val f2 = File(dir, "app/src/main/assets/builtin_templates/$name")
            if (f2.isFile) return JSONObject(f2.readText())
            dir = dir.parentFile ?: return@repeat
        }
        error("builtin template not found: $name")
    }

    @Test
    fun builtinTemplatesKeepTheirPromptSides() {
        assertEquals(PromptRole.POSITIVE, promptRoleOf(builtin("Krea2_T2I.json"), "7"))
        assertEquals(PromptRole.POSITIVE, promptRoleOf(builtin("Krea2_I2I.json"), "7"))
        val mossWf = builtin("Moss_T2I.json")
        assertEquals(PromptRole.POSITIVE, promptRoleOf(mossWf, "4"))
        assertEquals(PromptRole.NEGATIVE, promptRoleOf(mossWf, "5"))
        val zimageWf = builtin("Zimage_T2I.json")
        assertEquals(PromptRole.POSITIVE, promptRoleOf(zimageWf, "6"))
        assertEquals(PromptRole.NEGATIVE, promptRoleOf(zimageWf, "7"))
        assertEquals(PromptRole.POSITIVE, promptRoleOf(builtin("Qwen21_T2I.json"), "5"))
        assertEquals(PromptRole.POSITIVE, promptRoleOf(builtin("Qwen21_Edit.json"), "484"))
        // Qwen 的 negative_prompt 字段仍按负向（同节点双输出不误清）
        val qwenDef = inferSpecs(builtin("Qwen21_T2I.json")).map { it.spec }
        val negSpec = qwenDef.first { Specs.field(it) == "negative_prompt" }
        assertTrue(negSpec.optBoolean("kwb_negative"))
        assertEquals(PromptRole.NEGATIVE, specPromptRole(builtin("Qwen21_T2I.json"), negSpec))
        assertTrue("纠正后仍是负向", correctPromptRoles(qwenDef, builtin("Qwen21_T2I.json"))
            .first { Specs.field(it) == "negative_prompt" }.optBoolean("kwb_negative"))
    }
}

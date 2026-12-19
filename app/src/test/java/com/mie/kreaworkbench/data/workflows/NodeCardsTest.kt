package com.mie.kreaworkbench.data.workflows

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r66：LoRA 加载器生效判断、显示名与卡片来源名。 */
class NodeCardsTest {

    private val sample = JSONObject(
        """
        {
          "707": {"class_type":"Power Lora Loader (rgthree)","_meta":{"title":"权重Lora加载器"},"inputs":{"lora_1":{"on":false,"lora":"moody_girl.safetensors","strength":1}}},
          "851": {"class_type":"Power Lora Loader (rgthree)","_meta":{"title":"权重Lora加载器"},"inputs":{"lora_1":{"on":false,"lora":"huihui.safetensors","strength":1}}},
          "924": {"class_type":"Power Lora Loader (rgthree)","_meta":{"title":"权重Lora加载器"},"inputs":{"model":["926",0],"clip":["926",1],"lora_1":{"on":false,"lora":"Beauty.safetensors","strength":1}}},
          "926": {"class_type":"SpectrumMOSSImageAdaptive","_meta":{"title":"Spectrum MOSS-Image (Adaptive)"},"inputs":{"model":["856",0]}},
          "856": {"class_type":"UNETLoader","_meta":{"title":"UNET"},"inputs":{}}
        }
        """.trimIndent(),
    )

    private val sampleSamplers = JSONObject(
        """
        {
          "599": {"class_type":"KSamplerAdvanced","_meta":{"title":"K采样器（高级）"},"inputs":{"noise_seed":["649",0],"steps":18,"cfg":3,"sampler_name":"euler","scheduler":"simple","model":["899",0],"latent_image":["698",0]}},
          "858": {"class_type":"KSamplerAdvanced","_meta":{"title":"K采样器（高级）"},"inputs":{"noise_seed":["771",0],"steps":25,"cfg":3,"sampler_name":"euler","scheduler":"simple","model":["899",0],"latent_image":["647",0]}},
          "649": {"class_type":"Seed (rgthree)","_meta":{"title":"Seed (1ST)"},"inputs":{"seed":420}},
          "771": {"class_type":"SimpleMath+","_meta":{"title":"🔧 Simple Math"},"inputs":{"value":"a+b","a":["649",0],"b":["773",0]}},
          "773": {"class_type":"PrimitiveInt","_meta":{"title":"Seed (2ND)"},"inputs":{"value":69}}
        }
        """.trimIndent(),
    )

    @Test
    fun sampleOnlyLoaderWithWiredModelIsActive() {
        assertFalse(loraLoaderActive(sample, "707"))
        assertFalse(loraLoaderActive(sample, "851"))
        assertTrue(loraLoaderActive(sample, "924"))
        assertEquals("Spectrum MOSS-Image (Adaptive)", loraUpstreamName(sample, "924"))
    }

    @Test
    fun loraMixNodesWithModelLinksAreAllActive() {
        val wf = FixtureLoader.loadWf("lora_mix.workflow.json")
        for (nid in listOf("2", "3", "4", "5", "6", "7")) {
            assertTrue("节点 $nid 应生效", loraLoaderActive(wf, nid))
        }
    }

    @Test
    fun missingOrInvalidModelInputIsInactive() {
        val wf = JSONObject(
            """
            {
              "1": {"class_type":"LoraLoader","inputs":{"model":["99",0]}},
              "2": {"class_type":"LoraLoader","inputs":{"model":42}},
              "3": {"class_type":"LoraLoader","inputs":{"model":"1"}},
              "4": {"class_type":"LoraLoader","inputs":{}}
            }
            """.trimIndent(),
        )
        for (nid in listOf("1", "2", "3", "4", "404")) {
            assertFalse("节点 $nid 不生效", loraLoaderActive(wf, nid))
        }
        assertFalse(loraLoaderActive(wf, "99"))
    }

    @Test
    fun linkShapeMatchesLoraToggleRule() {
        assertTrue(isLink(JSONArray().put("1").put(0)))
        assertTrue(isLink(JSONArray().put("1").put(0.5)))
        assertFalse(isLink("not an array"))
        assertFalse(isLink(JSONArray().put("1")))
        assertFalse(isLink(JSONArray().put(1).put(0)))
        assertFalse(isLink(JSONArray().put("1").put("0")))
        // 只看 model 连线与目标节点是否存在，不额外判断自引用。
        assertTrue(loraLoaderActive(JSONObject().put("1", JSONObject().put("inputs", JSONObject().put("model", JSONArray().put("1").put(0)))), "1"))
    }

    @Test
    fun nodeDisplayNameTrimsTitleAndFallsBackToClassType() {
        val wf = JSONObject(
            """
            {
              "1": {"class_type":"LoaderA","_meta":{"title":"  自定义节点  "},"inputs":{}},
              "2": {"class_type":"LoaderB","_meta":{"title":"   "},"inputs":{}},
              "3": {"class_type":"LoaderC","inputs":{}}
            }
            """.trimIndent(),
        )
        assertEquals("自定义节点", nodeDisplayName(wf, "1"))
        assertEquals("LoaderB", nodeDisplayName(wf, "2"))
        assertEquals("LoaderC", nodeDisplayName(wf, "3"))
        assertEquals("", nodeDisplayName(wf, "404"))
    }

    @Test
    fun getAndSetPrefixesAreStrippedOnlyForGetNodeAndSetNode() {
        val wf = JSONObject(
            """
            {
              "10": {"class_type":"GetNode|KJNodes","_meta":{"title":"Get_MODEL_LORA"},"inputs":{}},
              "11": {"class_type":"SetNode","_meta":{"title":"Set_MODEL_LORA"},"inputs":{}},
              "12": {"class_type":"GetNode","_meta":{"title":"Get_"},"inputs":{}},
              "13": {"class_type":"GetNode","_meta":{"title":"MODEL_LORA"},"inputs":{}},
              "14": {"class_type":"Loader","_meta":{"title":"Get_NOT_SPECIAL"},"inputs":{}},
              "20": {"class_type":"Power Lora Loader (rgthree)","inputs":{"model":["10",0]}},
              "21": {"class_type":"Power Lora Loader (rgthree)","inputs":{"model":["11",0]}},
              "22": {"class_type":"Power Lora Loader (rgthree)","inputs":{"model":["12",0]}},
              "23": {"class_type":"Power Lora Loader (rgthree)","inputs":{"model":["13",0]}},
              "24": {"class_type":"Power Lora Loader (rgthree)","inputs":{"model":["14",0]}},
              "25": {"class_type":"Power Lora Loader (rgthree)","inputs":{"model":["404",0]}}
            }
            """.trimIndent(),
        )
        assertEquals("MODEL_LORA", loraUpstreamName(wf, "20"))
        assertEquals("MODEL_LORA", loraUpstreamName(wf, "21"))
        assertEquals("Get_", loraUpstreamName(wf, "22"))
        assertEquals("MODEL_LORA", loraUpstreamName(wf, "23"))
        assertEquals("Get_NOT_SPECIAL", loraUpstreamName(wf, "24"))
        assertEquals("", loraUpstreamName(wf, "25"))
    }

    @Test
    fun onlyExactSamplerClassesAreSamplers() {
        val classes = listOf(
            "KSampler",
            "KSamplerAdvanced",
            "SamplerCustom",
            "SamplerCustomAdvanced",
            "QwenImage21FastSampler",
            "SamplerCustom|extra",
            "ModelSamplingAuraFlow",
            "KSamplerSelect",
            "OtherSamplingNode",
        )
        val wf = JSONObject()
        classes.forEachIndexed { index, cls ->
            wf.put("$index", JSONObject().put("class_type", cls).put("inputs", JSONObject()))
        }
        for (index in 0..5) assertTrue("${classes[index]} 是采样器", isSamplerNode(wf, "$index"))
        assertFalse(isSamplerNode(wf, "7"))
        assertFalse(isSamplerNode(wf, "8"))
        assertFalse(isSamplerNode(wf, "404"))
    }

    @Test
    fun duplicateSamplerTitlesUseDirectUpstreamDisplayNames() {
        val titles = samplerCardTitles(sampleSamplers, listOf("599", "858"))
        assertEquals("K采样器（高级） · Seed (1ST)", titles.getValue("599"))
        assertEquals("K采样器（高级） · 🔧 Simple Math", titles.getValue("858"))
    }

    @Test
    fun singleSamplerTitleIsJustItsDisplayName() {
        val titles = samplerCardTitles(sampleSamplers, listOf("599"))
        assertEquals(mapOf("599" to "K采样器（高级）"), titles)
    }

    @Test
    fun samplerDistinguisherFallsBackByFieldPriority() {
        val wf = JSONObject(
            """
            {
              "1": {"class_type":"PrimitiveInt","_meta":{"title":"First"},"inputs":{}},
              "2": {"class_type":"PrimitiveInt","_meta":{"title":"Second"},"inputs":{}},
              "3": {"class_type":"PrimitiveInt","_meta":{"title":"Third"},"inputs":{}},
              "10": {"class_type":"KSampler","_meta":{"title":"Same"},"inputs":{"noise_seed":["1",0],"seed":["2",0],"latent_image":["3",0]}},
              "11": {"class_type":"KSampler","_meta":{"title":"Same"},"inputs":{"seed":["2",0],"latent_image":["3",0]}},
              "12": {"class_type":"KSampler","_meta":{"title":"Same"},"inputs":{"latent_image":["3",0]}}
            }
            """.trimIndent(),
        )
        val titles = samplerCardTitles(wf, listOf("10", "11", "12"))
        assertEquals("First", titles.getValue("10").substringAfter(" · "))
        assertEquals("Second", titles.getValue("11").substringAfter(" · "))
        assertEquals("Third", titles.getValue("12").substringAfter(" · "))
    }

    @Test
    fun unavailableOrStillDuplicateDistinguisherUsesNodeId() {
        val wf = JSONObject(
            """
            {
              "1": {"class_type":"PrimitiveInt","_meta":{"title":"Same Seed"},"inputs":{}},
              "10": {"class_type":"KSamplerAdvanced","_meta":{"title":"Sampler"},"inputs":{"noise_seed":["1",0]}},
              "11": {"class_type":"KSamplerAdvanced","_meta":{"title":"Sampler"},"inputs":{"noise_seed":["1",0]}},
              "12": {"class_type":"KSamplerAdvanced","_meta":{"title":"Sampler"},"inputs":{}},
              "13": {"class_type":"KSamplerAdvanced","_meta":{"title":"Sampler"},"inputs":{}}
            }
            """.trimIndent(),
        )
        val titles = samplerCardTitles(wf, listOf("10", "11", "12", "13"))
        assertEquals("Sampler · #10", titles.getValue("10"))
        assertEquals("Sampler · #11", titles.getValue("11"))
        assertEquals("Sampler · #12", titles.getValue("12"))
        assertEquals("Sampler · #13", titles.getValue("13"))
    }

    @Test
    fun mirroredSamplerSpecBelongsToItsMainNode() {
        val specs = inferSpecs(sampleSamplers).map { it.spec }
        val visible = specs.filter {
            Specs.type(it) in setOf("select", "int", "float", "bool") && !it.optBoolean("kwb_gen")
        }
        val samplerSpecs = visible.filter { isSamplerNode(sampleSamplers, Specs.nodeId(it)) }
        val byNode = samplerSpecs.groupBy { Specs.nodeId(it) }
        assertEquals(setOf("599", "858"), byNode.keys)
        assertTrue(byNode.getValue("599").any { Specs.field(it) == "steps" && Specs.defaultNumber(it) == 18.0 })
        assertTrue(byNode.getValue("858").any { Specs.field(it) == "steps" && Specs.defaultNumber(it) == 25.0 })
        val merged = samplerSpecs.first { Specs.field(it) == "cfg" }
        val main = Specs.nodeId(merged)
        val mirrored = Specs.extraTargets(merged).map { it.first }
        assertEquals(setOf("599", "858"), setOf(main) + mirrored)
        assertTrue(byNode.getValue(main).any { it === merged })
        assertTrue((byNode.keys - main).all { node -> byNode.getValue(node).none { it === merged } })
    }
}

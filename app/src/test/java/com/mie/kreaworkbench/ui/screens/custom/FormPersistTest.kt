package com.mie.kreaworkbench.ui.screens.custom

import com.mie.kreaworkbench.data.workflows.RESOLUTION_JSON_KEY
import com.mie.kreaworkbench.data.workflows.ResolutionState
import com.mie.kreaworkbench.data.workflows.parseResolutionJson
import com.mie.kreaworkbench.data.workflows.restoreResolution
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r61 回归：断线（连接失败/loading 挂起）→ 恢复 → 切工作流，参数不再「回溯」。
 * CustomModel 依赖 Android Application 无法在 JVM 实例化，按计划把「该不该写盘、
 * 快照不被后续 restore 污染、loading 与 choices 分离」抽到 FormPersist / buildLastValuesDoc
 * 纯逻辑，这里直接测它们；语义与 CustomModel 的调用点一一对应：
 *  - persist() 调度：FormPersist.canSchedulePersist(boundId, loadedId)
 *  - flushPersist / onCleared 立即刷盘：FormPersist.shouldFlushNow(...)
 *  - bind() 换绑补写上一工作流：FormPersist.shouldFlushPrevious(...)
 *  - 快照落盘前的最后核验：FormPersist.snapshotStillValid(...)
 *  - 刷盘载荷：buildLastValuesDoc(...)（调度当下拍文档，写盘用快照）
 *
 * loadedId 语义：restore() 跑完后内存表单所属的工作流 id；null = 加载中/未绑定。
 * 「choices 还在拉 /object_info」（模拟连接失败挂起）在这个模型里**没有对应参数**——
 * 正是本轮修复：旧实现用 loading（涵盖选项网络）当表单就绪判据，断线时挂数十秒。
 */
class FormPersistTest {

    // ---------- 夹具 ----------

    private fun spec(nodeId: String, field: String, type: String) = JSONObject()
        .put("node_id", nodeId).put("field", field).put("type", type)

    /** 工作流 A 的表单内存（restore 完成态）：一个提示词 + 一个 LoRA 开关。 */
    private fun formA(prompt: String) = FormState(
        specs = listOf(spec("7", "text", "prompt_pool"), spec("9", "flag", "bool")),
        textValues = mapOf("7|text" to prompt, "9|flag" to ""),
        boolValues = mapOf("9|flag" to true),
    )

    /** 工作流 B 的表单内存（自己上次的盘，与 A 完全不同的 key）。 */
    private fun formB() = FormState(
        specs = listOf(spec("3", "seed", "int_random")),
        textValues = mapOf("3|seed" to "42"),
        boolValues = emptyMap(),
    )

    private data class FormState(
        val specs: List<JSONObject>,
        val textValues: Map<String, String>,
        val boolValues: Map<String, Boolean>,
    )

    private fun FormState.doc() = buildLastValuesDoc(
        specs, textValues, boolValues,
        randomOn = emptyMap(), sizesSelected = listOf("1024x1024"), batchSize = 1,
        drawCat = "", drawInc = "", drawExc = "",
        loraOn = emptyMap(), loraStrength = emptyMap(), loraFile = emptyMap(), loraAdded = emptyList(),
    )

    // ---------- 场景 1：模拟连接失败挂起（choices 还在拉），flush 必须把新值写盘 ----------

    @Test
    fun `flush writes pending edit even while choices are still loading`() {
        // 表单已 restore（loadedId == boundId == "a"），/object_info 还在超时挂起、防抖 job 活着。
        // 门里没有 choices / loading 参数——断线挂多久都不影响落盘（r61 洞 1/洞 2）。
        assertTrue(FormPersist.shouldFlushNow("a", "a", pending = true, specsEmpty = false))
        // 刷盘载荷是挂起编辑的新值，不是盘上的旧快照
        val doc = formA(prompt = "新提示词（断线前改的）").doc()
        assertEquals("新提示词（断线前改的）", doc.getJSONObject("values").optString("7|text"))
        // r58.1 准入的另一半仍然成立：没有挂起编辑就不写
        assertFalse(FormPersist.shouldFlushNow("a", "a", pending = false, specsEmpty = false))
    }

    // ---------- 场景 2：重连后切工作流，previous 的新值必落盘、新工作流读到自己的盘 ----------

    @Test
    fun `rebind flushes ready previous even when debounce job is gone`() {
        // 旧实现只在 persistJob 还活着时才刷 previous（断线窗口里防抖可能已被 flush
        // 取消过或早已跑完）——现在只要 previous 表单已 restore 完成就写。
        assertTrue(FormPersist.shouldFlushPrevious("a", "a", specsEmpty = false))
        // 换绑当下拍的快照是 A 的新值
        val snapDoc = formA(prompt = "A 的新提示词").doc()
        assertEquals("A 的新提示词", snapDoc.getJSONObject("values").optString("7|text"))
    }

    @Test
    fun `snapshot is not polluted by later restore of another workflow`() {
        // 换绑瞬间拍下 A 的快照 → 随后 restore(B) 把内存整个换成 B 的表单 →
        // 快照必须还是 A 的内容（写盘用快照，不读后来的活内存），B 的文档装的是 B 的值，
        // 谁也不会把 A 的值写进 B 的 last_values.json（防串写）。
        val mapsA = formA(prompt = "A 的新提示词")
        val snapDoc = mapsA.doc()
        val docB = formB().doc()
        assertEquals("A 的新提示词", snapDoc.getJSONObject("values").optString("7|text"))
        assertFalse(snapDoc.getJSONObject("values").has("3|seed"))
        assertEquals(42L, docB.getJSONObject("values").optLong("3|seed"))
        assertFalse(docB.getJSONObject("values").has("7|text"))
        // 快照 id 与就绪表单 id 对不上（已换绑）就丢弃：writeSnapshot 的最后核验
        assertFalse(FormPersist.snapshotStillValid("a", loadedId = "b"))
        assertFalse(FormPersist.snapshotStillValid("a", loadedId = null))
        assertTrue(FormPersist.snapshotStillValid("a", loadedId = "a"))
    }

    // ---------- 场景 3：正常（不断线）切换不受影响 ----------

    @Test
    fun `normal switch still schedules flushes and round trips values`() {
        // 已就绪：编辑可以挂防抖、到期落盘
        assertTrue(FormPersist.canSchedulePersist("a", "a"))
        // 换绑窗口（boundId 已指向 B、B 还没 restore 完）：不挂 job——
        // 此时拍到的不是 B 的表单，写盘会串写
        assertFalse(FormPersist.canSchedulePersist("b", "a"))
        assertFalse(FormPersist.canSchedulePersist("b", null))
        // B restore 完成：恢复正常
        assertTrue(FormPersist.canSchedulePersist("b", "b"))
        // A → B → 切回 A：A 的值在（换绑快照已把 A 的新值写进 A 的盘）
        val docA = formA(prompt = "A 的新提示词").doc()
        val docB = formB().doc()
        assertEquals("A 的新提示词", docA.getJSONObject("values").optString("7|text"))
        assertEquals(42L, docB.getJSONObject("values").optLong("3|seed"))
    }

    // ---------- 场景 4：r58.1 回归——restore 未完成不得用空表单/残值盖盘 ----------

    @Test
    fun `flush and rebind stay no-op while restore has not finished`() {
        // 表单还没 restore（loadedId = null）：即使有挂起编辑也不写（内存可能是空表单/上一工作流残值）
        assertFalse(FormPersist.shouldFlushNow("a", null, pending = true, specsEmpty = false))
        assertFalse(FormPersist.shouldFlushNow("a", null, pending = true, specsEmpty = true))
        assertFalse(FormPersist.shouldFlushNow("a", "b", pending = true, specsEmpty = false))
        // 未绑定 / 空 specs 不动
        assertFalse(FormPersist.shouldFlushNow(null, null, pending = true, specsEmpty = false))
        assertFalse(FormPersist.shouldFlushNow("a", "a", pending = true, specsEmpty = true))
        // 换绑时 previous 尚未就绪（首次绑定 / 上一轮 restore 在途）不写 previous 的盘
        assertFalse(FormPersist.shouldFlushPrevious("a", null, specsEmpty = false))
        assertFalse(FormPersist.shouldFlushPrevious("a", "b", specsEmpty = false))
        assertFalse(FormPersist.shouldFlushPrevious(null, null, specsEmpty = false))
        assertFalse(FormPersist.shouldFlushPrevious("a", "a", specsEmpty = true))
        // 兜底：就算过期防抖 job 在换绑后自己醒过来，快照 id 核验也把它挡住
        assertFalse(FormPersist.snapshotStillValid("a", loadedId = null))
    }

    // ---------- 刷盘载荷：类型映射与 LoRA 私有键（persistNow 原语义锁定） ----------

    @Test
    fun `doc maps every spec type and copies collections`() {
        val specs = listOf(
            spec("1", "text", "text"),
            spec("2", "neg", "text"),
            spec("3", "pool", "prompt_pool"),
            spec("4", "sel", "select"),
            spec("5", "mdl", "model"),
            spec("6", "steps", "int"),
            spec("7", "seed", "int_random"),
            spec("8", "cfg", "float"),
            spec("9", "on", "bool"),
            spec("10", "sizes", "image_sizes"),
        )
        val textValues = HashMap(mapOf(
            "1|text" to "hello", "2|neg" to "bad", "3|pool" to "pool text",
            "4|sel" to "euler", "5|mdl" to "x.safetensors",
            "6|steps" to "20", "7|seed" to "abc", "8|cfg" to "7.5",
        ))
        val boolValues = HashMap(mapOf("9|on" to true))
        val randomOn = HashMap(mapOf("7|seed" to false))
        val sizes = ArrayList(listOf("1024x1024"))
        val loraOn = HashMap(mapOf("L1" to true))
        val loraStrength = HashMap(mapOf("L1" to "0.8", "L2" to "NaN"))
        val loraFile = HashMap(mapOf("L1" to "a.safetensors", "L2" to ""))
        val loraAdded = ArrayList(listOf("L1"))

        val doc = buildLastValuesDoc(
            specs, textValues, boolValues, randomOn, sizes, 3,
            "风景", "inc1", "exc1", loraOn, loraStrength, loraFile, loraAdded,
        )
        val values = doc.getJSONObject("values")
        assertEquals("hello", values.optString("1|text"))
        assertEquals("bad", values.optString("2|neg"))
        assertEquals("pool text", values.optString("3|pool"))
        assertEquals("euler", values.optString("4|sel"))
        assertEquals("x.safetensors", values.optString("5|mdl"))
        assertEquals(20L, values.optLong("6|steps"))
        assertEquals(0L, values.optLong("7|seed")) // 非数字 → 0（原语义）
        assertEquals(7.5, values.optDouble("8|cfg"), 0.0)
        assertTrue(values.optBoolean("9|on"))
        assertEquals("1024x1024", values.optJSONArray("10|sizes")!!.optString(0))
        assertEquals(3, doc.optInt("batch"))
        assertEquals(listOf("1024x1024"), doc.optJSONArray("sizes")!!.let { a -> List(a.length()) { a.optString(it) } })
        assertEquals(false, doc.getJSONObject("random").optBoolean("7|seed"))
        assertEquals("风景", doc.getJSONObject("kwb_draw_filter").optString("cat"))
        assertEquals("inc1", doc.getJSONObject("kwb_draw_filter").optString("inc"))
        assertEquals("exc1", doc.getJSONObject("kwb_draw_filter").optString("exc"))
        val loraOnDoc = doc.getJSONObject("kwb_lora_on")
        assertTrue(loraOnDoc.optBoolean("L1"))
        val strengthDoc = doc.getJSONObject("kwb_lora_strength")
        assertEquals(0.8, strengthDoc.optDouble("L1"), 0.0)
        assertFalse(strengthDoc.has("L2")) // 非法强度不存（原语义）
        val fileDoc = doc.getJSONObject("kwb_lora_file")
        assertEquals("a.safetensors", fileDoc.optString("L1"))
        assertFalse(fileDoc.has("L2")) // 空文件名不存（原语义）
        assertEquals("L1", doc.optJSONArray("kwb_lora_added")!!.optString(0))

        // 快照语义：文档不持有传入集合的引用——之后 restore/换联改内存（甚至原地改集合）也不污染已拍快照
        textValues["1|text"] = "被 restore 覆盖的值"
        boolValues.clear()
        sizes.clear()
        loraAdded.clear()
        assertEquals("hello", doc.getJSONObject("values").optString("1|text"))
        assertTrue(doc.getJSONObject("values").optBoolean("9|on"))
        assertEquals("1024x1024", doc.optJSONArray("sizes")!!.optString(0))
        assertEquals("L1", doc.optJSONArray("kwb_lora_added")!!.optString(0))
    }

    // ---------- r63：选择器状态存 last_values 私有键 kwb_resolution，不进 values ----------

    @Test
    fun `doc stores kwb_resolution private key and round trips without touching values`() {
        val specs = listOf(spec("9", "sizes", "image_sizes"))
        val state = ResolutionState("9:16 (Portrait Widescreen)", 1.0, 8, custom = false)
        val doc = buildLastValuesDoc(
            specs, emptyMap(), emptyMap(), emptyMap(),
            sizesSelected = listOf("768x1368"), batchSize = 2,
            drawCat = "", drawInc = "", drawExc = "",
            loraOn = emptyMap(), loraStrength = emptyMap(), loraFile = emptyMap(), loraAdded = emptyList(),
            resolution = state,
        )
        val res = doc.getJSONObject(RESOLUTION_JSON_KEY)
        assertEquals("9:16 (Portrait Widescreen)", res.getString("aspect"))
        assertEquals(1.0, res.getDouble("mp"), 1e-9)
        assertEquals(8, res.getInt("multiple"))
        assertFalse(res.getBoolean("custom"))
        // 不进 values：values 里只有 spec 键
        val values = doc.getJSONObject("values")
        assertEquals(setOf("9|sizes"), values.keys().asSequence().toSet())
        assertEquals("768x1368", values.getJSONArray("9|sizes").getString(0))
        // 读回：同一状态、同一最终宽高
        assertEquals(state, parseResolutionJson(res))
        val restored = restoreResolution(doc, listOf("768x1368"), 1152, 1728)
        assertEquals(state, restored.state)
        assertEquals("768x1368", restored.size)
    }

    @Test
    fun `doc omits kwb_resolution when selector is inactive and keeps custom flag`() {
        val doc = buildLastValuesDoc(
            emptyList(), emptyMap(), emptyMap(), emptyMap(),
            sizesSelected = listOf("1216x1728"), batchSize = 1,
            drawCat = "", drawInc = "", drawExc = "",
            loraOn = emptyMap(), loraStrength = emptyMap(), loraFile = emptyMap(), loraAdded = emptyList(),
        )
        assertFalse("视频 / 自带选择器：不写私有键", doc.has(RESOLUTION_JSON_KEY))

        val custom = ResolutionState("2:3 (Portrait Photo)", 2.0, 8, custom = true)
        val doc2 = buildLastValuesDoc(
            emptyList(), emptyMap(), emptyMap(), emptyMap(),
            sizesSelected = listOf("1216x1728"), batchSize = 1,
            drawCat = "", drawInc = "", drawExc = "",
            loraOn = emptyMap(), loraStrength = emptyMap(), loraFile = emptyMap(), loraAdded = emptyList(),
            resolution = custom,
        )
        assertTrue(doc2.getJSONObject(RESOLUTION_JSON_KEY).getBoolean("custom"))
        val restored = restoreResolution(doc2, listOf("1216x1728"), 1152, 1728)
        assertTrue(restored.state.custom)
        assertEquals("1216x1728", restored.size)
    }
}

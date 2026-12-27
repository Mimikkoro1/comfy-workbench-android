package com.mie.kreaworkbench.data.workflows

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 全局 LoRA 触发词绑定存储（r68）：持久化在 `filesDir/lora_triggers.json`，不随工作流删改或「恢复默认」清除。
 * 写盘走临时文件 + rename 原子替换（与 WorkflowStore.saveValues 一致）。
 */
class LoraTriggerStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "lora_triggers.json"))

    private val lock = Any()

    suspend fun load(): Map<String, String> = withContext(Dispatchers.IO) {
        synchronized(lock) { loadSync() }
    }

    suspend fun save(bindings: Map<String, String>) = withContext(Dispatchers.IO) {
        synchronized(lock) { saveSync(bindings) }
    }

    fun loadSync(): Map<String, String> = synchronized(lock) {
        if (!file.isFile) return emptyMap()
        return try {
            parseLoraTriggersJson(file.readText())
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveSync(bindings: Map<String, String>) = synchronized(lock) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent ?: File("."), "${file.name}.tmp")
        tmp.writeText(encodeLoraTriggersJson(bindings))
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}

package com.mie.kreaworkbench.data.workflows

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 全局 LoRA 触发词与强度绑定存储：持久化在 `filesDir/lora_triggers.json` 与 `filesDir/lora_strengths.json`，
 * 不随工作流删改或「恢复默认」清除。写盘走临时文件 + rename 原子替换。
 */
class LoraTriggerStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "lora_triggers.json"))

    private val strengthsFile: File = File(file.parentFile ?: File("."), "lora_strengths.json")
    private val lock = Any()

    suspend fun load(): Map<String, String> = withContext(Dispatchers.IO) {
        synchronized(lock) { loadSync() }
    }

    suspend fun save(bindings: Map<String, String>) = withContext(Dispatchers.IO) {
        synchronized(lock) { saveSync(bindings) }
    }

    suspend fun loadStrengths(): Map<String, String> = withContext(Dispatchers.IO) {
        synchronized(lock) { loadStrengthsSync() }
    }

    suspend fun saveStrengths(bindings: Map<String, String>) = withContext(Dispatchers.IO) {
        synchronized(lock) { saveStrengthsSync(bindings) }
    }

    fun loadSync(): Map<String, String> = synchronized(lock) { loadMap(file) }

    fun saveSync(bindings: Map<String, String>) = synchronized(lock) { saveMap(file, bindings) }

    fun loadStrengthsSync(): Map<String, String> = synchronized(lock) { loadMap(strengthsFile) }

    fun saveStrengthsSync(bindings: Map<String, String>) = synchronized(lock) { saveMap(strengthsFile, bindings) }

    private fun loadMap(target: File): Map<String, String> {
        if (!target.isFile) return emptyMap()
        return try {
            parseLoraTriggersJson(target.readText())
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveMap(target: File, bindings: Map<String, String>) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent ?: File("."), "${target.name}.tmp")
        tmp.writeText(encodeLoraTriggersJson(bindings))
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }
}
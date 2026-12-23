package com.github.tvbox.osc.cache

import com.github.tvbox.osc.data.AppDataManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

object CacheManager {
    private fun toObject(data: ByteArray): Any? {
        return try {
            ObjectInputStream(ByteArrayInputStream(data)).use { it.readObject() }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun <T> toByteArray(body: T): ByteArray {
        return try {
            ByteArrayOutputStream().use { baos ->
                ObjectOutputStream(baos).use { it.writeObject(body) }
                baos.toByteArray()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            ByteArray(0)
        }
    }

    @JvmStatic
    fun <T> delete(key: String?, body: T) {
        val cache = Cache().apply {
            this.key = key.orEmpty()
            data = toByteArray(body)
        }
        AppDataManager.get().getCacheDao().delete(cache)
    }

    @JvmStatic
    fun <T> save(key: String?, body: T) {
        val cache = Cache().apply {
            this.key = key.orEmpty()
            data = toByteArray(body)
        }
        AppDataManager.get().getCacheDao().save(cache)
    }

    @JvmStatic
    fun getCache(key: String?): Any? {
        val cache = AppDataManager.get().getCacheDao().getCache(key.orEmpty()) ?: return null
        val bytes = cache.data ?: return null
        return toObject(bytes)
    }
}

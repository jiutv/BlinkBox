package com.github.tvbox.osc.cache

import com.github.tvbox.osc.data.AppDataManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class CacheManager {
    companion object {
        private fun toObject(data: ByteArray): Any? {
            var bais: ByteArrayInputStream? = null
            var ois: ObjectInputStream? = null
            return try {
                bais = ByteArrayInputStream(data)
                ois = ObjectInputStream(bais)
                ois.readObject()
            } catch (e: Exception) {
                e.printStackTrace(); null
            } finally {
                try { bais?.close() } catch (_: Exception) {}
                try { ois?.close() } catch (_: Exception) {}
            }
        }

        private fun <T> toByteArray(body: T): ByteArray {
            var baos: ByteArrayOutputStream? = null
            var oos: ObjectOutputStream? = null
            return try {
                baos = ByteArrayOutputStream()
                oos = ObjectOutputStream(baos)
                oos.writeObject(body)
                oos.flush()
                baos.toByteArray()
            } catch (e: Exception) {
                e.printStackTrace(); ByteArray(0)
            } finally {
                try { baos?.close() } catch (_: Exception) {}
                try { oos?.close() } catch (_: Exception) {}
            }
        }

        @JvmStatic
        fun <T> delete(key: String, body: T) {
            val cache = Cache()
            cache.key = key
            cache.data = toByteArray(body)
            AppDataManager.get().getCacheDao().delete(cache)
        }

        @JvmStatic
        fun <T> save(key: String, body: T) {
            val cache = Cache()
            cache.key = key
            cache.data = toByteArray(body)
            AppDataManager.get().getCacheDao().save(cache)
        }

        @JvmStatic
        fun getCache(key: String): Any? {
            val cache = AppDataManager.get().getCacheDao().getCache(key) ?: return null
            return cache.data?.let { toObject(it) }
        }
    }
}

package com.github.tvbox.osc.cache

import android.text.TextUtils
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.google.gson.ExclusionStrategy
import com.google.gson.FieldAttributes
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.orhanobut.hawk.Hawk

object RoomDataManger {
    private val vodInfoStrategy = object : ExclusionStrategy {
        override fun shouldSkipField(field: FieldAttributes): Boolean {
            if (field.declaringClass == VodInfo::class.java && field.name == "seriesFlags") return true
            if (field.declaringClass == VodInfo::class.java && field.name == "seriesMap") return true
            return false
        }

        override fun shouldSkipClass(clazz: Class<*>?): Boolean = false
    }

    private fun getVodInfoGson(): Gson =
        GsonBuilder().addSerializationExclusionStrategy(vodInfoStrategy).create()

    @JvmStatic
    fun insertVodRecord(sourceKey: String?, vodInfo: VodInfo) {
        val dao = AppDataManager.get().vodRecordDao
        if (Hawk.get(HawkConfig.HISTORY_MERGE, false)) {
            removeSameNameVodRecords(dao, sourceKey, vodInfo)
        }
        var record = dao.getVodRecord(sourceKey ?: "", vodInfo.id ?: "") ?: VodRecord()
        record.sourceKey = sourceKey
        record.vodId = vodInfo.id
        record.updateTime = System.currentTimeMillis()
        record.dataJson = getVodInfoGson().toJson(vodInfo)
        dao.insert(record)
    }

    @JvmStatic
    fun getVodInfo(sourceKey: String?, vodId: String?): VodInfo? {
        val record = AppDataManager.get().vodRecordDao.getVodRecord(sourceKey ?: "", vodId ?: "")
        try {
            val json = record?.dataJson
            if (!json.isNullOrEmpty()) {
                val type = object : TypeToken<VodInfo>() {}.type
                val vodInfo = getVodInfoGson().fromJson<VodInfo>(json, type)
                if (vodInfo.name == null) return null
                return vodInfo
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    @JvmStatic
    fun deleteVodRecord(sourceKey: String?, vodInfo: VodInfo) {
        val record = AppDataManager.get().vodRecordDao.getVodRecord(sourceKey ?: "", vodInfo.id ?: "")
        if (record != null) {
            AppDataManager.get().vodRecordDao.delete(record)
        }
    }

    @JvmStatic
    fun getAllVodRecord(limit: Int): List<VodInfo> {
        val dao = AppDataManager.get().vodRecordDao
        val index: Int = Hawk.get(HawkConfig.HISTORY_NUM, 0)
        val hisNum: Int = HistoryHelper.getHisNum(index)
        val recordList = dao.getAll(Int.MAX_VALUE)
        val vodInfoList = ArrayList<VodInfo>()
        val historyMerge = Hawk.get<Boolean>(HawkConfig.HISTORY_MERGE, false)
        val historyNames: MutableSet<String>? = if (historyMerge) HashSet() else null
        for (record in recordList) {
            var info: VodInfo? = null
            try {
                val json = record.dataJson
                if (!TextUtils.isEmpty(json)) {
                    val type = object : TypeToken<VodInfo>() {}.type
                    info = getVodInfoGson().fromJson<VodInfo>(json, type)
                    info?.sourceKey = record.sourceKey ?: ""
                    if (info?.name == null) info = null
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            val name = getVodRecordName(info)
            if (info != null) {
                if (!historyMerge || name.isEmpty() || historyNames?.add(name) == true) {
                    vodInfoList.add(info)
                }
            }
        }
        if (dao.getCount() > hisNum) {
            dao.reserver(hisNum)
        }
        val size = minOf(vodInfoList.size, minOf(limit, hisNum)).coerceAtLeast(0)
        return ArrayList(vodInfoList.subList(0, size))
    }

    private fun removeSameNameVodRecords(dao: VodRecordDao, sourceKey: String?, vodInfo: VodInfo) {
        val name = getVodRecordName(vodInfo)
        if (name.isEmpty()) return
        val type = object : TypeToken<VodInfo>() {}.type
        for (record in dao.getAll(Int.MAX_VALUE)) {
            if (TextUtils.equals(sourceKey, record.sourceKey) && TextUtils.equals(vodInfo.id, record.vodId)) {
                continue
            }
            try {
                val history = getVodInfoGson().fromJson<VodInfo>(record.dataJson, type)
                if (TextUtils.equals(name, getVodRecordName(history))) {
                    dao.delete(record)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun getVodRecordName(vodInfo: VodInfo?): String {
        val name = vodInfo?.name ?: return ""
        return name.trim()
    }

    @JvmStatic
    fun insertVodCollect(sourceKey: String?, vodInfo: VodInfo) {
        val dao = AppDataManager.get().vodCollectDao
        val exist = dao.getVodCollect(sourceKey ?: "", vodInfo.id ?: "")
        if (exist != null) return
        val record = VodCollect().apply {
            this.sourceKey = sourceKey
            vodId = vodInfo.id
            updateTime = System.currentTimeMillis()
            name = vodInfo.name
            pic = vodInfo.pic
        }
        dao.insert(record)
    }

    @JvmStatic
    fun deleteVodCollect(id: Int) {
        AppDataManager.get().vodCollectDao.delete(id)
    }

    @JvmStatic
    fun deleteVodCollect(sourceKey: String?, vodInfo: VodInfo) {
        val record = AppDataManager.get().vodCollectDao.getVodCollect(sourceKey ?: "", vodInfo.id ?: "")
        if (record != null) {
            AppDataManager.get().vodCollectDao.delete(record)
        }
    }

    @JvmStatic
    fun deleteVodCollectAll() {
        AppDataManager.get().vodCollectDao.deleteAll()
    }

    @JvmStatic
    fun deleteVodRecordAll() {
        AppDataManager.get().vodRecordDao.deleteAll()
    }

    @JvmStatic
    fun isVodCollect(sourceKey: String?, vodId: String?): Boolean {
        val record = AppDataManager.get().vodCollectDao.getVodCollect(sourceKey ?: "", vodId ?: "")
        return record != null
    }

    @JvmStatic
    fun getAllVodCollect(): List<VodCollect> =
        AppDataManager.get().vodCollectDao.getAll()
}

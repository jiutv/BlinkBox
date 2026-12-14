package com.github.tvbox.osc.cache

import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.data.AppDataManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.ArrayList

class RoomDataManger {
    companion object {
        @JvmStatic
        fun saveVod(sourceKey: String, vodInfo: VodInfo) {
            val dataManager = AppDataManager.get()
            val vodRecord = VodRecord()
            vodRecord.updateTime = System.currentTimeMillis()
            vodRecord.sourceKey = sourceKey
            vodRecord.vodId = vodInfo.id
            vodInfo.sourceKey = sourceKey
            vodRecord.dataJson = Gson().toJson(vodInfo)
            val oldVodRecord = dataManager.vodRecordDao()
                .getVodRecord(sourceKey, vodInfo.id)
            if (oldVodRecord != null) {
                vodRecord.id = oldVodRecord.id
                dataManager.vodRecordDao().insert(vodRecord)
            } else {
                try {
                    dataManager.vodRecordDao().insert(vodRecord)
                    val count = dataManager.vodRecordDao().count()
                    val countLimit = 2000
                    if (count > countLimit) dataManager.vodRecordDao().reserver(countLimit)
                } catch (e: Throwable) {
                    e.printStackTrace()
                }
            }
        }

        @JvmStatic
        fun saveVod(sourceKey: String, vodInfo: VodInfo, limit: Int) {
            val dataManager = AppDataManager.get()
            val vodRecord = VodRecord()
            vodRecord.updateTime = System.currentTimeMillis()
            vodRecord.sourceKey = sourceKey
            vodRecord.vodId = vodInfo.id
            vodInfo.sourceKey = sourceKey
            vodRecord.dataJson = Gson().toJson(vodInfo)
            val oldVodRecord = dataManager.vodRecordDao()
                .getVodRecord(sourceKey, vodInfo.id)
            if (oldVodRecord != null) {
                vodRecord.id = oldVodRecord.id
                dataManager.vodRecordDao().insert(vodRecord)
            } else {
                dataManager.vodRecordDao().insert(vodRecord)
                dataManager.vodRecordDao().reserver(limit)
            }
        }

        @JvmStatic
        fun getVodInfo(sourceKey: String, vodId: String): VodInfo? {
            val vodRecord = AppDataManager.get().vodRecordDao().getVodRecord(sourceKey, vodId)
                ?: return null
            val vodInfo: VodInfo = Gson().fromJson(vodRecord.dataJson, object : TypeToken<VodInfo>() {}.type)
            vodInfo.sourceKey = sourceKey
            return vodInfo
        }

        @JvmStatic
        fun getHistoryVodInfos(sourceKey: String?): List<VodInfo> {
            val vodInfoList = ArrayList<VodInfo>()
            val recordList = AppDataManager.get().vodRecordDao().allRecords
            for (vodRecord in recordList) {
                val vodInfo: VodInfo = Gson().fromJson(vodRecord.dataJson, object : TypeToken<VodInfo>() {}.type)
                vodInfo.sourceKey = vodRecord.sourceKey
                vodInfo.updateTime = vodRecord.updateTime
                if (sourceKey == null) {
                    vodInfoList.add(vodInfo)
                } else if (sourceKey == vodInfo.sourceKey) {
                    vodInfoList.add(vodInfo)
                }
            }
            return vodInfoList
        }

        @JvmStatic
        fun delHistoryVodInfos(sourceKey: String, vodId: String) {
            val vodRecord = AppDataManager.get().vodRecordDao().getVodRecord(sourceKey, vodId)
                ?: return
            AppDataManager.get().vodRecordDao().delete(vodRecord)
        }

        @JvmStatic
        fun delHistoryVodInfosAll() {
            AppDataManager.get().vodRecordDao().deleteAll()
        }

        @JvmStatic
        fun getVodCollect(sourceKey: String, vodId: String): VodCollect? {
            return AppDataManager.get().vodCollectDao().getVodCollect(sourceKey, vodId)
        }

        @JvmStatic
        fun isVodCollect(sourceKey: String, vodId: String): Boolean {
            return AppDataManager.get().vodCollectDao().getVodCollect(sourceKey, vodId) != null
        }

        @JvmStatic
        fun getVodCollects(sourceKey: String?): List<VodCollect> {
            val collectList = AppDataManager.get().vodCollectDao().allCollect
            return if (sourceKey == null) collectList
            else collectList.filter { it.sourceKey == sourceKey }
        }

        @JvmStatic
        fun saveVodCollect(sourceKey: String, vodInfo: VodInfo) {
            val collect = VodCollect()
            collect.vodId = vodInfo.id
            collect.name = vodInfo.name
            collect.pic = vodInfo.pic
            collect.sourceKey = sourceKey
            collect.updateTime = System.currentTimeMillis()
            val oldCollect = AppDataManager.get().vodCollectDao().getVodCollect(sourceKey, vodInfo.id)
            if (oldCollect != null) collect.id = oldCollect.id
            AppDataManager.get().vodCollectDao().insert(collect)
        }

        @JvmStatic
        fun delVodCollect(sourceKey: String, vodId: String) {
            val oldCollect = AppDataManager.get().vodCollectDao().getVodCollect(sourceKey, vodId) ?: return
            AppDataManager.get().vodCollectDao().delete(oldCollect.id)
        }

        @JvmStatic
        fun delVodCollectAll() {
            AppDataManager.get().vodCollectDao().deleteAll()
        }
    }
}

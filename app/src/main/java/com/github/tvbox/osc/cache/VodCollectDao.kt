package com.github.tvbox.osc.cache

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface VodCollectDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(record: VodCollect): Long

    @Query("select * from vodCollect  order by updateTime desc")
    fun getAll(): List<VodCollect>

    @Query("select * from vodCollect where `id`=?")
    fun getVodCollect(id: Int): VodCollect?

    @Query("delete from vodCollect where `id`=?")
    fun delete(id: Int)

    @Query("select * from vodCollect where `sourceKey`=? and `vodId`=?")
    fun getVodCollect(sourceKey: String, vodId: String): VodCollect?

    @Delete
    fun delete(record: VodCollect): Int

    @Query("DELETE FROM vodCollect")
    fun deleteAll()
}

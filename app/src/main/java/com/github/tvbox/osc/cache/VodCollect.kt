package com.github.tvbox.osc.cache

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vodCollect")
class VodCollect : java.io.Serializable {
    @PrimaryKey(autoGenerate = true)
    @JvmField var id: Int = 0

    @ColumnInfo(name = "vodId")
    @JvmField var vodId: String? = null

    @ColumnInfo(name = "updateTime")
    @JvmField var updateTime: Long = 0L

    @ColumnInfo(name = "sourceKey")
    @JvmField var sourceKey: String? = null

    @ColumnInfo(name = "name")
    @JvmField var name: String? = null

    @ColumnInfo(name = "pic")
    @JvmField var pic: String? = null
}

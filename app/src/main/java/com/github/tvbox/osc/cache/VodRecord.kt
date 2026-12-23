package com.github.tvbox.osc.cache

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.Serializable

@Entity(tableName = "vodRecord")
class VodRecord : Serializable {
    @PrimaryKey(autoGenerate = true)
    var id: Int = 0

    @ColumnInfo(name = "vodId")
    var vodId: String? = null

    @ColumnInfo(name = "updateTime")
    var updateTime: Long = 0L

    @ColumnInfo(name = "sourceKey")
    var sourceKey: String? = null

    @JvmField
    var dataJson: String? = null
}

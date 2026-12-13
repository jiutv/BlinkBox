package com.github.tvbox.osc.cache

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.Serializable

/**
 * @author pj567
 * @date :2021/1/7
 * @description:
 */
@Entity(tableName = "vodRecord")
class VodRecord : Serializable {
    @PrimaryKey(autoGenerate = true)
    private var id: Int = 0

    @ColumnInfo(name = "vodId")
    @JvmField
    var vodId: String? = null

    @ColumnInfo(name = "updateTime")
    @JvmField
    var updateTime: Long = 0

    @ColumnInfo(name = "sourceKey")
    @JvmField
    var sourceKey: String? = null

    @JvmField
    var dataJson: String? = null
}

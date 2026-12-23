package com.github.tvbox.osc.cache

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.Serializable

@Entity(tableName = "cache")
class Cache : Serializable {
    @PrimaryKey(autoGenerate = false)
    var key: String = ""

    var data: ByteArray? = null
}

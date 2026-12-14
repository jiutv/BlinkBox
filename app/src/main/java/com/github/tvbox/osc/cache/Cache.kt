package com.github.tvbox.osc.cache

import androidx.annotation.NonNull
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cache")
class Cache : java.io.Serializable {
    @PrimaryKey(autoGenerate = false)
    @NonNull
    @JvmField var key: String? = null

    @JvmField var data: ByteArray? = null
}

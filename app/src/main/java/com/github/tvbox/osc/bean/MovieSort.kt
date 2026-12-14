package com.github.tvbox.osc.bean

import com.thoughtworks.xstream.annotations.XStreamAlias
import com.thoughtworks.xstream.annotations.XStreamAsAttribute
import com.thoughtworks.xstream.annotations.XStreamConverter
import com.thoughtworks.xstream.annotations.XStreamImplicit
import com.thoughtworks.xstream.converters.extended.ToAttributedValueConverter
import java.io.Serializable

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
@XStreamAlias("class")
class MovieSort : Serializable {
    @JvmField
    @field:XStreamImplicit(itemFieldName = "ty")
    var sortList: List<SortData>? = null

    @XStreamAlias("ty")
    @XStreamConverter(value = ToAttributedValueConverter::class, strings = ["name"])
    class SortData(id: String? = null, name: String? = null) : Serializable, Comparable<SortData> {
        @JvmField
        @field:XStreamAsAttribute
        var id: String? = id

        @JvmField
        var name: String? = name

        @JvmField
        var sort: Int = -1

        @JvmField
        var select: Boolean = false

        @JvmField
        var filters: ArrayList<SortFilter> = ArrayList()

        @JvmField
        var filterSelect: HashMap<String, String> = HashMap()

        @JvmField
        var flag: String? = null // 类型

        fun filterSelectCount(): Int {
            var count = 0
            for (filter in filterSelect.values) {
                if (!filter.isNullOrEmpty()) {
                    count++
                }
            }
            return count
        }

        override fun compareTo(other: SortData): Int = this.sort - other.sort

        override fun toString(): String {
            return "SortData{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", sort=" + sort +
                ", select=" + select +
                ", filters=" + filters +
                ", filterSelect=" + filterSelect +
                ", flag='" + flag + '\'' +
                '}'
        }
    }

    class SortFilter {
        @JvmField
        var key: String = ""

        @JvmField
        var name: String? = null

        @JvmField
        var values: LinkedHashMap<String, String> = LinkedHashMap()

        override fun toString(): String {
            return "SortFilter{" +
                "key='" + key + '\'' +
                ", name='" + name + '\'' +
                ", values=" + values +
                '}'
        }
    }
}

package com.github.tvbox.osc.bean

import com.google.gson.annotations.SerializedName
import java.io.Serializable
import java.util.ArrayList

class AbsSortJson : Serializable {
    @JvmField @SerializedName(value = ["class"]) var classes: ArrayList<AbsJsonClass>? = null

    @JvmField @SerializedName(value = ["list"]) var list: ArrayList<AbsJson.AbsJsonVod>? = null

    fun toAbsSortXml(): AbsSortXml {
        val absSortXml = AbsSortXml()
        val movieSort = MovieSort()
        movieSort.sortList = ArrayList()
        var clsList = classes
        if (clsList == null) {
            clsList = ArrayList()
            classes = clsList
        }
        for (cls in clsList) {
            if (cls == null || cls.type_id == null || cls.type_name == null) continue
            val sortData = MovieSort.SortData()
            sortData.id = cls.type_id
            sortData.name = cls.type_name
            sortData.flag = cls.type_flag
            movieSort.sortList!!.add(sortData)
        }
        val vodList = list
        if (vodList != null && vodList.isNotEmpty()) {
            val movie = Movie()
            val videos = ArrayList<Movie.Video>()
            for (vod in vodList) videos.add(vod.toXmlVideo())
            movie.videoList = videos
            absSortXml.list = movie
        } else {
            absSortXml.list = null
        }
        absSortXml.classes = movieSort
        return absSortXml
    }

    class AbsJsonClass : Serializable {
        @JvmField @SerializedName(value = ["type_id"], alternate = ["id"]) var type_id: String? = null
        @JvmField @SerializedName(value = ["type_name"], alternate = ["name"]) var type_name: String? = null
        @JvmField var type_flag: String? = null
    }
}

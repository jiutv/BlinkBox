package com.github.tvbox.osc.bean;

import com.google.gson.annotations.SerializedName
import java.io.Serializable

class AbsSortJson : Serializable {

    @SerializedName(value = "class")
    @JvmField
    var classes: ArrayList<AbsJsonClass?>? = null

    @SerializedName(value = "list")
    @JvmField
    var list: ArrayList<AbsJson.AbsJsonVod>? = null

    fun toAbsSortXml(): AbsSortXml {
        val absSortXml = AbsSortXml()
        val movieSort = MovieSort()
        movieSort.sortList = ArrayList()
        if (classes == null) {
            classes = ArrayList()
        }
        for (cls in classes!!) {
            if (cls == null || cls.type_id == null || cls.type_name == null) {
                continue
            }
            val sortData = MovieSort.SortData()
            sortData.id = cls.type_id
            sortData.name = cls.type_name
            sortData.flag = cls.type_flag
            movieSort.sortList!!.add(sortData)
        }
        val videos = list
        if (videos != null && videos.isNotEmpty()) {
            val movie = Movie()
            val videoList = ArrayList<Movie.Video>()
            for (vod in videos) {
                videoList.add(vod.toXmlVideo())
            }
            movie.videoList = videoList
            absSortXml.list = movie
        } else {
            absSortXml.list = null
        }
        absSortXml.classes = movieSort
        return absSortXml
    }

    class AbsJsonClass : Serializable {
        @SerializedName(value = "type_id", alternate = "id")
        @JvmField
        var type_id: String? = null

        @SerializedName(value = "type_name", alternate = "name")
        @JvmField
        var type_name: String? = null

        @JvmField
        var type_flag: String? = null
    }
}

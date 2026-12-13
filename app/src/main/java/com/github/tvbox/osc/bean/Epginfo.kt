package com.github.tvbox.osc.bean;

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

class Epginfo(
    epgDateParam: Date?,
    titleParam: String?,
    date: Date,
    startParam: String?,
    endParam: String?,
    pos: Int
) {
    @JvmField
    var startdateTime: Date? = null

    @JvmField
    var enddateTime: Date? = null

    @JvmField
    var datestart = 0

    @JvmField
    var dateend = 0

    @JvmField
    var title: String? = null

    @JvmField
    var originStart: String? = null

    @JvmField
    var originEnd: String? = null

    @JvmField
    var start: String? = null

    @JvmField
    var end: String? = null

    @JvmField
    var index = 0

    @JvmField
    var epgDate: Date? = null

    @JvmField
    var currentEpgDate: String? = null

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd")

    init {
        epgDate = epgDateParam
        currentEpgDate = timeFormat.format(epgDateParam)
        title = titleParam
        originStart = startParam
        originEnd = endParam
        index = pos
        val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd")
        simpleDateFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        val userSimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z")
        userSimpleDateFormat.timeZone = TimeZone.getDefault()
        startdateTime = userSimpleDateFormat.parse(
            simpleDateFormat.format(date) + " " + startParam + ":00 GMT+8:00",
            ParsePosition(0)
        )
        enddateTime = userSimpleDateFormat.parse(
            simpleDateFormat.format(date) + " " + endParam + ":00 GMT+8:00",
            ParsePosition(0)
        )
        val startDateTime = startdateTime
        val endDateTime = enddateTime
        if (startDateTime != null && endDateTime != null && !endDateTime.after(startDateTime)) {
            val calendar = Calendar.getInstance()
            calendar.time = endDateTime
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            enddateTime = calendar.time
        }
        val zoneFormat = SimpleDateFormat("HH:mm")
        val startText = zoneFormat.format(startdateTime)
        val endText = zoneFormat.format(enddateTime)
        start = startText
        end = endText
        datestart = startText.replace(":", "").toInt()
        dateend = endText.replace(":", "").toInt()
    }
}

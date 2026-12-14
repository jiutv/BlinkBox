package com.github.tvbox.osc.bean

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

class Epginfo(
    epgDateIn: Date,
    titleIn: String,
    parseDate: Date,
    originStartIn: String,
    originEndIn: String,
    indexIn: Int
) {

    @JvmField
    var startdateTime: Date? = null

    @JvmField
    var enddateTime: Date? = null

    @JvmField
    var datestart: Int = 0

    @JvmField
    var dateend: Int = 0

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
    var index: Int = 0

    @JvmField
    var epgDate: Date? = null

    @JvmField
    var currentEpgDate: String? = null

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd")

    init {
        epgDate = epgDateIn
        currentEpgDate = timeFormat.format(epgDate)
        title = titleIn
        originStart = originStartIn
        originEnd = originEndIn
        index = indexIn
        val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd")
        simpleDateFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        val userSimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z")
        userSimpleDateFormat.timeZone = TimeZone.getDefault()
        startdateTime = userSimpleDateFormat.parse(simpleDateFormat.format(parseDate) + " " + originStartIn + ":00 GMT+8:00", ParsePosition(0))
        enddateTime = userSimpleDateFormat.parse(simpleDateFormat.format(parseDate) + " " + originEndIn + ":00 GMT+8:00", ParsePosition(0))
        if (startdateTime != null && enddateTime != null && !enddateTime!!.after(startdateTime)) {
            val calendar = Calendar.getInstance()
            calendar.time = enddateTime!!
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            enddateTime = calendar.time
        }
        val zoneFormat = SimpleDateFormat("HH:mm")
        start = zoneFormat.format(startdateTime)
        end = zoneFormat.format(enddateTime)
        datestart = Integer.parseInt(start!!.replace(":", ""))
        dateend = Integer.parseInt(end!!.replace(":", ""))
    }
}

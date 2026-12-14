package com.github.tvbox.osc.bean

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

class Epginfo(
    @JvmField var startdateTime: Date? = null,
    @JvmField var enddateTime: Date? = null,
    @JvmField var datestart: Int = 0,
    @JvmField var dateend: Int = 0,
    @JvmField var title: String? = null,
    @JvmField var originStart: String? = null,
    @JvmField var originEnd: String? = null,
    @JvmField var start: String? = null,
    @JvmField var end: String? = null,
    @JvmField var index: Int = 0,
    @JvmField var epgDate: Date? = null,
    @JvmField var currentEpgDate: String? = null
) {
    constructor(epgDate: Date, title: String, date: Date, start: String, end: String, index: Int) : this() {
        val timeFormat = SimpleDateFormat("yyyy-MM-dd")
        this.epgDate = epgDate
        currentEpgDate = timeFormat.format(epgDate)
        this.title = title
        originStart = start
        originEnd = end
        this.index = index
        val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd")
        simpleDateFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        val userSimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z")
        userSimpleDateFormat.timeZone = TimeZone.getDefault()
        startdateTime = userSimpleDateFormat.parse(simpleDateFormat.format(date) + " $start:00 GMT+8:00", ParsePosition(0))
        enddateTime = userSimpleDateFormat.parse(simpleDateFormat.format(date) + " $end:00 GMT+8:00", ParsePosition(0))
        val sd = startdateTime
        val ed = enddateTime
        if (sd != null && ed != null && !ed.after(sd)) {
            val calendar = Calendar.getInstance()
            calendar.time = ed
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            enddateTime = calendar.time
        }
        val zoneFormat = SimpleDateFormat("HH:mm")
        this.start = zoneFormat.format(startdateTime)
        this.end = zoneFormat.format(enddateTime)
        datestart = this.start!!.replace(":", "").toInt()
        dateend = this.end!!.replace(":", "").toInt()
    }
}

package com.github.tvbox.osc.subtitle.model

class Time(format: String, value: String) {

    // in an integer we can store 24 days worth of milliseconds, no need for a long
    var mseconds: Int = 0

    init {
        if (format.equals("hh:mm:ss,ms", ignoreCase = true)) {
            // this type of format:  01:02:22,501 (used in .SRT)
            val h = value.substring(0, 2).toInt()
            val m = value.substring(3, 5).toInt()
            val s = value.substring(6, 8).toInt()
            val ms = value.substring(9, 12).toInt()

            mseconds = ms + s * 1000 + m * 60000 + h * 3600000
        } else if (format.equals("h:mm:ss.cs", ignoreCase = true)) {
            // this type of format:  1:02:22.51 (used in .ASS/.SSA)
            val h = value.substring(0, 1).toInt()
            val m = value.substring(2, 4).toInt()
            val s = value.substring(5, 7).toInt()
            val cs = value.substring(8, 10).toInt()

            mseconds = cs * 10 + s * 1000 + m * 60000 + h * 3600000
        } else if (format.equals("h:m:s:f/fps", ignoreCase = true)) {
            var args = value.split("/")
            val fps = args[1].toFloat()
            args = args[0].split(":")
            val h = args[0].toInt()
            val m = args[1].toInt()
            val s = args[2].toInt()
            val f = args[3].toInt()

            mseconds = (f * 1000 / fps).toInt() + s * 1000 + m * 60000 + h * 3600000
        }
    }

    /**
     * Method to return a formatted value of the time stored
     *
     * @param format supported formats: "hh:mm:ss,ms", "h:mm:ss.cs" and "hhmmssff/fps"
     * @return formatted time in a string
     */
    fun getTime(format: String): String {
        // we use string builder for efficiency
        val time = StringBuilder()
        var aux: String
        if (format.equals("hh:mm:ss,ms", ignoreCase = true)) {
            // this type of format:  01:02:22,501 (used in .SRT)
            val h = mseconds / 3600000
            aux = h.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val m = (mseconds / 60000) % 60
            aux = m.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val s = (mseconds / 1000) % 60
            aux = s.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(',')
            val ms = mseconds % 1000
            aux = ms.toString()
            if (aux.length == 1) time.append("00")
            else if (aux.length == 2) time.append('0')
            time.append(aux)
        } else if (format.equals("h:mm:ss.cs", ignoreCase = true)) {
            // this type of format:  1:02:22.51 (used in .ASS/.SSA)
            val h = mseconds / 3600000
            aux = h.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val m = (mseconds / 60000) % 60
            aux = m.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val s = (mseconds / 1000) % 60
            aux = s.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append('.')
            val cs = (mseconds / 10) % 100
            aux = cs.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
        } else if (format.startsWith("hhmmssff/")) {
            // this format is used in EBU's STL
            val args = format.split("/")
            val fps = args[1].toFloat()
            // now we concatenate time
            val h = mseconds / 3600000
            aux = h.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            val m = (mseconds / 60000) % 60
            aux = m.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            val s = (mseconds / 1000) % 60
            aux = s.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            val f = (mseconds % 1000) * fps.toInt() / 1000
            aux = f.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
        } else if (format.startsWith("h:m:s:f/")) {
            // this format is used in EBU's STL
            val args = format.split("/")
            val fps = args[1].toFloat()
            // now we concatenate time
            val h = mseconds / 3600000
            aux = h.toString()
            time.append(aux)
            time.append(':')
            val m = (mseconds / 60000) % 60
            aux = m.toString()
            time.append(aux)
            time.append(':')
            val s = (mseconds / 1000) % 60
            aux = s.toString()
            time.append(aux)
            time.append(':')
            val f = (mseconds % 1000) * fps.toInt() / 1000
            aux = f.toString()
            time.append(aux)
        } else if (format.startsWith("hh:mm:ss:ff/")) {
            // this format is used in SCC
            val args = format.split("/")
            val fps = args[1].toFloat()
            // now we concatenate time
            val h = mseconds / 3600000
            aux = h.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val m = (mseconds / 60000) % 60
            aux = m.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val s = (mseconds / 1000) % 60
            aux = s.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
            time.append(':')
            val f = (mseconds % 1000) * fps.toInt() / 1000
            aux = f.toString()
            if (aux.length == 1) time.append('0')
            time.append(aux)
        }

        return time.toString()
    }
}

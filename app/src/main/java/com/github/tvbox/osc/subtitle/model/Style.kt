package com.github.tvbox.osc.subtitle.model

class Style(styleName: String) {

    var iD: String = styleName
    var font: String? = null
    var fontSize: String? = null

    /** colors are stored as 8 chars long RGBA */
    var color: String? = null
    var backgroundColor: String? = null
    var textAlign: String = ""

    var italic: Boolean = false
    var bold: Boolean = false
    var underline: Boolean = false

    constructor(styleName: String, style: Style) : this(styleName) {
        this.font = style.font
        this.fontSize = style.fontSize
        this.color = style.color
        this.backgroundColor = style.backgroundColor
        this.textAlign = style.textAlign
        this.italic = style.italic
        this.underline = style.underline
        this.bold = style.bold
    }

    companion object {
        private var styleCounter: Int = 0

        /**
         * To get the string containing the hex value to put into color or
         * background color
         *
         * @param format supported: "name", "&HBBGGRR", "&HAABBGGRR",
         * "decimalCodedBBGGRR", "decimalCodedAABBGGRR"
         * @param value RRGGBBAA string
         */
        @JvmStatic
        fun getRGBValue(format: String, value: String): String? {
            var color: String? = null
            if (format.equals("name", ignoreCase = true)) {
                // standard color format from W3C
                when (value) {
                    "transparent" -> color = "00000000"
                    "black" -> color = "000000ff"
                    "silver" -> color = "c0c0c0ff"
                    "gray" -> color = "808080ff"
                    "white" -> color = "ffffffff"
                    "maroon" -> color = "800000ff"
                    "red" -> color = "ff0000ff"
                    "purple" -> color = "800080ff"
                    "fuchsia" -> color = "ff00ffff"
                    "magenta" -> color = "ff00ffff "
                    "green" -> color = "008000ff"
                    "lime" -> color = "00ff00ff"
                    "olive" -> color = "808000ff"
                    "yellow" -> color = "ffff00ff"
                    "navy" -> color = "000080ff"
                    "blue" -> color = "0000ffff"
                    "teal" -> color = "008080ff"
                    "aqua" -> color = "00ffffff"
                    "cyan" -> color = "00ffffff "
                }
            } else if (format.equals("&HBBGGRR", ignoreCase = true)) {
                // hex format from SSA
                val sb = StringBuilder()
                sb.append(value.substring(6))
                sb.append(value.substring(4, 5))
                sb.append(value.substring(2, 3))
                sb.append("ff")
                color = sb.toString()
            } else if (format.equals("&HAABBGGRR", ignoreCase = true)) {
                // hex format from ASS
                val sb = StringBuilder()
                sb.append(value.substring(8))
                sb.append(value.substring(6, 7))
                sb.append(value.substring(4, 5))
                sb.append(value.substring(2, 3))
                color = sb.toString()
            } else if (format.equals("decimalCodedBBGGRR", ignoreCase = true)) {
                // normal format from SSA
                var c = Integer.toHexString(Integer.parseInt(value))
                // any missing 0s are filled in
                while (c.length < 6) {
                    c = "0" + c
                }
                // order is reversed
                color = c.substring(4) + c.substring(2, 4) + c.substring(0, 2) + "ff"
            } else if (format.equals("decimalCodedAABBGGRR", ignoreCase = true)) {
                // normal format from ASS
                var c = java.lang.Long.toHexString(java.lang.Long.parseLong(value))
                // any missing 0s are filled in
                while (c.length < 8) {
                    c = "0" + c
                }
                // order is reversed
                color = c.substring(6) + c.substring(4, 6) + c.substring(2, 4) + c.substring(0, 2)
            }
            return color
        }

        @JvmStatic
        fun defaultID(): String {
            return "default" + styleCounter++
        }
    }
}

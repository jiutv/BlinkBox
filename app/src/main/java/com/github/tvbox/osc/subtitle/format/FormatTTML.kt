package com.github.tvbox.osc.subtitle.format

import com.github.tvbox.osc.subtitle.exception.FatalParsingException
import com.github.tvbox.osc.subtitle.model.Style
import com.github.tvbox.osc.subtitle.model.Subtitle
import com.github.tvbox.osc.subtitle.model.Time
import com.github.tvbox.osc.subtitle.model.TimedTextObject
import org.w3c.dom.Document
import org.w3c.dom.Node
import java.io.IOException
import java.io.InputStream
import java.util.ArrayList
import java.util.regex.Pattern
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

class FormatTTML : TimedTextFileFormat {

    @Throws(IOException::class, FatalParsingException::class)
    override fun parseFile(fileName: String, is1: InputStream): TimedTextObject {

        val tto = TimedTextObject()
        tto.fileName = fileName

        val dbFactory = DocumentBuilderFactory.newInstance()
        val dBuilder: DocumentBuilder
        try {
            dBuilder = dbFactory.newDocumentBuilder()
            val doc: Document = dBuilder.parse(is1)
            doc.documentElement.normalize()

            // we recover the metadata
            var node: Node? = doc.getElementsByTagName("ttm:title").item(0)
            if (node != null) tto.title = node.textContent
            node = doc.getElementsByTagName("ttm:copyright").item(0)
            if (node != null) tto.copyrigth = node.textContent
            node = doc.getElementsByTagName("ttm:desc").item(0)
            if (node != null) tto.description = node.textContent

            // we recover the styles
            val styleN = doc.getElementsByTagName("style")
            // we recover the timed text elements
            val captionsN = doc.getElementsByTagName("p")
            // regions of the layout could also be recovered this way

            tto.warnings += "Styling attributes are only recognized inside a style definition, to be referenced later in the captions.\n\n"
            // we parse the styles
            for (i in 0 until styleN.length) {
                var style = Style(Style.defaultID())
                val styleNode = styleN.item(i)
                val attr = styleNode.attributes
                // we get the id
                var currentAtr: Node? = attr.getNamedItem("id")
                if (currentAtr != null) {
                    style.iD = currentAtr.getNodeValue()
                }
                currentAtr = attr.getNamedItem("xml:id")
                if (currentAtr != null) {
                    style.iD = currentAtr.getNodeValue()
                }

                // we get the style it may be based upon
                currentAtr = attr.getNamedItem("style")
                if (currentAtr != null) {
                    if (tto.styling.containsKey(currentAtr.getNodeValue())) {
                        style = Style(style.iD, tto.styling[currentAtr.getNodeValue()]!!)
                    }
                }

                // we check for background color
                currentAtr = attr.getNamedItem("tts:backgroundColor")
                if (currentAtr != null) {
                    style.backgroundColor = parseColor(currentAtr.getNodeValue(), tto)
                }

                // we check for color
                currentAtr = attr.getNamedItem("tts:color")
                if (currentAtr != null) {
                    style.color = parseColor(currentAtr.getNodeValue(), tto)
                }

                // we check for font family
                currentAtr = attr.getNamedItem("tts:fontFamily")
                if (currentAtr != null) {
                    style.font = currentAtr.getNodeValue()
                }

                // we check for font size
                currentAtr = attr.getNamedItem("tts:fontSize")
                if (currentAtr != null) {
                    style.fontSize = currentAtr.getNodeValue()
                }

                // we check for italics
                currentAtr = attr.getNamedItem("tts:fontStyle")
                if (currentAtr != null) {
                    if (currentAtr.getNodeValue().equals("italic", ignoreCase = true) ||
                        currentAtr.getNodeValue().equals("oblique", ignoreCase = true)
                    ) {
                        style.italic = true
                    } else if (currentAtr.getNodeValue().equals("normal", ignoreCase = true)) {
                        style.italic = false
                    }
                }

                // we check for bold
                currentAtr = attr.getNamedItem("tts:fontWeight")
                if (currentAtr != null) {
                    if (currentAtr.getNodeValue().equals("bold", ignoreCase = true)) {
                        style.bold = true
                    } else if (currentAtr.getNodeValue().equals("normal", ignoreCase = true)) {
                        style.bold = false
                    }
                }

                // we check opacity (to set the alpha)
                currentAtr = attr.getNamedItem("tts:opacity")
                if (currentAtr != null) {
                    try {
                        // a number between 1.0 and 0
                        var alpha = currentAtr.getNodeValue().toFloat()
                        if (alpha > 1) {
                            alpha = 1f
                        } else if (alpha < 0) {
                            alpha = 0f
                        }

                        var aa = Integer.toHexString((alpha * 255).toInt())
                        if (aa.length < 2) {
                            aa = "0$aa"
                        }

                        style.color = style.color!!.substring(0, 6) + aa
                        style.backgroundColor = style.backgroundColor!!.substring(0, 6) + aa
                    } catch (e: NumberFormatException) {
                        // ignore the alpha
                    }
                }

                // we check for text align
                currentAtr = attr.getNamedItem("tts:textAlign")
                if (currentAtr != null) {
                    if (currentAtr.getNodeValue().equals("left", ignoreCase = true) ||
                        currentAtr.getNodeValue().equals("start", ignoreCase = true)
                    ) {
                        style.textAlign = "bottom-left"
                    } else if (currentAtr.getNodeValue().equals("right", ignoreCase = true) ||
                        currentAtr.getNodeValue().equals("end", ignoreCase = true)
                    ) {
                        style.textAlign = "bottom-right"
                    }
                }

                // we check for underline
                currentAtr = attr.getNamedItem("tts:textDecoration")
                if (currentAtr != null) {
                    if (currentAtr.getNodeValue().equals("underline", ignoreCase = true)) {
                        style.underline = true
                    } else if (currentAtr.getNodeValue().equals("noUnderline", ignoreCase = true)) {
                        style.underline = false
                    }
                }

                // we add the style
                tto.styling[style.iD] = style
            }

            // we parse the captions
            for (i in 0 until captionsN.length) {
                val caption = Subtitle()
                caption.content = ""
                var validCaption = true
                val captionNode = captionsN.item(i)

                val attr = captionNode.attributes
                // we get the begin time
                var currentAtr: Node? = attr.getNamedItem("begin")
                // if no begin is present, 0 is assumed
                caption.start = Time("", "")
                caption.end = Time("", "")
                if (currentAtr != null) {
                    caption.start!!.mseconds = parseTimeExpression(currentAtr.getNodeValue(), tto, doc)
                }

                // we get the end time, if present, duration is ignored, otherwise end is calculated from duration
                currentAtr = attr.getNamedItem("end")
                if (currentAtr != null) {
                    caption.end!!.mseconds = parseTimeExpression(currentAtr.getNodeValue(), tto, doc)
                } else {
                    currentAtr = attr.getNamedItem("dur")
                    if (currentAtr != null) {
                        caption.end!!.mseconds = caption.start!!.mseconds + parseTimeExpression(currentAtr.getNodeValue(), tto, doc)
                    } else {
                        // no end or duration, invalid format, caption is discarded
                        validCaption = false
                    }
                }

                // we get the style
                currentAtr = attr.getNamedItem("style")
                if (currentAtr != null) {
                    val style = tto.styling[currentAtr.getNodeValue()]
                    if (style != null) {
                        caption.style = style
                    } else {
                        // unrecognized style
                        tto.warnings += "unrecoginzed style referenced: " + currentAtr.getNodeValue() + "\n\n"
                    }
                }

                // we save the text
                val textN = captionNode.childNodes
                for (j in 0 until textN.length) {
                    val child = textN.item(j)
                    if (child.nodeName == "#text") {
                        caption.content += child.textContent.trim()
                    } else if (child.nodeName == "br") {
                        caption.content += "<br />"
                    }
                }
                // is this check worth it?
                if (caption.content.replace(Regex("<br />"), "").trim().isEmpty()) {
                    validCaption = false
                }

                // and save the caption
                if (validCaption) {
                    var key = caption.start!!.mseconds
                    // in case the key is already there, we increase it by a millisecond, since no duplicates are allowed
                    while (tto.captions.containsKey(key)) key++
                    tto.captions[key] = caption
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // this could be a fatal error...
            throw FatalParsingException("Error during parsing: " + e.message)
        }

        tto.built = true
        return tto
    }

    override fun toFile(tto: TimedTextObject): Array<String>? {

        // first we check if the TimedTextObject had been built, otherwise...
        if (!tto.built) return null

        // we will write the lines in an ArrayList
        var index = 0
        // the minimum size of the file is the number of captions and styles + lines for sections and formats and the metadata, so we'll take some extra space.
        val file = ArrayList<String>(30 + tto.styling.size + tto.captions.size)

        // identification line is placed
        file.add(index++, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        // root element is placed
        file.add(
            index++,
            "<tt xml:lang=\"" + tto.language + "\" xmlns=\"http://www.w3.org/ns/ttml\" xmlns:tts=\"http://www.w3.org/ns/ttml#styling\">"
        )
        // head
        file.add(index++, "\t<head>")
        // metadata
        file.add(index++, "\t\t<metadata xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\">")
        // title
        val title: String
        if (tto.title.isEmpty()) {
            title = tto.fileName
        } else {
            title = tto.title
        }
        file.add(index++, "\t\t\t<ttm:title>$title</ttm:title>")
        // Copyright
        if (tto.copyrigth.isNotEmpty()) {
            file.add(index++, "\t\t\t<ttm:copyright>" + tto.copyrigth + "</ttm:copyright>")
        }
        // additional info
        var desc = "Converted by the Online Subtitle Converter developed by J. David Requejo\n"
        if (tto.author.isNotEmpty()) {
            desc += "\n Original file by: " + tto.author + "\n"
        }
        if (tto.description.isNotEmpty()) {
            desc += tto.description + "\n"
        }
        file.add(index++, "\t\t\t<ttm:desc>$desc\t\t\t</ttm:desc>")

        // metadata closes
        file.add(index++, "\t\t</metadata>")
        // styling opens
        file.add(index++, "\t\t<styling>")

        var line: String
        // Next we iterate over the styles
        val itrS = tto.styling.values.iterator()
        while (itrS.hasNext()) {
            val style = itrS.next()
            // we add the attributes
            line = "\t\t\t<style xml:id=\"" + style.iD + "\""
            if (style.color != null) {
                line += " tts:color=\"#" + style.color + "\""
            }
            if (style.backgroundColor != null) {
                line += " tts:backgroundColor=\"#" + style.backgroundColor + "\""
            }
            if (style.font != null) {
                line += " tts:fontFamily=\"" + style.font + "\""
            }
            if (style.fontSize != null) {
                line += " tts:fontSize=\"" + style.fontSize + "\""
            }
            if (style.italic) {
                line += " tts:fontStyle=\"italic\""
            }
            if (style.bold) {
                line += " tts:fontWeight=\"bold\""
            }
            line += " tts:textAlign=\""
            if (style.textAlign.contains("left")) {
                line += "left\""
            } else if (style.textAlign.contains("right")) {
                line += "rigth\""
            } else {
                line += "center\""
            }
            if (style.underline) {
                line += " tts:textDecoration=\"underline\""
            }
            // style is ready, we close it.
            line += " />"
            // we insert it
            file.add(index++, line)
        }

        // styling closes
        file.add(index++, "\t\t</styling>")

        // head closes
        file.add(index++, "\t</head>")
        // body opens
        file.add(index++, "\t<body>")
        // unique div opens
        file.add(index++, "\t\t<div>")

        // Next we iterate over the captions
        val itrC = tto.captions.values.iterator()
        while (itrC.hasNext()) {
            val caption = itrC.next()
            // we open the subtitle line
            line = "\t\t\t<p begin=\"" + caption.start!!.getTime("hh:mm:ss,ms").replace(',', '.') + "\""
            line += " end=\"" + caption.end!!.getTime("hh:mm:ss,ms").replace(',', '.') + "\""
            if (caption.style != null) {
                line += " style=\"" + caption.style!!.iD + "\""
            }
            // attributes are done being inserted, if region was implemented it should be added before this.
            line += " >" + caption.content + "</p>\n"
            // we write the line
            file.add(index++, line)
        }

        // unique div closes
        file.add(index++, "\t\t</div>")
        // body closes
        file.add(index++, "\t</body>")
        // root closes
        file.add(index++, "</tt>")

        // an empty line is added
        file.add(index++, "")

        return file.toTypedArray()
    }

    /* PRIVATE METHODS */

    /**
     * Identifies the color expression and obtains the RGBA equivalent value.
     */
    private fun parseColor(color: String, tto: TimedTextObject): String {
        var value: String
        val values: MutableList<String>
        if (color.startsWith("#")) {
            if (color.length == 7) {
                value = color.substring(1) + "ff"
            } else if (color.length == 9) {
                value = color.substring(1)
            } else {
                // unrecognized format
                value = "ffffffff"
                tto.warnings += "Unrecoginzed format: $color\n\n"
            }
        } else if (color.startsWith("rgb")) {
            var alpha = false
            if (color.startsWith("rgba")) {
                alpha = true
            }
            try {
                values = Pattern.compile("\\(").split(color)[1].let { Pattern.compile(",").split(it) }.toMutableList()

                var r: Int
                var g: Int
                var b: Int
                var a = 255
                r = values[0].toInt()
                g = values[1].toInt()
                b = values[2].substring(0, 2).toInt()
                if (alpha) a = values[3].substring(0, 2).toInt()

                values[0] = Integer.toHexString(r)
                values[1] = Integer.toHexString(g)
                values[2] = Integer.toHexString(b)
                if (alpha) values[2] = Integer.toHexString(a)

                val sb = StringBuilder()
                for (i in values.indices) {
                    if (values[i].length < 2) {
                        values[i] = "0" + values[i]
                    }
                    sb.append(values[i])
                }
                value = sb.toString()

                if (!alpha) {
                    value += "ff"
                }
            } catch (e: Exception) {
                value = "ffffffff"
                tto.warnings += "Unrecoginzed color: $color\n\n"
            }
        } else {
            // it should be a named color so...
            value = Style.getRGBValue("name", color) ?: ""
            // if not recognized named color
            if (value.isEmpty()) {
                value = "ffffffff"
                tto.warnings += "Unrecoginzed color: $color\n\n"
            }
        }

        return value
    }

    /**
     * returns the number of milliseconds equivalent to this time expression
     */
    private fun parseTimeExpression(timeExpression: String, tto: TimedTextObject, doc: Document): Int {
        var mSeconds = 0
        if (timeExpression.contains(":")) {
            // it is a clock time
            val parts = Pattern.compile(":").split(timeExpression)
            if (parts.size == 3) {
                // we have h:m:s.fraction
                val h = parts[0].toInt()
                val m = parts[1].toInt()
                val s = parts[2].toFloat()
                mSeconds = h * 3600000 + m * 60000 + (s * 1000).toInt()
            } else if (parts.size == 4) {
                // we have h:m:s:f.fraction
                var frameRate = 25
                // we recover the frame rate
                val n = doc.getElementsByTagName("ttp:frameRate").item(0)
                if (n != null) {
                    // used as auxiliary string
                    val aux = n.getNodeValue()
                    try {
                        frameRate = aux.toInt()
                    } catch (e: NumberFormatException) {
                        // should not happen, but if it does, use default value...
                    }
                }
                val h = parts[0].toInt()
                val m = parts[1].toInt()
                val s = parts[2].toInt()
                val f = parts[3].toFloat()
                mSeconds = h * 3600000 + m * 60000 + s * 1000 + (f * 1000 / frameRate).toInt()
            } else {
                // unrecognized  clock time format
            }
        } else {
            // it is an offset - time, this is composed of a number and a metric
            var expression = timeExpression
            val metric = expression.substring(expression.length - 1)
            expression = expression.substring(0, expression.length - 1).replace(',', '.').trim()
            val time: Double
            try {
                time = expression.toDouble()
                if (metric.equals("h", ignoreCase = true)) {
                    mSeconds = (time * 3600000).toInt()
                } else if (metric.equals("m", ignoreCase = true)) {
                    mSeconds = (time * 60000).toInt()
                } else if (metric.equals("s", ignoreCase = true)) {
                    mSeconds = (time * 1000).toInt()
                } else if (metric.equals("ms", ignoreCase = true)) {
                    mSeconds = time.toInt()
                } else if (metric.equals("f", ignoreCase = true)) {
                    // we recover the frame rate
                    val n = doc.getElementsByTagName("ttp:frameRate").item(0)
                    if (n != null) {
                        // used as auxiliary string
                        val s = n.getNodeValue()
                        val frameRate = s.toInt()
                        mSeconds = (time * 1000 / frameRate).toInt()
                    }
                } else if (metric.equals("t", ignoreCase = true)) {
                    // we recover the tick rate
                    val n = doc.getElementsByTagName("ttp:tickRate").item(0)
                    if (n != null) {
                        // used as auxiliary string
                        val s = n.getNodeValue()
                        val tickRate = s.toInt()
                        mSeconds = (time * 1000 / tickRate).toInt()
                    }
                } else {
                    // invalid metric
                }
            } catch (e: NumberFormatException) {
                // incorrect format for offset time
            }
        }

        return mSeconds
    }
}

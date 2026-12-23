package com.github.tvbox.osc.subtitle.format

import com.github.tvbox.osc.subtitle.model.Subtitle
import com.github.tvbox.osc.subtitle.model.Time
import com.github.tvbox.osc.subtitle.model.TimedTextObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.ArrayList
import java.util.regex.Pattern

class FormatSRT : TimedTextFileFormat {

    @Throws(IOException::class)
    override fun parseFile(fileName: String, is1: InputStream): TimedTextObject {

        val tto = TimedTextObject()
        var caption = Subtitle()
        var captionNumber = 1
        var allGood: Boolean

        // first lets load the file
        val br = BufferedReader(InputStreamReader(is1))

        // the file name is saved
        tto.fileName = fileName

        var rawLine: String? = br.readLine()
        var line = ""
        var lineCounter = 0
        try {
            while (rawLine != null) {
                line = rawLine.trim()
                lineCounter++
                // if its a blank line, ignore it, otherwise...
                if (line.isNotEmpty()) {
                    allGood = false
                    // the first thing should be an increasing number
                    try {
                        val num = line.toInt()
                        if (num != captionNumber) throw Exception()
                        captionNumber++
                        allGood = true
                    } catch (e: Exception) {
                        tto.warnings += "$captionNumber expected at line $lineCounter"
                        tto.warnings += "\n skipping to next line\n\n"
                    }
                    if (allGood) {
                        // we go to next line, here the begin and end time should be found
                        try {
                            lineCounter++
                            line = br.readLine()!!.trim()
                            val start = line.substring(0, 12)
                            val end = line.substring(line.length - 12, line.length)
                            var time = Time("hh:mm:ss,ms", start)
                            caption.start = time
                            time = Time("hh:mm:ss,ms", end)
                            caption.end = time
                        } catch (e: Exception) {
                            tto.warnings += "incorrect time format at line $lineCounter"
                            allGood = false
                        }
                    }
                    if (allGood) {
                        // we go to next line where the caption text starts
                        lineCounter++
                        line = br.readLine()!!.trim()
                        var text = ""
                        while (line.isNotEmpty()) {
                            text += line + "<br />"
                            line = br.readLine()!!.trim()
                            lineCounter++
                        }
                        caption.content = text
                        var key = caption.start!!.mseconds
                        // in case the key is already there, we increase it by a millisecond, since no duplicates are allowed
                        while (tto.captions.containsKey(key)) key++
                        if (key != caption.start!!.mseconds) {
                            tto.warnings += "caption with same start time found...\n\n"
                        }
                        // we add the caption.
                        tto.captions[key] = caption
                    }
                    // we go to next blank
                    while (line.isNotEmpty()) {
                        line = br.readLine()!!.trim()
                        lineCounter++
                    }
                    caption = Subtitle()
                }
                rawLine = br.readLine()
            }
        } catch (e: NullPointerException) {
            tto.warnings += "unexpected end of file, maybe last caption is not complete.\n\n"
        } finally {
            // we close the reader
            is1.close()
        }

        tto.built = true
        return tto
    }

    override fun toFile(tto: TimedTextObject): Array<String>? {

        // first we check if the TimedTextObject had been built, otherwise...
        if (!tto.built) return null

        // we will write the lines in an ArrayList,
        var index = 0
        // the minimum size of the file is 4*number of captions, so we'll take some extra space.
        val file = ArrayList<String>(5 * tto.captions.size)
        // we iterate over our captions collection, they are ordered since they come from a TreeMap
        val c = tto.captions.values
        val itr = c.iterator()
        var captionNumber = 1

        while (itr.hasNext()) {
            // new caption
            val current = itr.next()
            // number is written
            file.add(index++, "" + captionNumber++)
            // we check for offset value:
            if (tto.offset != 0) {
                current.start!!.mseconds += tto.offset
                current.end!!.mseconds += tto.offset
            }
            // time is written
            file.add(
                index++,
                current.start!!.getTime("hh:mm:ss,ms") + " --> " + current.end!!.getTime("hh:mm:ss,ms")
            )
            // offset is undone
            if (tto.offset != 0) {
                current.start!!.mseconds -= tto.offset
                current.end!!.mseconds -= tto.offset
            }
            // text is added
            val lines = cleanTextForSRT(current)
            var i = 0
            while (i < lines.size) {
                file.add(index++, "" + lines[i++])
            }
            // we add the next blank line
            file.add(index++, "")
        }

        return file.toTypedArray()
    }

    /* PRIVATE METHODS */

    /**
     * This method cleans caption.content of XML and parses line breaks.
     */
    private fun cleanTextForSRT(current: Subtitle): Array<String> {
        // add line breaks
        val lines = Pattern.compile("<br />").split(current.content).toMutableList()
        // clean XML
        for (i in lines.indices) {
            // this will destroy all remaining XML tags
            lines[i] = lines[i].replace(Regex("\\<.*?\\>"), "")
        }
        return lines.toTypedArray()
    }
}

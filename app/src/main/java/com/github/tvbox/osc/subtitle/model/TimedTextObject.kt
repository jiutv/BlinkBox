package com.github.tvbox.osc.subtitle.model

import com.github.tvbox.osc.subtitle.format.FormatASS
import com.github.tvbox.osc.subtitle.format.FormatSCC
import com.github.tvbox.osc.subtitle.format.FormatSRT
import com.github.tvbox.osc.subtitle.format.FormatSTL
import com.github.tvbox.osc.subtitle.format.FormatTTML
import java.util.Hashtable
import java.util.TreeMap

class TimedTextObject {

    // meta info
    var title: String = ""
    var description: String = ""
    var copyrigth: String = ""
    var author: String = ""
    var fileName: String = ""
    var language: String = ""

    // list of styles (id, reference)
    var styling: Hashtable<String, Style> = Hashtable()

    // list of layouts (id, reference)
    var layout: Hashtable<String, Region> = Hashtable()

    // list of captions (begin time, reference)
    // represented by a tree map to maintain order
    var captions: TreeMap<Int, Subtitle> = TreeMap()

    // to store non fatal errors produced during parsing
    var warnings: String = ""

    // **** OPTIONS *****
    // to know whether file should be saved as .ASS or .SSA
    var useASSInsteadOfSSA: Boolean = true

    // to delay or advance the subtitles, parsed into +/- milliseconds
    var offset: Int = 0

    // to know if a parsing method has been applied
    var built: Boolean = false

    init {
        styling = Hashtable()
        layout = Hashtable()
        captions = TreeMap()

        warnings = "List of non fatal errors produced during parsing:\n\n"
    }

    /*
     * Writing Methods
     */

    /**
     * Method to generate the .SRT file
     *
     * @return an array of strings where each String represents a line
     */
    fun toSRT(): Array<String>? {
        return FormatSRT().toFile(this)
    }

    /**
     * Method to generate the .ASS file
     *
     * @return an array of strings where each String represents a line
     */
    fun toASS(): Array<String>? {
        return FormatASS().toFile(this)
    }

    /**
     * Method to generate the .STL file
     */
    fun toSTL(): ByteArray? {
        return FormatSTL().toFile(this)
    }

    /**
     * Method to generate the .SCC file
     */
    fun toSCC(): Array<String>? {
        return FormatSCC().toFile(this)
    }

    /**
     * Method to generate the .XML file
     */
    fun toTTML(): Array<String>? {
        return FormatTTML().toFile(this)
    }

    /**
     * This method simply checks the style list and eliminate any style not referenced by any caption
     * This might come useful when default styles get created and cover too much.
     * It require a unique iteration through all captions.
     */
    fun cleanUnusedStyles() {
        // here all used styles will be stored
        val usedStyles = Hashtable<String, Style>()
        // we iterate over the captions
        val itrC = captions.values.iterator()
        while (itrC.hasNext()) {
            // new caption
            val current = itrC.next()
            // if it has a style
            val style = current.style
            if (style != null) {
                val iD = style.iD
                // if we haven't saved it yet
                if (!usedStyles.containsKey(iD)) {
                    usedStyles[iD] = style
                }
            }
        }
        // we saved the used styles
        this.styling = usedStyles
    }
}

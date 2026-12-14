package com.github.tvbox.osc.util

import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.io.Reader

class UnicodeReader @Throws(IOException::class) constructor(input: InputStream, defaultEncoding: String?) : Reader() {
    private var internalIn: InputStreamReader? = null

    var encoding: String? = null
        private set

    init {
        initReader(input, defaultEncoding)
    }

    @Throws(IOException::class, FileNotFoundException::class, SecurityException::class)
    constructor(file: String) : this(FileInputStream(File(file)), null)

    @Throws(IOException::class, FileNotFoundException::class, SecurityException::class)
    constructor(file: File) : this(FileInputStream(file), null)

    @Throws(IOException::class, FileNotFoundException::class, SecurityException::class)
    constructor(file: File, defaultEncoding: String?) : this(FileInputStream(file), defaultEncoding)

    @Throws(IOException::class)
    constructor(input: InputStream) : this(input, null)

    @Throws(IOException::class)
    override fun close() {
        internalIn!!.close()
    }

    @Throws(IOException::class)
    private fun initReader(input: InputStream, defaultEncoding: String?) {
        val tempIn = PushbackInputStream(input, 4)

        val bom = ByteArray(4)

        val n = tempIn.read(bom, 0, bom.size)
        var unread = 0
        if ((bom[0].toInt() == 0) && (bom[1].toInt() == 0) &&
            (bom[2].toInt() == -2) && (bom[3].toInt() == -1)
        ) {
            encoding = "UTF-32BE"
            unread = n - 4
        } else {
            if (n == 4) {
                if ((bom[0].toInt() == -1) && (bom[1].toInt() == -2) &&
                    (bom[2].toInt() == 0) && (bom[3].toInt() == 0)
                ) {
                    encoding = "UTF-32LE"
                    unread = n - 4
                }
            }
            if ((bom[0].toInt() == -17) && (bom[1].toInt() == -69) &&
                (bom[2].toInt() == -65)
            ) {
                encoding = "UTF-8"
                unread = n - 3
            } else {
                if ((bom[0].toInt() == -2) && (bom[1].toInt() == -1)) {
                    encoding = "UTF-16BE"
                    unread = n - 2
                } else {
                    if ((bom[0].toInt() == -1) && (bom[1].toInt() == -2)) {
                        encoding = "UTF-16LE"
                        unread = n - 2
                    } else {
                        encoding = defaultEncoding
                        unread = n
                    }
                }
            }
        }
        if (unread > 0) {
            tempIn.unread(bom, n - unread, unread)
        } else if (unread < -1) {
            tempIn.unread(bom, 0, 0)
        }

        val enc = encoding
        if (enc == null) {
            internalIn = InputStreamReader(tempIn)
            encoding = internalIn!!.encoding
        } else {
            internalIn = InputStreamReader(tempIn, enc)
        }
    }

    @Throws(IOException::class)
    override fun read(cbuf: CharArray, off: Int, len: Int): Int {
        return internalIn!!.read(cbuf, off, len)
    }
}

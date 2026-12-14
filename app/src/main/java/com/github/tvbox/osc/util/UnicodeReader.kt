package com.github.tvbox.osc.util

import java.io.*

class UnicodeReader @Throws(IOException::class, FileNotFoundException::class, SecurityException::class)
constructor(file: String) : Reader() {
    private var internalIn: InputStreamReader? = null
    private var encoding: String? = null

    @Throws(IOException::class, FileNotFoundException::class, SecurityException::class)
    constructor(file: File) : this(FileInputStream(file))

    @Throws(IOException::class, FileNotFoundException::class, SecurityException::class)
    constructor(file: File, defaultEncoding: String) : this(FileInputStream(file), defaultEncoding)

    @Throws(IOException::class)
    constructor(`in`: InputStream) : this(`in`, null)

    @Throws(IOException::class)
    constructor(`in`: InputStream, defaultEncoding: String?) {
        init(`in`, defaultEncoding)
    }

    @Throws(IOException::class)
    override fun close() {
        internalIn!!.close()
    }

    fun getEncoding(): String? {
        return this.encoding
    }

    @Throws(IOException::class)
    protected fun init(`in`: InputStream, defaultEncoding: String?) {
        val tempIn = PushbackInputStream(`in`, 4)

        val bom = ByteArray(4)

        val n = tempIn.read(bom, 0, bom.size)
        var unread: Int
        if ((bom[0] == 0.toByte()) && (bom[1] == 0.toByte()) &&
            (bom[2] == -2.toByte()) && (bom[3] == -1.toByte())
        ) {
            this.encoding = "UTF-32BE"
            unread = n - 4
        } else {
            if (n == 4) {
                if ((bom[0] == -1.toByte()) && (bom[1] == -2.toByte()) &&
                    (bom[2] == 0.toByte()) && (bom[3] == 0.toByte())
                ) {
                    this.encoding = "UTF-32LE"
                    unread = n - 4
                }
            }
            if ((bom[0] == -17.toByte()) && (bom[1] == -69.toByte()) &&
                (bom[2] == -65.toByte())
            ) {
                this.encoding = "UTF-8"
                unread = n - 3
            } else {
                if ((bom[0] == -2.toByte()) && (bom[1] == -1.toByte())) {
                    this.encoding = "UTF-16BE"
                    unread = n - 2
                } else {
                    if ((bom[0] == -1.toByte()) && (bom[1] == -2.toByte())) {
                        this.encoding = "UTF-16LE"
                        unread = n - 2
                    } else {
                        this.encoding = defaultEncoding
                        unread = n
                    }
                }
            }
        }
        if (unread > 0)
            tempIn.unread(bom, n - unread, unread)
        else if (unread < -1) {
            tempIn.unread(bom, 0, 0)
        }

        if (this.encoding == null) {
            this.internalIn = InputStreamReader(tempIn)
            this.encoding = this.internalIn!!.encoding
        } else {
            this.internalIn = InputStreamReader(tempIn, this.encoding!!)
        }
    }

    @Throws(IOException::class)
    override fun read(cbuf: CharArray, off: Int, len: Int): Int {
        return internalIn!!.read(cbuf, off, len)
    }
}

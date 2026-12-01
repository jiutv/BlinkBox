package com.blinkbox.tv.model

/**
 * 已落盘的 JAR 句柄。
 *
 * sha256 用于 :spider 进程区分不同版本的 JAR，避免同名缓存互相污染。
 */
data class JarHandle(
    val path: String,
    val sha256: String,
    val size: Long,
)

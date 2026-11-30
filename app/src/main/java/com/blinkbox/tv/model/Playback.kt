package com.blinkbox.tv.model

enum class PlaybackKind {
    Direct,
    Parsed,
}

data class PlaybackSource(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val kind: PlaybackKind = PlaybackKind.Direct,
)

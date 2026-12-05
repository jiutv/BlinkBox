package com.blinkbox.tv.model

/** JAR 的物理来源。 */
enum class JarSource {
    REMOTE,
    LOCAL,
    ASSET,
    IMG,
}

/**
 * SiteConfig.jar 解析后的声明。
 *
 * TVBox 常见写法：`url`、`url;md5;hex`、`url;md5;md5Url`。
 * `raw` 保留原始串，`location` 去掉校验参数后的实际地址。
 */
data class JarSpec(
    val raw: String,
    val location: String,
    val source: JarSource,
    val md5: String? = null,
    val md5Url: String? = null,
)

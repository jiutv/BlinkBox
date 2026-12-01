package com.github.catvod.crawler

/**
 * CatVod SpiderApi 的最小兼容实现。
 *
 * JAR 若覆写 initApi(SpiderApi) 会拿到这个对象。当前不提供真正的代理服务，
 * 仅保证方法签名存在；后续可在不改变兼容层的前提下补齐 multiReq / webParse。
 */
open class SpiderApi {
    open fun getAddress(): String = ""

    open fun getPort(): Int = 0

    open fun log(message: String?) {}

    open fun multiReq(json: String?): String = ""

    open fun webParse(json: String?): String = ""
}

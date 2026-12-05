package com.blinkbox.tv.spider

/**
 * 主进程与 :spider 进程之间的最小协议。
 * 所有参数都放在 Bundle 中，返回值统一为 JSON 字符串。
 */
object SpiderProtocol {
    const val PROTOCOL_VERSION = 2

    const val MSG_CALL = 1
    const val MSG_REPLY = 2

    /** 主进程超时/离开页面后取消尚未执行的调用。 */
    const val MSG_CANCEL = 3

    /** :spider -> 主进程：JAR 请求显示对话框。 */
    const val MSG_DIALOG_SHOW = 5

    /** 主进程 -> :spider：用户操作事件，交给 JAR 的 callback。 */
    const val MSG_DIALOG_UPDATE = 6

    /** :spider -> 主进程：JAR callback 返回的界面补丁。 */
    const val MSG_DIALOG_RESULT = 7

    /** 主进程 -> :spider：对话框关闭，携带最终事件 JSON（可为空）。 */
    const val MSG_DIALOG_FINISH = 8

    /** :spider -> 主进程：JAR 主动关闭对话框。 */
    const val MSG_DIALOG_CLOSE = 9

    const val KEY_ID = "id"
    const val KEY_PROTOCOL = "protocol"
    const val KEY_ACTION = "action"
    const val KEY_JAR = "jar"
    const val KEY_SHA256 = "sha256"
    const val KEY_GENERATION = "generation"
    const val KEY_DEADLINE_MS = "deadline_ms"
    const val KEY_API = "api"
    const val KEY_EXTEND = "extend"
    const val KEY_SITE_KEY = "site_key"
    const val KEY_FILTER = "filter"
    const val KEY_TID = "tid"
    const val KEY_PAGE = "page"
    const val KEY_IDS = "ids"
    const val KEY_KEYWORD = "keyword"
    const val KEY_QUICK = "quick"
    const val KEY_FLAG = "flag"
    const val KEY_URL = "url"
    const val KEY_VIP_FLAGS = "vip_flags"
    const val KEY_ACTION_VALUE = "action_value"
    const val KEY_PARSER_KEY = "parser_key"
    const val KEY_JXS = "jxs"
    const val KEY_NAME = "name"
    const val KEY_MIX_FLAG = "mix_flag"
    const val KEY_EXTEND_MAP = "extend_map"
    const val KEY_DOH = "doh"
    const val KEY_DOH_SERVERS = "doh_servers"
    const val KEY_M3U8_CONTENT = "m3u8_content"
    const val KEY_OK = "ok"
    const val KEY_DATA = "data"
    const val KEY_ERROR = "error"
    const val KEY_DIALOG_ID = "dialog_id"
    const val KEY_OPTIONS = "dialog_options"
    const val KEY_EVENT = "dialog_event"
    const val KEY_PATCH = "dialog_patch"
    const val KEY_DIALOG_CALLBACK = "dialog_callback"

    const val ACTION_PING = "ping"
    const val ACTION_HOME = "home"
    const val ACTION_HOME_VOD = "home_vod"
    const val ACTION_CATEGORY = "category"
    const val ACTION_DETAIL = "detail"
    const val ACTION_SEARCH = "search"
    const val ACTION_PLAYER = "player"
    const val ACTION_LIVE = "live"
    const val ACTION_ACTION = "action"
    const val ACTION_IS_VIDEO = "is_video"
    const val ACTION_MANUAL_VIDEO_CHECK = "manual_video_check"
    const val ACTION_JSON_EXT = "json_ext"
    const val ACTION_JSON_EXT_MIX = "json_ext_mix"

    /** 把净化后的 m3u8 存入 :spider 进程的代理服务，返回槽位 key。 */
    const val ACTION_PUT_M3U8 = "put_m3u8"

    /** 错误消息前缀：JAR 已被 :spider 进程的 BootGuard 禁用，主进程不该再重试。 */
    const val ERR_DISABLED_PREFIX = "SPIDER_DISABLED:"

    /** 错误消息前缀：JAR 架构不兼容（native so 不匹配设备），主进程不该再重试。 */
    const val ERR_INCOMPATIBLE_PREFIX = "SPIDER_INCOMPATIBLE:"

    fun isDisabledMessage(msg: String?): Boolean =
        !msg.isNullOrBlank() && msg.startsWith(ERR_DISABLED_PREFIX)

    fun isIncompatibleMessage(msg: String?): Boolean =
        !msg.isNullOrBlank() && (
            msg.contains("架构不兼容") ||
                msg.contains("ZIP/Dex 文件") ||
                msg.contains("UnsatisfiedLinkError")
        )
}

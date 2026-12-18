package com.rulesearch.app

/** 链接类型：网盘 / 磁力 / 未知，用于跳转规则区分和弹窗展示。 */
data class LinkType(val id: String, val label: String)

object LinkTypes {
    val MAGNET = LinkType("magnet", "磁力链接")
    val UNKNOWN = LinkType("unknown", "未知链接")

    private val TAG_MAP = mapOf(
        "quark" to "quark", "aliyun" to "ali", "baidu" to "baidu",
        "189" to "ct189", "xunlei" to "xunlei", "uc" to "uc",
    )

    fun detect(url: String, title: String): LinkType {
        if (url.startsWith("magnet:", ignoreCase = true)) return MAGNET
        panBrandOf(url)?.let { return LinkType(it, panBrandLabel(it)) }
        val tag = Regex("\\[(\\w+)]").find(title)
            ?.groupValues?.getOrNull(1)?.lowercase()
        val key = tag?.let { TAG_MAP[it] }
        if (key != null) return LinkType(key, panBrandLabel(key))
        return UNKNOWN
    }
}

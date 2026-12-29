package com.rulesearch.app

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chaquo.python.Python
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** 链接可访问性检测结果 */
sealed interface LinkStatus {
    data object Checking : LinkStatus
    data object Reachable : LinkStatus
    data object Unreachable : LinkStatus
    /** 网络异常/超时/被限流：测不出来，不算失效 */
    data object Unknown : LinkStatus
    /** 磁力等非 http(s) 链接：不检测 */
    data object Skipped : LinkStatus
}

/** 软件更新源模式（更新页下拉两档）：自动 = GitHub 为主、连不上或过慢切镜像；
 *  仅镜像源 = 检查/日志/下载全程不连 GitHub。没有「仅 GitHub」档。 */
enum class UpdateSourceMode(val key: String, val label: String) {
    AUTO("auto", "自动"),
    MIRROR_ONLY("mirror_only", "仅镜像源");

    companion object {
        fun fromKey(key: String?): UpdateSourceMode =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/** 失效页正文特征：出现这些词，基本就是分享已死（百度死链是 JS 壳，正文里没有，全靠落地 URL 判）。 */
private val DEAD_BODY_MARKERS = listOf(
    "链接不存在", "链接已失效", "链接失效", "分享已失效", "分享链接已失效",
    "已被删除", "已经被删除", "文件已被删除", "分享已取消", "已取消分享",
    "链接已过期", "分享已过期", "链接过期", "内容不存在", "文件不存在",
    "页面不存在", "链接错误", "分享的文件已经被删除", "分享内容可能因为涉及侵权",
    "该分享已删除", "资源不存在", "文件取消分享",
    "has been deleted", "link has expired",
)

/** 失效页落地 URL 特征：百度死链会 302 到 /wap/error。 */
private val DEAD_URL_MARKERS = listOf("/wap/error", "errortype=", "/share/error", "error.html")

/** IPv4 是否非公网：回环/私网/链路本地/CGNAT/文档/基准/保留段一律算内网。 */
private fun isNonPublicV4(b: ByteArray): Boolean {
    val a = b[0].toInt() and 0xFF
    val c = b[1].toInt() and 0xFF
    val d = b[2].toInt() and 0xFF
    return a == 0 || a == 10 || a == 127 ||
        (a == 100 && c in 64..127) ||               // CGNAT 100.64/10
        (a == 169 && c == 254) ||                   // 链路本地
        (a == 172 && c in 16..31) ||                // 私网
        (a == 192 && c == 0 && d in 0..2) ||        // 192.0.0/24 + TEST-NET-1
        (a == 192 && c == 88 && d == 99) ||         // 6to4 中继（已弃用）
        (a == 192 && c == 168) ||                   // 私网
        (a == 198 && c in 18..19) ||                // 基准测试 198.18/15
        (a == 198 && c == 51 && d == 100) ||        // TEST-NET-2
        (a == 203 && c == 0 && d == 113) ||         // TEST-NET-3
        a >= 240                                    // 保留段 + 广播
}

/** 地址是否非公网（含 IPv4 映射/NAT64 内嵌的 IPv4）。 */
private fun isNonPublicAddress(addr: InetAddress): Boolean {
    if (addr.isLoopbackAddress || addr.isLinkLocalAddress ||
        addr.isSiteLocalAddress || addr.isMulticastAddress ||
        addr.isAnyLocalAddress
    ) return true
    val b = addr.address
    if (b.size == 4) return isNonPublicV4(b)
    if (b.size == 16) {
        val first = b[0].toInt() and 0xFF
        val second = b[1].toInt() and 0xFF
        if (first == 0xFF) return true                       // 组播
        if (first == 0xFE && (second and 0xC0) == 0x80) return true  // fe80::/10
        if ((first and 0xFE) == 0xFC) return true            // fc00::/7 唯一本地
        if (first == 0x20 && second == 0x01 &&
            (b[2].toInt() and 0xFF) == 0x0D && (b[3].toInt() and 0xFF) == 0xB8
        ) return true                                        // 文档段
        // ::ffff:a.b.c.d 与 64:ff9b::a.b.c.d 按内嵌 IPv4 判
        val mapped = (0..9).all { b[it] == 0.toByte() } &&
            b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
        val nat64 = first == 0x00 && second == 0x64 &&
            (b[2].toInt() and 0xFF) == 0xFF && (b[3].toInt() and 0xFF) == 0x9B &&
            (4..11).all { b[it] == 0.toByte() }
        if (mapped || nat64) return isNonPublicV4(b.copyOfRange(12, 16))
        if (b.all { it == 0.toByte() }) return true          // ::
    }
    return false
}

/**
 * 探测前内网拦截：只放行 http(s) 且主机解析结果全为公网地址。
 * 恶意搜索源可塞 192.168.x.x 之类结果借手机探测内网，自动检测绝不连。
 * 返回 true=可探测；false=内网/非法主机（按失效处理）；null=DNS 失败测不出。
 * 注：解析与连接之间仍有 DNS 重绑定窗口，HttpURLConnection 无法钉 IP，
 * 此处先挡直写内网地址与解析到内网的域名，残余风险靠来源可信度。
 */
private fun isPublicHttpTarget(url: URL): Boolean? {
    if (url.protocol != "http" && url.protocol != "https") return false
    val host = url.host?.trim()?.trim('[', ']')?.lowercase().orEmpty()
    if (host.isEmpty() || host == "localhost" || host.endsWith(".localhost") ||
        host.endsWith(".local")
    ) return false
    // 混淆 IP 写法（整数/十六进制/八进制/缩写）一律拒，正常结果链接不会这样写
    if (host.matches(Regex("[0-9.]+")) || host.startsWith("0x")) {
        val parts = host.split('.')
        val standard = parts.size == 4 && parts.all {
            it.isNotEmpty() && (it.length == 1 || !it.startsWith("0")) &&
                (it.toIntOrNull() ?: -1) in 0..255
        }
        if (!standard) return false
    }
    val addrs = try {
        InetAddress.getAllByName(host)
    } catch (e: Exception) {
        return null
    }
    if (addrs.isEmpty()) return null
    return addrs.none { isNonPublicAddress(it) }
}

/**
 * 链接有效性检测：GET 正文 + 状态码 + 落地 URL 三重判断。
 * 200 且正文无失效标记 -> Reachable；404/410、落地到错误页、正文含失效标记 -> Unreachable；
 * 网络异常/超时/403/429/5xx -> Unknown（测不出来，不算失效）。
 * 只读正文前 128KB，不下载整个文件。
 * 内网拦截：每一跳（含重定向目标）先验公网地址，内网目标不发请求、按失效处理。
 */
suspend fun checkLink(url: String): LinkStatus = withContext(Dispatchers.IO) {
    var current = try {
        URL(url)
    } catch (e: Exception) {
        return@withContext LinkStatus.Unknown
    }
    var hops = 0
    while (true) {
        when (isPublicHttpTarget(current)) {
            false -> return@withContext LinkStatus.Unreachable
            null -> return@withContext LinkStatus.Unknown
            true -> Unit
        }
        val conn = try {
            (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                // 手动跟重定向：每一跳都要过内网拦截，不能自动跳进内网
                instanceFollowRedirects = false
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36",
                )
            }
        } catch (e: Exception) {
            return@withContext LinkStatus.Unknown
        }
        try {
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                if (loc.isNullOrBlank() || ++hops > 5) {
                    return@withContext LinkStatus.Unknown
                }
                current = try {
                    URL(current, loc)
                } catch (e: Exception) {
                    return@withContext LinkStatus.Unknown
                }
                continue
            }
            if (code == 404 || code == 410) return@withContext LinkStatus.Unreachable
            if (code == 403 || code == 429 || code >= 500) {
                return@withContext LinkStatus.Unknown
            }
            if (code !in 200..399) return@withContext LinkStatus.Unknown
            val finalUrl = conn.url.toString()
            if (DEAD_URL_MARKERS.any { finalUrl.contains(it) }) {
                return@withContext LinkStatus.Unreachable
            }
            val body = try {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                    val sb = StringBuilder()
                    val buf = CharArray(8192)
                    var total = 0
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (total < 128 * 1024 && SystemClock.uptimeMillis() < deadline) {
                        val n = r.read(buf)
                        if (n < 0) break
                        sb.append(buf, 0, n)
                        total += n
                    }
                    sb.toString()
                }
            } catch (e: Exception) {
                ""
            }
            return@withContext if (
                body.isNotEmpty() &&
                DEAD_BODY_MARKERS.any { body.contains(it, ignoreCase = true) }
            ) {
                LinkStatus.Unreachable
            } else {
                LinkStatus.Reachable
            }
        } catch (e: Exception) {
            return@withContext LinkStatus.Unknown
        } finally {
            conn.disconnect()
        }
    }
    @Suppress("UNREACHABLE_CODE")
    return@withContext LinkStatus.Unknown
}

/**
 * 恶意压缩包预检：解压前先扫中央目录核对条目数与解压后大小，超限整包拒绝，
 * 不先把内容解进内存再查。relevant 决定哪些条目计入大小（规则包只算会读的）。
 * 中央目录缺失/损坏时返回 true 交给流式限读兜底（单条/总量/条目数仍有硬上限），
 * 中央目录造假也一样：预检只是先查，流式限读才是最终防线。
 * ZIP64 哨兵值（条目或大小达 4GB 量级）直接判超限。
 */
private fun zipWithinLimits(
    bytes: ByteArray,
    maxEntries: Int,
    maxTotalBytes: Long,
    maxEntryBytes: Long,
    relevant: (String) -> Boolean,
): Boolean {
    fun u16(off: Int): Int =
        (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
    fun u32(off: Int): Long =
        (bytes[off].toLong() and 0xFF) or ((bytes[off + 1].toLong() and 0xFF) shl 8) or
            ((bytes[off + 2].toLong() and 0xFF) shl 16) or
            ((bytes[off + 3].toLong() and 0xFF) shl 24)
    // 找结尾记录 EOCD（注释最长 64KB，从尾往前扫签名）
    var eocd = -1
    val scanFrom = maxOf(0, bytes.size - (22 + 65535))
    for (i in bytes.size - 22 downTo scanFrom) {
        if (bytes[i] == 'P'.code.toByte() && bytes[i + 1] == 'K'.code.toByte() &&
            bytes[i + 2] == 5.toByte() && bytes[i + 3] == 6.toByte() &&
            i + 22 + u16(i + 20) == bytes.size
        ) {
            eocd = i
            break
        }
    }
    if (eocd < 0) return true
    val totalEntries = u16(eocd + 10)
    val cdSize = u32(eocd + 12)
    val cdOffset = u32(eocd + 16)
    if (totalEntries == 0xFFFF || cdSize == 0xFFFFFFFFL ||
        cdOffset == 0xFFFFFFFFL
    ) return false
    if (totalEntries > maxEntries) return false
    if (cdOffset + cdSize > bytes.size) return true
    var off = cdOffset.toInt()
    var total = 0L
    repeat(totalEntries) {
        if (off + 46 > bytes.size ||
            bytes[off] != 'P'.code.toByte() || bytes[off + 1] != 'K'.code.toByte() ||
            bytes[off + 2] != 1.toByte() || bytes[off + 3] != 2.toByte()
        ) return true
        val uncompressed = u32(off + 24)
        val nameLen = u16(off + 28)
        val extraLen = u16(off + 30)
        val commentLen = u16(off + 32)
        if (off + 46 + nameLen > bytes.size) return true
        val name = String(bytes, off + 46, nameLen, Charsets.UTF_8)
        if (!name.endsWith("/") && relevant(name)) {
            if (uncompressed == 0xFFFFFFFFL || uncompressed > maxEntryBytes) {
                return false
            }
            total += uncompressed
            if (total > maxTotalBytes) return false
        }
        off += 46 + nameLen + extraLen + commentLen
    }
    return true
}

data class SearchResultUi(
    val title: String,
    val url: String,
    val size: String,
    val time: String,
    val source: String,
    val kind: String, // pan | magnet
)

/** 一条搜索源（规则）。 */
data class RuleUi(
    val name: String,
    val type: String, // pan | magnet
    val source: String = "builtin", // builtin | user
    val version: String = "",
    val hasUpdateUrl: Boolean = false,
    /** 规则文件里 enabled:false（仍展示管理，只是不参与搜索） */
    val enabledInFile: Boolean = true,
    /** 支持无关键词浏览（规则带 browse_url） */
    val browse: Boolean = false,
    /** 支持浏览热门（规则带 browse_hot_url） */
    val browseHot: Boolean = false,
)

/** 链接归一：同磁力不同参数、同分享带追踪参数都认作同一条（收藏/足迹/去重用）。 */
fun normalizeUrl(raw: String): String {
    val u = raw.trim()
    if (u.startsWith("magnet:", ignoreCase = true)) {
        val xt = Regex("(?i)[?&]xt=urn:btih:([A-Za-z0-9]+)").find(u)?.groupValues?.get(1)
        return if (xt != null) "magnet:?xt=urn:btih:" + xt.lowercase(Locale.ROOT)
        else u.lowercase(Locale.ROOT)
    }
    return try {
        val uri = android.net.Uri.parse(u)
        val scheme = "https" // http/https 同一分享认作同一条
        val host = (uri.host ?: return u).lowercase(Locale.ROOT)
        val path = (uri.path ?: "").trimEnd('/').ifEmpty { "/" }
        val keep = uri.queryParameterNames
            .filter { it.lowercase(Locale.ROOT) in setOf("pwd", "password", "code", "s", "id") }
            .sorted()
            .map { "$it=${uri.getQueryParameter(it).orEmpty()}" }
        scheme + "://" + host + (if (uri.port > 0) ":${uri.port}" else "") + path +
            if (keep.isEmpty()) "" else "?" + keep.joinToString("&")
    } catch (_: Exception) {
        u
    }
}

/** 收藏的一条结果。 */
data class FavoriteUi(
    val title: String,
    val url: String,
    val size: String,
    val time: String,
    val source: String,
    val kind: String,
)

/** 足迹：点开过的一条结果。 */
data class FootprintUi(
    val title: String,
    val url: String,
    val source: String,
    val kind: String,
    val clickedAt: Long,
    val size: String = "",
    val time: String = "",
)

/** 单条规则的试跑结果。 */
data class RuleTestResult(
    val results: List<SearchResultUi>,
    val error: String?,
    val elapsedMs: Int,
)

/** 单条搜索源健康状态（一键检测全部的结果）。 */
data class RuleHealth(
    val ok: Boolean,
    val count: Int = 0,
    val elapsedMs: Int = 0,
    val error: String? = null,
    /** 检测时间（失效标记 7 天过期，过期自动解封重试） */
    val checkedAt: Long = 0L,
    /** 检测时规则版本（规则更新后旧失效标记自动作废） */
    val version: String = "",
    /** 搜索连续失败次数（满 2 次才标失效，单次不误封） */
    val failStreak: Int = 0,
)

/** 规则更新信息。isNew = 清单里有、本地没有的新规则。 */
data class RuleUpdate(
    val name: String,
    val currentVersion: String = "",
    val newVersion: String = "",
    val newYaml: String = "",
    val error: String? = null,
    val isNew: Boolean = false,
    val file: String = "",
    /** 本地内容与清单不一致（可能改过，更新会覆盖） */
    val localModified: Boolean = false,
    val hookSha256: String = "",
)

/** 规则导入结果。 */
data class ImportResult(
    val ok: Boolean,
    val name: String = "",
    val error: String = "",
)

/** 规则商店里的一条规则。status: installed=已装且最新 / new=未安装 / update=有新版。 */
data class StoreRule(
    val name: String,
    val type: String, // pan | magnet
    val version: String = "",
    val localVersion: String = "",
    val file: String = "",
    val status: String = "",
)

/** 网盘品牌定义：key、显示名、域名子串 */
val PAN_BRAND_DEFS = listOf(
    Triple("quark", "夸克网盘", listOf("pan.quark.cn")),
    Triple("baidu", "百度网盘", listOf("pan.baidu.com")),
    Triple("ali", "阿里云盘", listOf("alipan.com", "aliyundrive.com")),
    Triple("p123", "123云盘", listOf("123pan.com", "123912.com", "123pan.cn")),
    Triple("uc", "UC网盘", listOf("drive.uc.cn")),
    Triple("xunlei", "迅雷云盘", listOf("pan.xunlei.com")),
    Triple("ct189", "天翼云盘", listOf("cloud.189.cn")),
    Triple("cmcc139", "移动云盘", listOf("yun.139.com", "caiyun.139.com")),
    Triple("weiyun", "腾讯微云", listOf("share.weiyun.com")),
    Triple("lanzou", "蓝奏云", listOf("lanzou")),
    Triple("yun115", "115网盘", listOf("115.com")),
    Triple("cow", "奶牛快传", listOf("cowtransfer.com")),
    Triple("ctfile", "城通网盘", listOf("ctfile.com")),
    Triple("wo", "联通沃云盘", listOf("pan.wo.cn")),
)

/** 返回链接所属网盘品牌 key；磁力/未知返回 null */
fun panBrandOf(url: String): String? {
    val u = url.trim().lowercase()
    if (u.startsWith("magnet:")) return null
    val host = try {
        android.net.Uri.parse(url).host?.lowercase().orEmpty()
    } catch (_: Exception) {
        ""
    }
    if (host.isEmpty()) return null
    // 域名后缀匹配，防 pan.baidu.com.evil.com / evil115.com 仿冒命中；
    // 蓝奏域名多变（lanzoux/lanzoup…）按标签前缀认
    return PAN_BRAND_DEFS.firstOrNull { (key, _, domains) ->
        if (key == "lanzou") host.split(".").any { it.startsWith("lanzou") }
        else domains.any { host == it || host.endsWith(".$it") }
    }?.first
}

/** 品牌 key 转中文显示名。 */
fun panBrandLabel(key: String): String =
PAN_BRAND_DEFS.firstOrNull { it.first == key}?.second?: key

/** 结果排序方式。 */
enum class SortMode(val label: String) {
    DEFAULT("默认"),
    SIZE_DESC("大小 ↓"),
    SIZE_ASC("大小 ↑"),
    TIME_DESC("时间 ↓"),
    SOURCE("来源"),
}

/** 浏览语言筛选（按标题文字判定，默认汉语）。 */
enum class BrowseLanguage(val label: String) {
    ALL("全部"),
    ZH("汉语"),
    EN("英语"),
    JA("日语"),
}

/** 浏览类型筛选。 */
enum class BrowseKind(val label: String) {
    ALL("全部"),
    MAGNET("磁力"),
    PAN("网盘"),
}

/**
 * 按标题判定语言：先认显式标记（中字/CHS 等），再认文字系统
 * （假名=日语、汉字=汉语、拉丁字母=英语）；判定不出返回 null，
 * 只在「全部」档显示。纯汉字日文标题会归汉语，属已知取舍。
 */
fun browseLanguageOf(title: String): BrowseLanguage? {
    val t = title.lowercase(Locale.ROOT)
    if (listOf("简体", "繁体", "简中", "繁中", "中文", "中字", "国语", "汉语",
            "chs", "cht", "双语").any { it in t }) return BrowseLanguage.ZH
    if (listOf("english", "[eng]", " eng ").any { it in t }) return BrowseLanguage.EN
    if ("日本語" in t || "日语" in t || "日文" in t) return BrowseLanguage.JA
    var hasHan = false
    var hasLatin = false
    for (c in title) {
        when {
            c in '\u3040'..'\u30FF' || c in '\uFF66'..'\uFF9D' ->
                return BrowseLanguage.JA
            c in '\u4E00'..'\u9FFF' -> hasHan = true
            c in 'a'..'z' || c in 'A'..'Z' -> hasLatin = true
        }
    }
    return when {
        hasHan -> BrowseLanguage.ZH
        hasLatin -> BrowseLanguage.EN
        else -> null
    }
}

/** 文件大小筛选。 */
enum class SizeFilter(val label: String) {
    ALL("全部"),
    SMALL("< 1GB"),
    MEDIUM("1-5GB"),
    LARGE("> 5GB"),
}

/** 更新时间筛选。 */
enum class TimeFilter(val label: String) {
    ALL("全部"),
    TODAY("今天"),
    LAST_3_DAYS("近 3 天"),
    LAST_7_DAYS("近 7 天"),
}

/** 把 "1.2GB"/"500 MB"/"800KB" 转成字节数，解析不出返回 null。 */
fun parseSizeBytes(s: String): Long? {
    val t = s.trim().uppercase(Locale.ROOT).replace(" ", "").replace(",", "")
    if (t.isEmpty()) return null
    val m = Regex("""([\d.]+)(TB|GB|MB|KB|B|T|G|M|K)""").find(t) ?: return null
    val num = m.groupValues[1].toDoubleOrNull() ?: return null
    val mult = when (m.groupValues[2]) {
        "TB", "T" -> 1024L * 1024 * 1024 * 1024
        "GB", "G" -> 1024L * 1024 * 1024
        "MB", "M" -> 1024L * 1024
        "KB", "K" -> 1024L
        else -> 1L
    }
    return (num * mult).toLong()
}

/** 尽力解析常见时间格式，解析不出返回 null。 */
fun parseTimeMs(s: String): Long? {
    val t = s.trim()
    if (t.isEmpty()) return null
    val now = System.currentTimeMillis()
    Regex("""(\d+)\s*(分钟|小时|天)前""").find(t)?.let { m ->
        val n = m.groupValues[1].toLongOrNull() ?: return@let
        val unit = when (m.groupValues[2]) {
            "分钟" -> 60_000L
            "小时" -> 3_600_000L
            else -> 86_400_000L
        }
        return now - n * unit
    }
    if (t.contains("昨天")) return now - 86_400_000L
    if (t.contains("前天")) return now - 2 * 86_400_000L
    if (t.matches(Regex("""\d{13}"""))) return t.toLongOrNull()
    if (t.matches(Regex("""\d{10}"""))) return t.toLongOrNull()?.times(1000)
    val formats = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd",
        "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd",
        "yyyy年MM月dd日",
    )
    for (f in formats) {
        try {
            SimpleDateFormat(f, Locale.getDefault()).apply { isLenient = false }
                .parse(t)?.time?.let { return it }
        } catch (_: Exception) {
        }
    }
    return null
}

/** 薄 ViewModel：调 Python 引擎 + 解析 JSON + 本地状态持久化。 */
/** 检查更新状态 */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(
        val latest: String,
        val url: String,
        val notes: String,
        val apkUrl: String = "",
        val apkSize: Long = 0L,
        val apkName: String = "",
        val apkSha256: String = "",
        /** 同版本重新下载安装（热修复重传同版本包时用），弹窗标题与跳过按钮据此区分。 */
        val reinstall: Boolean = false,
    ) : UpdateState
    data object Error : UpdateState
}

/** 应用内下载更新包状态 */
sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(val downloaded: Long, val total: Long, val source: String = "") : DownloadState
    data class Done(val filePath: String, val version: String = "", val size: Long = 0L, val sha256: String = "") : DownloadState
    data object Error : DownloadState
}

/** 远程公告一条：只弹给适用版本/构建，看过一次不再弹。 */
enum class AnnouncementType { TEXT, REINSTALL, LINK }

data class Announcement(
    val id: String,
    val title: String,
    val content: String,
    val type: AnnouncementType,
    val linkUrl: String = "",
    /** 重要级：不可关闭（无「知道了」）、可重复但每天最多一次。 */
    val important: Boolean = false,
)

/** 更新日志一条：版本号 tag、发布日期文案、说明原文。 */
data class ReleaseInfo(
    val tag: String,
    val dateLabel: String,
    val notes: String,
)

/** 比较版本号：返回 >0 表示 latest 更新，0 表示相等，<0 表示 current 更新 */
fun compareVersions(current: String, latest: String): Int {
    val cur = current.trimStart('v').split(".").map { it.toIntOrNull() ?: 0 }
    val lat = latest.trimStart('v').split(".").map { it.toIntOrNull() ?: 0 }
    val n = maxOf(cur.size, lat.size)
    for (i in 0 until n) {
        val c = cur.getOrElse(i) { 0 }
        val l = lat.getOrElse(i) { 0 }
        if (l != c) return l - c
    }
    return 0
}

/** 关联性打分：标题与关键词越相关分越高（只用于默认排序）。 */
fun relevanceScore(title: String, keyword: String): Int {
    val t = title.lowercase(Locale.ROOT)
    val kw = keyword.trim().lowercase(Locale.ROOT)
    if (kw.isEmpty()) return 0
    var score = 0
    if (t == kw) score += 200 // 标题就是关键词
    if (t.contains(kw)) score += 100 // 含完整关键词
    // 关键词带空格/分隔符时，标题常连写（如搜"哈利 波特"命中"哈利波特"）
    val kwCompact = kw.replace(" ", "").replace(",", "").replace("\uFF0C", "").replace("\u3001", "")
    if (kwCompact != kw && t.contains(kwCompact)) score += 100
    val tokens = kw.split(" ", ",", "\uFF0C", "\u3001").filter { it.isNotEmpty() }
    var matched = 0
    for (tok in tokens) if (t.contains(tok)) matched++
    score += matched * 10 // 命中词越多分越高
    if (tokens.isNotEmpty() && t.startsWith(tokens[0])) score += 5
    return score
}

class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("rulesearch", Context.MODE_PRIVATE)

    var keyword by mutableStateOf("")
    var results by mutableStateOf<List<SearchResultUi>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var searchJob: Job? = null
    /** 搜索代际：每次新搜索/清空递增，界面用它重置卡片入场记账 */
    var searchGen by mutableIntStateOf(0)
        private set

    /** 流式搜索进度：已完成规则数 / 本次总规则数（进度条用） */
    var searchDoneRules by mutableIntStateOf(0)
        private set
    var searchTotalRules by mutableIntStateOf(0)
        private set
    /** 本次搜索跳过的已标记失效规则数（状态行展示，免得以为规则丢了） */
    var searchSkippedDeadRules by mutableIntStateOf(0)
        private set
    /** 本次搜索已排除的过滤条数（含内置与用户词，状态区实时显示） */
    var searchFilteredTotal by mutableIntStateOf(0)
        private set
    /** 本次搜索用时（秒，搜完定格；搜索中为 0） */
    var searchElapsedSec by mutableDoubleStateOf(0.0)
        private set
    /** 本次实际搜索的关键词（标题/排序认它，不认输入框里正在改的词） */
    var searchedKeyword by mutableStateOf("")
        private set
    /** 本次搜索失败的规则数（状态行展示，全部失败时走 error） */
    var searchFailedRules by mutableIntStateOf(0)
        private set

    // 链接检测：url -> 检测状态，磁力不参与；检测结果按链接缓存 30 分钟
    var linkStatus by mutableStateOf<Map<String, LinkStatus>>(emptyMap())
    var checkingLinks by mutableStateOf(false)
    var checkProgress by mutableStateOf<Pair<Int, Int>?>(null) // (已测, 总数)
    /** 链接检测结果缓存：url -> (状态, 测出时间)，30 分钟内不重复请求 */
    private val linkCheckCache = ConcurrentHashMap<String, Pair<LinkStatus, Long>>()
    private val linkStatusLock = Any()
    private var pendingLinkCheck = false

    // 结果上屏队列：子 pager 滑动期间暂缓写入 results，
    // 避免两页 LazyColumn 在切换动画中反复 diff/重组抢帧；停稳后一次上屏。
    @Volatile private var resultPagerScrolling = false
    private val pendingFreshLock = Any()
    private val pendingFreshResults = mutableListOf<SearchResultUi>()
    private var pendingFreshGen = -1
    private var lastResultFlushMs = 0L
    private var resultFlushScheduled = false

    fun setResultPagerScrolling(scrolling: Boolean) {
        resultPagerScrolling = scrolling
        if (!scrolling) flushPendingResults(force = true)
    }

    private fun queueFreshResults(gen: Int, fresh: List<SearchResultUi>) {
        synchronized(pendingFreshLock) {
            if (pendingFreshGen != gen) {
                pendingFreshResults.clear()
                pendingFreshGen = gen
                lastResultFlushMs = 0L
            }
            pendingFreshResults.addAll(fresh)
        }
        flushPendingResults()
    }

    private fun flushPendingResults(force: Boolean = false) {
        var scheduleDelayMs = -1L
        synchronized(pendingFreshLock) {
            if (pendingFreshResults.isEmpty()) return
            if (resultPagerScrolling) return
            val now = SystemClock.uptimeMillis()
            val waitMs = 200L - (now - lastResultFlushMs)
            if (!force && waitMs > 0L) {
                if (!resultFlushScheduled) {
                    resultFlushScheduled = true
                    scheduleDelayMs = waitMs
                }
                return
            }
            lastResultFlushMs = now
            val batch = pendingFreshResults.toList()
            pendingFreshResults.clear()
            if (pendingFreshGen == searchGen) results = results + batch
        }
        if (scheduleDelayMs >= 0L) {
            viewModelScope.launch {
                delay(scheduleDelayMs)
                synchronized(pendingFreshLock) { resultFlushScheduled = false }
                flushPendingResults(force = true)
            }
        }
    }
    /** 检测任务代号：旧检测收尾时不再动 checkingLinks，避免覆盖新检测的状态 */
    private var checkGen = 0
    /** 当前选中的 tab（按分组顺序：网盘在前，磁力在后） */
    var selectedTab by mutableIntStateOf(0)
        private set
    /** 全部搜索源（从 Python 规则加载） */
    var rules by mutableStateOf<List<RuleUi>>(emptyList())
        private set
    /** 规则列表是否已加载过一次（区分“加载中”与“零规则”） */
    var rulesLoaded by mutableStateOf(false)
        private set
    /** 打开规则商店的请求计数：首页零规则提示用，AppRoot/MineTab 监听后跳转 */
    var openStoreRequest by mutableIntStateOf(0)
        private set

    /** 首页零规则提示：请求打开规则商店。 */
    fun requestOpenStore() {
        openStoreRequest++
    }

    /** 商店请求已被消费：清零，免得下次进“我的”页又跳商店。 */
    fun consumeOpenStoreRequest() {
        openStoreRequest = 0
    }
    /** 被禁用的搜索源名 */
    var disabledRules by mutableStateOf<Set<String>>(emptySet())
        private set
    /** 一键检测全部搜索源的结果：规则名 -> 健康状态 */
    var ruleHealth by mutableStateOf<Map<String, RuleHealth>>(emptyMap())
    /** 已下线规则名（本地已装但商店清单已无；落盘，离线进管理页也能提示） */
    var delistedRules by mutableStateOf<Set<String>>(
        prefs.getStringSet(KEY_DELISTED, emptySet()) ?: emptySet(),
    )
        private set
    var testingAllRules by mutableStateOf(false)
    /** 冷启动静默复查失效规则的任务（只跑一次，见 silentRecheckDeadRules） */
    private var silentRecheckJob: Job? = null
    var ruleTestProgress by mutableStateOf<Pair<Int, Int>?>(null) // (已测, 总数)

    /** 是否已发起过搜索（用于区分首页/结果页） */
    var searched by mutableStateOf(false)
        private set
    /** 搜索历史（新在前，最多 20 条） */
    var history by mutableStateOf<List<String>>(emptyList())
        private set
    /** 排序方式 */
    var sortMode by mutableStateOf(SortMode.DEFAULT)
    /** 只显示可访问的链接（筛选框选项，开启后自动检测；持久化，重启仍保持） */
    var onlyReachable by mutableStateOf(prefs.getBoolean("only_reachable", false))
        private set
    /** 外观模式（跟随系统/浅色/深色，持久化，重启仍保持） */
    var themeMode by mutableStateOf(ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null)))
        private set
    /** 界面样式（经典/Miuix，持久化；首次启动低端机默认经典，其余默认 Miuix） */
    var uiStyle by mutableStateOf(
        if (prefs.contains(KEY_UI_STYLE)) {
            UiStyle.fromKey(prefs.getString(KEY_UI_STYLE, null))
        } else if (isLowEndDevice()) UiStyle.CLASSIC else UiStyle.HYPER
    )
        private set

    /** 低端机判定：Android 11 以下，或低内存设备/总内存 ≤4GB。 */
    private fun isLowEndDevice(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = getApplication<Application>()
            .getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem <= 4L * 1024 * 1024 * 1024
    }
    /** 高亮色（默认跟随样式，持久化，重启仍保持） */
    var accentColor by mutableStateOf(AccentColor.fromKey(prefs.getString(KEY_ACCENT_COLOR, null)))
        private set
    /** 玻璃效果（仅 Miuix，持久化，重启仍保持；默认高斯模糊） */
    var glassEffect by mutableStateOf(GlassEffect.fromKey(prefs.getString(KEY_GLASS_EFFECT, null)))
        private set
    /** 全局玻璃适配开关（默认开；关掉只有底栏/多选胶囊保持玻璃，其余组件回实心） */
    var glassGlobal by mutableStateOf(prefs.getBoolean(KEY_GLASS_GLOBAL, true))
        private set
    /** 预测性返回开关（默认关，直接横移退出；打开才缩放预览） */
    var predictiveBack by mutableStateOf(prefs.getBoolean(KEY_PREDICTIVE_BACK, false))
        private set
    /** 主页历史搜索开关（默认开，落盘）：关时主页不显示历史；独立搜索页历史不受影响。 */
    var homeHistoryVisible by mutableStateOf(prefs.getBoolean(KEY_HOME_HISTORY_VISIBLE, true))
        private set
    /** 应用字体（MiSans/系统，持久化，重启仍保持；默认 MiSans） */
    var appFont by mutableStateOf(AppFont.fromKey(prefs.getString(KEY_APP_FONT, null)))

    /** 全局背景图路径（filesDir/background/background.jpg），null=纯色。 */
    var backgroundImage by mutableStateOf(
        java.io.File(getApplication<android.app.Application>().filesDir, "background/background.jpg")
            .takeIf { it.isFile }?.absolutePath
    )
    /** 背景图版本号：换图时路径不变，靠它触发重组与重新解码。 */
    var backgroundVersion by mutableStateOf(0)
        private set
    /** 背景遮罩强度 0..1（默认 0.55），保证文字可读。 */
    var backgroundMask by mutableStateOf(prefs.getFloat(KEY_BACKGROUND_MASK, 0.55f))
        private set
    /** 被筛掉的网盘品牌（在筛选框里取消勾选的） */
    var hiddenPanBrands by mutableStateOf<Set<String>>(emptySet())
        private set
    /** 文件大小筛选 */
    var sizeFilter by mutableStateOf(SizeFilter.ALL)
    /** 更新时间筛选 */
    var timeFilter by mutableStateOf(TimeFilter.ALL)
    /** 收藏列表 */
    var favorites by mutableStateOf<List<FavoriteUi>>(emptyList())
        private set
    /** 足迹：点开过的结果，新在前，最多 100 条 */
    var footprints by mutableStateOf<List<FootprintUi>>(emptyList())
        private set
    /** 用户自建内容过滤词（标题命中即过滤），存 filesDir/state/blocked_words.txt；
     * 另有一份内置词表打包在 APK 内（用户不可见），搜索时两份合并生效。
     * 界面展示时过滤掉内置词（文件本身不动）。 */
    var blockedWords by mutableStateOf<List<String>>(emptyList())
        private set
    /** 用户词表文件的完整内容（含历史残留的内置词，仅用于存盘） */
    private var allBlockedWords: List<String> = emptyList()
    /** 内置词表（Python 侧读取，用于界面过滤显示） */
    private var builtinWords: Set<String> = emptySet()

    /** 内置词表（只读，供内容过滤页展示；不可删除）。 */
    val builtinBlockedWords: List<String> get() = builtinWords.sorted()
    /** 本次搜索被用户过滤词拦掉的条数（内置词拦截不计数） */
    var filteredCount by mutableIntStateOf(0)
        private set
    /** 累计被用户过滤词拦掉的条数（内置词拦截不计数；持久化，内容过滤页展示） */
    var totalFiltered by mutableStateOf(0L)
        private set

    /** 检查更新状态 */
    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** 规则镜像源开关（默认启用，落盘）：只管规则商店/规则更新/已下线检查，
     *  关时规则源只走 GitHub 主源，不试镜像；不管软件更新。 */
    var mirrorSourceEnabled by mutableStateOf(prefs.getBoolean(KEY_MIRROR_SOURCE, true))
        private set

    fun updateMirrorSource(v: Boolean) {
        mirrorSourceEnabled = v
        prefs.edit().putBoolean(KEY_MIRROR_SOURCE, v).apply()
    }

    /** 更新源模式（下拉两档，默认自动，落盘）：只管软件更新检查/更新日志/更新包下载；
     *  自动 = GitHub 为主、失败或过慢切镜像；仅镜像源 = 全程只走镜像。
     *  与规则商店的镜像源开关互相独立。旧开关值不再读取，一律回落自动。 */
    var updateSourceMode by mutableStateOf(
        UpdateSourceMode.fromKey(prefs.getString(KEY_UPDATE_SOURCE_MODE, null))
    )
        private set

    fun updateUpdateSourceMode(mode: UpdateSourceMode) {
        updateSourceMode = mode
        prefs.edit().putString(KEY_UPDATE_SOURCE_MODE, mode.key).apply()
        // 换源后旧日志缓存作废，下次进更新页按新源重拉
        changelog = null
        changelogError = false
        loadChangelog()
    }

    /** 自动检查更新开关（默认开，落盘）。 */
    var autoCheckUpdate by mutableStateOf(prefs.getBoolean(KEY_AUTO_CHECK_UPDATE, true))
        private set

    /** 已知最新版本 tag（落盘，菜单与状态卡留痕用）；空 = 还没查过。 */
    var knownLatest by mutableStateOf(prefs.getString(KEY_KNOWN_LATEST, "") ?: "")
        private set

    /** 当前版本号。 */
    val currentVersion: String get() = currentVersionName()

    /** 已知最新版本是否高于当前版本。 */
    val hasNewVersion: Boolean
        get() = knownLatest.isNotBlank() && compareVersions(currentVersion, knownLatest) > 0

    fun updateAutoCheck(v: Boolean) {
        autoCheckUpdate = v
        prefs.edit().putBoolean(KEY_AUTO_CHECK_UPDATE, v).apply()
    }

    /** 更新日志列表（VM 缓存，null = 未加载）。 */
    var changelog by mutableStateOf<List<ReleaseInfo>?>(null)
        private set
    var changelogLoading by mutableStateOf(false)
        private set
    var changelogError by mutableStateOf(false)
        private set

    /** 拉取各版本更新日志。force=true 时无视缓存强制刷新（点检查更新时）；
     *  刷新期间保留旧列表，失败也保留旧列表，不把已有日志清掉。 */
    fun loadChangelog(force: Boolean = false) {
        if (changelogLoading) return
        if (!force && changelog != null) return
        changelogLoading = true
        changelogError = false
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                fetchChangelog()
            } catch (e: Exception) {
                null
            }
            withContext(Dispatchers.Main) {
                changelogLoading = false
                if (result != null) {
                    changelog = result
                    changelogError = false
                } else if (changelog == null) {
                    changelogError = true
                }
            }
        }
    }

    private fun fetchChangelog(): List<ReleaseInfo>? {
        // 仅镜像源时更新日志也只走镜像；自动时 GitHub 为主、失败落镜像
        if (updateSourceMode == UpdateSourceMode.MIRROR_ONLY) return fetchChangelogGitee()
        return try {
            fetchChangelogGithub() ?: fetchChangelogGitee()
        } catch (e: Exception) {
            fetchChangelogGitee()
        }
    }

    private fun fetchChangelogGitee(): List<ReleaseInfo>? {
        // 镜像 changelog.json 存各版本日志（发版时 gen_changelog.py 生成同步）；
        // 拉不到时回退 update.json，只剩最新版一条
        fetchMirrorText("changelog.json")?.let { body ->
            try {
                val arr = JSONArray(body)
                val list = mutableListOf<ReleaseInfo>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val tag = obj.optString("tag_name", "")
                    if (tag.isBlank()) continue
                    list.add(ReleaseInfo(tag, obj.optString("date", ""), obj.optString("body", "")))
                }
                if (list.isNotEmpty()) return list
            } catch (e: Exception) {
                // 解析失败落回退
            }
        }
        val body = fetchMirrorText("update.json") ?: return null
        return try {
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "")
            if (tag.isBlank()) null
            else listOf(ReleaseInfo(tag, json.optString("date", ""), json.optString("body", "")))
        } catch (e: Exception) {
            null
        }
    }

    private fun fetchMirrorText(name: String): String? {
        return try {
            val conn = URL(
                "https://gitee.com/Maomaokuxs/rulesearch/raw/main/$name",
            ).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "RuleSearch")
            if (conn.responseCode != 200) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            body
        } catch (e: Exception) {
            null
        }
    }

    private fun fetchChangelogGithub(): List<ReleaseInfo>? {
        val conn = URL(
            "https://api.github.com/repos/Maomaokuxs/rulesearch/releases?per_page=20",
        ).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "RuleSearch")
        if (conn.responseCode != 200) {
            conn.disconnect()
            return null
        }
        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val arr = JSONArray(body)
        val list = mutableListOf<ReleaseInfo>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tag = obj.optString("tag_name", "")
            if (tag.isBlank()) continue
            // published_at 形如 2026-12-14T07:35:47Z，取月日
            val published = obj.optString("published_at", "")
            val dateLabel = if (published.length >= 10) {
                val month = published.substring(5, 7).toIntOrNull()
                val day = published.substring(8, 10).toIntOrNull()
                if (month != null && day != null) "${month}月${day}日" else ""
            } else {
                ""
            }
            list.add(ReleaseInfo(tag, dateLabel, obj.optString("body", "")))
        }
        return list
    }

    private var autoChecked = false

    /** 当前待显示公告（底部小卡片），null = 无。 */
    var announcement by mutableStateOf<Announcement?>(null)
        private set
    private var announcementChecked = false

    fun dismissAnnouncement() { announcement = null }

    fun announcementReinstall() {
        announcement = null
        reinstallCurrentVersion()
    }

    /**
     * 启动后延迟拉远程公告 announcement.json（自动档 GitHub 为主、失败落镜像；
     * 仅镜像源只走镜像）。防烦人/防失控硬规则：开关关、过期、版本/构建不适用、
     * 解析失败一律静默不弹；同一 id 本地只弹一次（显示即记已看），每次启动最多一条。
     */
    fun checkAnnouncementOnStartup() {
        if (announcementChecked) return
        announcementChecked = true
        viewModelScope.launch(Dispatchers.IO) {
            delay(2500)
            val parsed = try { fetchAnnouncement() } catch (e: Exception) { null }
                ?: return@launch
            if (parsed.important) {
                // 重要级可重复、不可关闭，但每天最多一次（显示前先记日期防反复）
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    .format(java.util.Date())
                if (prefs.getString(KEY_ANNOUNCEMENT_IMPORTANT_LAST, "") ==
                    parsed.id + "|" + today
                ) return@launch
                prefs.edit()
                    .putString(KEY_ANNOUNCEMENT_IMPORTANT_LAST, parsed.id + "|" + today)
                    .apply()
            } else {
                val seen = prefs.getStringSet(KEY_ANNOUNCEMENT_SEEN, emptySet())
                    ?: emptySet()
                if (parsed.id in seen) return@launch
                // 显示前先记已看：即使进程被杀/界面异常也不会反复弹
                prefs.edit().putStringSet(KEY_ANNOUNCEMENT_SEEN, seen + parsed.id).apply()
            }
            withContext(Dispatchers.Main) { announcement = parsed }
        }
    }

    private fun fetchAnnouncement(): Announcement? {
        val bodies = mutableListOf<String>()
        if (updateSourceMode != UpdateSourceMode.MIRROR_ONLY) {
            fetchTextUrl(
                "https://raw.githubusercontent.com/Maomaokuxs/rulesearch/main/announcement.json"
            )?.let { bodies.add(it) }
        }
        if (bodies.isEmpty()) {
            fetchMirrorText("announcement.json")?.let { bodies.add(it) }
        }
        for (body in bodies) {
            parseAnnouncement(body)?.let { return it }
        }
        return null
    }

    private fun fetchTextUrl(url: String): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "RuleSearch")
            if (conn.responseCode != 200) { conn.disconnect(); return null }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            body
        } catch (e: Exception) { null }
    }

    private fun parseAnnouncement(body: String): Announcement? {
        return try {
            val json = JSONObject(body)
            if (!json.optBoolean("enabled", false)) return null
            val id = json.optString("id", "").trim()
            val title = json.optString("title", "").trim()
            val content = json.optString("content", "").trim()
            if (id.isBlank() || id.length > 64 || title.isBlank() || content.isBlank()) return null
            if (title.length > 60 || content.length > 500) return null
            // 过期时间必填且须合理：已过期或远到离谱（>1年）都静默不弹，防隔大版本还弹
            val expires = json.optString("expires_at", "").trim()
            val expiryMs = parseAnnouncementExpiry(expires) ?: return null
            val now = System.currentTimeMillis()
            if (expiryMs <= now || expiryMs > now + 366L * 86_400_000L) return null
            // 开始时间：未到不弹（starts_at 可空）
            val starts = json.optString("starts_at", "").trim()
            if (starts.isNotBlank()) {
                val startMs = parseAnnouncementExpiry(starts) ?: return null
                if (now < startMs) return null
            }
            // 安装时间范围：installed_before/installed_after（可空），
            // 只弹给某时间点前/后安装的用户（如坏包发布窗口内装的）
            val installMs = try {
                getApplication<Application>().packageManager
                    .getPackageInfo(getApplication<Application>().packageName, 0)
                    .firstInstallTime
            } catch (e: Exception) { 0L }
            val installedBefore = json.optString("installed_before", "").trim()
            if (installedBefore.isNotBlank()) {
                val ms = parseAnnouncementExpiry(installedBefore) ?: return null
                if (installMs <= 0L || installMs >= ms) return null
            }
            val installedAfter = json.optString("installed_after", "").trim()
            if (installedAfter.isNotBlank()) {
                val ms = parseAnnouncementExpiry(installedAfter) ?: return null
                if (installMs <= 0L || installMs <= ms) return null
            }
            // 适用版本：空数组 = 全部；非空须含当前版本（带不带 v 都认）
            val versions = json.optJSONArray("versions")
            if (versions != null && versions.length() > 0) {
                val cur = currentVersionName().removePrefix("v")
                val hit = (0 until versions.length()).any {
                    versions.optString(it).trim().removePrefix("v") == cur
                }
                if (!hit) return null
            }
            // 适用构建：空数组 = 全部；非空须含本包构建编号（精准锁定坏包）
            val builds = json.optJSONArray("builds")
            if (builds != null && builds.length() > 0) {
                val hit = (0 until builds.length()).any {
                    builds.optString(it).trim() == BuildConfig.BUILD_ID
                }
                if (!hit) return null
            }
            // 类型：text 纯文本 / reinstall 重新下载 / link 外链（须 https）
            val type = when (json.optString("type", "text")) {
                "text" -> AnnouncementType.TEXT
                "reinstall" -> AnnouncementType.REINSTALL
                "link" -> AnnouncementType.LINK
                else -> return null
            }
            val linkUrl = json.optString("link_url", "").trim()
            if (type == AnnouncementType.LINK && !linkUrl.startsWith("https://")) {
                return null
            }
            // 重要级：important=true 不可关闭可重复（每天最多一次）；
            // 纯文本重要级无动作可点会困住卡片，视为配错静默不弹
            var important = json.optBoolean("important", false)
            if (important && type == AnnouncementType.TEXT) return null
            // 强制更新预留：min_version 高于当前版本时按重要级重新下载处理
            val minVersion = json.optString("min_version", "").trim()
            var finalType = type
            if (minVersion.isNotBlank() &&
                compareVersions(currentVersionName(), minVersion) > 0
            ) {
                important = true
                finalType = AnnouncementType.REINSTALL
            }
            Announcement(
                id = id,
                title = title,
                content = content,
                type = finalType,
                linkUrl = linkUrl,
                important = important,
            )
        } catch (e: Exception) { null }
    }

    private fun parseAnnouncementExpiry(s: String): Long? {
        if (s.isBlank()) return null
        for (f in listOf("yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd")) {
            try {
                return SimpleDateFormat(f, Locale.US).apply { isLenient = false }
                    .parse(s)?.time
            } catch (e: Exception) { }
        }
        return null
    }

    /**
     * 启动时静默自动检查：开关开才查，无 Checking UI、无 Toast；
     * 有新版且满足提醒规则（同版本一天一次、最多三次、未跳过）才弹弹窗。
     */
    fun autoCheckOnStartup() {
        if (!autoCheckUpdate || autoChecked) return
        autoChecked = true
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                fetchLatestRelease()
            } catch (e: Exception) {
                UpdateState.Error
            }
            if (result !is UpdateState.Available) return@launch
            val latest = result.latest
            if (prefs.getString(KEY_SKIPPED_VERSION, "") == latest) return@launch
            var count = prefs.getInt(KEY_REMIND_COUNT, 0)
            var lastDate = prefs.getString(KEY_REMIND_LAST_DATE, "") ?: ""
            if (prefs.getString(KEY_REMIND_VERSION, "") != latest) {
                // 出现更新的版本：计数与日期重置
                count = 0
                lastDate = ""
            }
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(java.util.Date())
            if (count >= 3 || lastDate == today) return@launch
            prefs.edit()
                .putString(KEY_REMIND_VERSION, latest)
                .putInt(KEY_REMIND_COUNT, count + 1)
                .putString(KEY_REMIND_LAST_DATE, today)
                .apply()
            withContext(Dispatchers.Main) {
                if (updateState is UpdateState.Idle) updateState = result
            }
        }
    }

    /** 跳过当前弹窗的版本：该版本永不再自动提醒，更新的版本照常提醒。 */
    fun skipThisVersion() {
        val state = updateState
        if (state is UpdateState.Available) {
            prefs.edit().putString(KEY_SKIPPED_VERSION, state.latest).apply()
        }
        resetUpdateState()
    }

    /** Check GitHub latest release and compare with current version.
     *  API first; on non-200 (e.g. 403 rate limit) fall back to the web page
     *  /releases/latest and take the tag from the 302 Location header.
     *  404 means no release yet -> treated as up to date. No token is used. */
    fun checkForUpdate() {
        if (updateState is UpdateState.Checking) return
        // 点检查更新同时刷新更新日志列表（无视缓存，镜像新同步的日志也能刷出来）
        loadChangelog(force = true)
        updateState = UpdateState.Checking
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                fetchLatestRelease()
            } catch (e: Exception) {
                UpdateState.Error
            }
            withContext(Dispatchers.Main) { updateState = result }
        }
    }

    /** 重新下载安装当前版本：同版本包被热修复重传时，检查更新比不出新版，
     *  靠这里强制按最新 Release 包走现有下载/校验/安装流程。 */
    fun reinstallCurrentVersion() {
        if (updateState is UpdateState.Checking) return
        if (downloadState is DownloadState.Downloading) return
        // 旧下载包可能是热修复替换前的同版本包，先丢弃防误装
        discardDownload()
        updateState = UpdateState.Checking
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                fetchLatestRelease(allowSameVersion = true)
            } catch (e: Exception) {
                UpdateState.Error
            }
            withContext(Dispatchers.Main) { updateState = result }
        }
    }

    /** API first, web fallback. Runs on IO dispatcher. */
    private fun fetchLatestRelease(allowSameVersion: Boolean = false): UpdateState {
        val current = currentVersionName()
        // 仅镜像源：检查更新全程不连 GitHub，直接走镜像 update.json
        if (updateSourceMode == UpdateSourceMode.MIRROR_ONLY) {
            return fetchGiteeRelease(current, allowSameVersion)
        }
        // 1. GitHub API
        try {
            val conn = URL("https://api.github.com/repos/Maomaokuxs/rulesearch/releases/latest").openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "RuleSearch")
            val code = conn.responseCode
            if (code == 404) {
                conn.disconnect()
                return UpdateState.UpToDate
            }
            if (code == 200) {
                val body = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "")
                val htmlUrl = json.optString("html_url", "https://github.com/Maomaokuxs/rulesearch/releases")
                val notes = json.optString("body", "")
                if (tagName.isBlank()) return UpdateState.Error
                var apkUrl = ""
                var apkSize = 0L
                var apkName = ""
                var apkSha256 = ""
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkName = name
                            apkUrl = asset.optString("browser_download_url", "")
                            apkSize = asset.optLong("size", 0L)
                            apkSha256 = asset.optString("digest", "")
                                .removePrefix("sha256:").lowercase()
                                .takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: ""
                            break
                        }
                    }
                }
                return compareWithCurrent(current, tagName, htmlUrl, notes, apkUrl, apkSize, apkName, allowSameVersion, apkSha256)
            }
            conn.disconnect()
            // Non-200 non-404 (e.g. 403 rate limit): fall through to web fallback
        } catch (e: Exception) {
            // Network error: try the web fallback below
        }
        // 2. Web fallback: /releases/latest without following redirects,
        // take the tag from the 302 Location header (e.g. .../releases/tag/v0.1.0)
        return try {
            val conn = URL("https://github.com/Maomaokuxs/rulesearch/releases/latest").openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "RuleSearch")
            val code = conn.responseCode
            val location = conn.getHeaderField("Location") ?: ""
            conn.disconnect()
            if (code !in 300..399 || location.isBlank()) return fetchGiteeRelease(current, allowSameVersion)
            val tagName = location.substringAfterLast("/tag/", "").trim()
            if (tagName.isBlank()) return fetchGiteeRelease(current, allowSameVersion)
            // 网页兜底只拿到 tag：按命名约定拼 APK 地址，否则应用内下载无地址
            // 只能跳浏览器（2026-12-15 API 403 限流实测 apkUrl 为空下载失败）。
            // 拼出的 GitHub 地址失败时 startDownload 还会自动切 Gitee 同名附件。
            val ver = tagName.removePrefix("v")
            val apkName = "RuleSearch-" + ver + "-arm64.apk"
            val apkUrl = "https://github.com/Maomaokuxs/rulesearch/releases/download/" + tagName + "/" + apkName
            compareWithCurrent(current, tagName, location, "", apkUrl, 0L, apkName, allowSameVersion)
        } catch (e: Exception) {
            fetchGiteeRelease(current)
        }
    }

    /** Gitee mirror fallback: update.json + APK in the mirror repo. */
    private fun fetchGiteeRelease(current: String, allowSameVersion: Boolean = false): UpdateState {
        return try {
            val conn = URL(
                "https://gitee.com/Maomaokuxs/rulesearch/raw/main/update.json",
            ).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "RuleSearch")
            if (conn.responseCode != 200) {
                conn.disconnect()
                return UpdateState.Error
            }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "")
            if (tagName.isBlank()) return UpdateState.Error
            compareWithCurrent(
                current,
                tagName,
                json.optString("html_url", "https://gitee.com/Maomaokuxs/rulesearch"),
                json.optString("body", ""),
                json.optString("apk_url", ""),
                json.optLong("apk_size", 0L),
                json.optString("apk_name", ""),
                allowSameVersion,
                json.optString("apk_sha256", "").lowercase()
                    .takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: "",
            )
        } catch (e: Exception) {
            UpdateState.Error
        }
    }

    private fun compareWithCurrent(
        current: String,
        tagName: String,
        htmlUrl: String,
        notes: String,
        apkUrl: String = "",
        apkSize: Long = 0L,
        apkName: String = "",
        allowSameVersion: Boolean = false,
        apkSha256: String = "",
    ): UpdateState {
        // 记录已知最新版本（菜单/状态卡留痕，重启保留）
        if (knownLatest != tagName) {
            knownLatest = tagName
            prefs.edit().putString(KEY_KNOWN_LATEST, tagName).apply()
        }
        val newer = compareVersions(current, tagName) > 0
        return if (newer || allowSameVersion) {
            UpdateState.Available(
                tagName, htmlUrl, notes, apkUrl, apkSize, apkName, apkSha256,
                reinstall = allowSameVersion && !newer,
            )
        } else {
            UpdateState.UpToDate
        }
    }

    private fun currentVersionName(): String {
        return try {
            val info = getApplication<Application>().packageManager.getPackageInfo(
                getApplication<Application>().packageName, 0
            )
            @Suppress("DEPRECATION")
            info.versionName ?: "0.0.0"
        } catch (e: Exception) { "0.0.0" }
    }


    /** 应用内下载状态 */
    var downloadState by mutableStateOf<DownloadState>(DownloadState.Idle)
        private set
    private var downloadJob: Job? = null
    private var downloadFile: File? = null

    /** 下载更新包到 cacheDir/updates/，流式写文件并更新进度。 */
    fun startDownload(apkUrl: String, apkName: String, apkSize: Long, version: String = "", apkSha256: String = "", force: Boolean = false) {
        if (downloadState is DownloadState.Downloading) return
        val done = downloadState as? DownloadState.Done
        // force=同版本重新下载：旧包可能就是被热修复替换前的那份，必须重下不能复用
        if (!force && done != null && version.isNotBlank() && done.version == version &&
            (apkSha256.isBlank() || done.sha256 == apkSha256) &&
            File(done.filePath).let { it.isFile && it.length() == done.size && done.size > 0 }
        ) return
        if (done != null) discardDownload()
        val app = getApplication<Application>()
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        // 远程文件名不可信：只认约定命名，其余回落固定名，防路径穿越写出更新目录
        val baseName = apkName.substringAfterLast('/').substringAfterLast('\\')
        val fileName = baseName.takeIf {
            it.matches(Regex("RuleSearch-[A-Za-z0-9._-]+\\.apk"))
        } ?: "RuleSearch-update.apk"
        val target = File(dir, fileName)
        if (target.canonicalFile.parentFile != dir.canonicalFile) return
        downloadFile = target
        downloadState = DownloadState.Downloading(0L, apkSize)
        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            val ver = Regex("RuleSearch-(.+)-arm64\\.apk").find(fileName)?.groupValues?.get(1)
            val giteeUrl = if (ver != null)
                "https://gitee.com/Maomaokuxs/rulesearch/releases/download/v" + ver + "/" + fileName
            else "https://gitee.com/Maomaokuxs/rulesearch/releases/download/" + fileName
            // 更新源模式管更新下载：自动 = GitHub 为主、失败/过慢自动切镜像；
            // 仅镜像源 = 只下镜像那一份，全程不连 GitHub。
            // 只等报错才切不够：主源在国内常是慢速滴流不报错，永远切不过去，
            // 故下面还有速度看门狗，太慢主动断开换下一源。
            val primaryLabel = if (apkUrl.contains("gitee.com")) "镜像源" else "GitHub"
            val urls = buildList {
                if (updateSourceMode == UpdateSourceMode.MIRROR_ONLY) {
                    add("镜像源" to giteeUrl)
                } else {
                    if (apkUrl.startsWith("https://")) add(primaryLabel to apkUrl)
                    if (giteeUrl.isNotBlank() && none { it.second == giteeUrl }) {
                        add("镜像源" to giteeUrl)
                    }
                }
            }
            var lastError: Exception? = null
            for ((index, source) in urls.withIndex()) {
            val (sourceLabel, url) = source
            try {
                withContext(Dispatchers.Main) {
                    if (downloadState is DownloadState.Downloading) {
                        downloadState = DownloadState.Downloading(0L, apkSize, sourceLabel)
                    }
                }
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.setRequestProperty("User-Agent", "RuleSearch")
                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }
                val total = if (apkSize > 0) apkSize else conn.contentLengthLong
                var downloaded = 0L
                var lastReported = 0L
                val startedAt = SystemClock.elapsedRealtime()
                conn.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            // 速度看门狗：还有下一源时，本源太慢就主动断开切换，
                            // 不等它报错（慢速滴流不报错是切不过去的根因）
                            if (index < urls.lastIndex) {
                                val elapsed = SystemClock.elapsedRealtime() - startedAt
                                val tooSlow = (elapsed > 12_000 && downloaded < 1024L * 1024) ||
                                    (elapsed > 25_000 && downloaded * 1000 / elapsed < 80L * 1024)
                                if (tooSlow) throw IllegalStateException("本源过慢，切换下一源")
                            }
                            if (downloaded - lastReported >= 256 * 1024) {
                                lastReported = downloaded
                                val snapshot = downloaded
                                withContext(Dispatchers.Main) {
                                    if (downloadState is DownloadState.Downloading) {
                                        downloadState = DownloadState.Downloading(snapshot, total, sourceLabel)
                                    }
                                }
                            }
                        }
                    }
                }
                conn.disconnect()
                // 大小校验：期望大小已知时对不上就是断流/坏包，不算完成；
                // 再验 zip 魔数，防错误页 HTML 被当 APK
                val expected = if (apkSize > 0) apkSize else total
                val magicOk = try {
                    target.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
                } catch (_: Exception) {
                    false
                }
                if (!magicOk || (expected > 0 && downloaded != expected)) {
                    throw IllegalStateException("下载文件不完整")
                }
                // 有哈希必验（GitHub digest / 镜像 apk_sha256）：对不上换下一源，都对不上不给装
                if (apkSha256.isNotBlank()) {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    target.inputStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            digest.update(buf, 0, n)
                        }
                    }
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actual != apkSha256) throw IllegalStateException("更新包校验失败")
                }
                withContext(Dispatchers.Main) {
                    if (downloadState is DownloadState.Downloading) {
                        downloadState = DownloadState.Done(
                            target.absolutePath, version, downloaded, apkSha256,
                        )
                    } else {
                        target.delete()
                    }
                }
                return@launch
            } catch (e: CancellationException) {
                target.delete()
                throw e
            } catch (e: Exception) {
                lastError = e
                target.delete()
                if (downloadState !is DownloadState.Downloading) return@launch
            }
            }
            withContext(Dispatchers.Main) {
                if (downloadState is DownloadState.Downloading) {
                    downloadState = DownloadState.Error
                }
            }
        }
    }

    /** 取消下载并删除半成品。 */
    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        downloadFile?.delete()
        downloadFile = null
        downloadState = DownloadState.Idle
    }

    /** 丢弃已下载的更新包（版本对不上/文件损坏时）。 */
    fun discardDownload() {
        (downloadState as? DownloadState.Done)?.let { File(it.filePath).delete() }
        downloadFile?.delete()
        downloadFile = null
        downloadState = DownloadState.Idle
    }

    /** 重置更新状态（弹窗关闭后调用）；下载中关闭则取消，
     * 已下载完成只保留与已知最新版一致的包，旧包直接丢弃防误装。 */
    fun resetUpdateState() {
        if (downloadState is DownloadState.Downloading) cancelDownload()
        val done = downloadState as? DownloadState.Done
        if (done != null && (done.version.isBlank() ||
                (knownLatest.isNotBlank() && done.version != knownLatest))
        ) {
            discardDownload()
        }
        updateState = UpdateState.Idle
    }
    /** 多选模式 */
    var selectionMode by mutableStateOf(false)
    /** 多选选中的 url */
    var selectedUrls by mutableStateOf<Set<String>>(emptySet())
        private set

    init {
        // 上次恢复中途进程被杀的残留：目录缺失就把 rollback 搬回，否则清掉
        try {
            val filesDir = getApplication<Application>().filesDir
            val rollback = File(filesDir, "restore_rollback")
            if (rollback.exists()) {
                for (dirName in listOf("rules", "hooks", "state", "background")) {
                    val bak = File(rollback, dirName)
                    val cur = File(filesDir, dirName)
                    if (bak.exists() && !cur.exists()) bak.renameTo(cur)
                }
                rollback.deleteRecursively()
            }
            File(filesDir, "restore_staging").deleteRecursively()
        } catch (_: Exception) {
        }
        disabledRules = prefs.getStringSet(KEY_DISABLED, emptySet()) ?: emptySet()
        history = loadHistory()
        favorites = loadFavorites()
        footprints = loadFootprints()
        totalFiltered = prefs.getLong(KEY_TOTAL_FILTERED, 0L)
        ruleHealth = loadPersistedHealth()
        viewModelScope.launch {
            // 先把用户规则目录告诉 Python 引擎，再加载规则列表
            withContext(Dispatchers.IO) {
                val mod = Python.getInstance().getModule("engine_bridge")
                mod.callAttr("init", userRulesDir().absolutePath)
                // 读内置词表，供界面过滤显示（失败就不过滤，不影响搜索）
                builtinWords = try {
                    val json = mod.callAttr("get_builtin_blocklist").toString()
                    JSONArray(json).let { arr ->
                        (0 until arr.length()).map { arr.getString(it) }.toSet()
                    }
                } catch (e: Exception) {
                    emptySet()
                }
            }
            loadRules()
            silentRecheckDeadRules()
            allBlockedWords = loadBlockedWords()
            refreshBlockedWordsDisplay()
        }
    }

    private fun userRulesDir(): File =
        File(getApplication<Application>().filesDir, "rules").also { it.mkdirs() }

    /**
     * 状态文件统一收纳 filesDir/state/（英文名），不在 filesDir 根目录散放。
     * 旧版散在根目录的同名文件首次访问时迁移进来；迁移失败回退旧路径不崩。
     */
    private fun stateFile(name: String): File {
        val filesDir = getApplication<Application>().filesDir
        val dir = File(filesDir, "state").also { it.mkdirs() }
        val target = File(dir, name)
        if (!target.exists()) {
            val legacy = File(filesDir, name)
            if (legacy.exists()) {
                val moved = try {
                    legacy.renameTo(target) || run {
                        legacy.copyTo(target, overwrite = false); legacy.delete(); true
                    }
                } catch (e: Exception) {
                    false
                }
                if (!moved && !target.exists()) return legacy
            }
        }
        return target
    }

    /** 检测结果落盘文件：重启 App 后检测状态还在。 */
    private fun ruleHealthFile(): File = stateFile("rule_health.json")

    /** 读落盘的检测结果；文件不存在或损坏时返回空。 */
    private fun loadPersistedHealth(): Map<String, RuleHealth> {
        return try {
            val file = ruleHealthFile()
            if (!file.exists()) return emptyMap()
            val arr = JSONArray(file.readText())
            val out = mutableMapOf<String, RuleHealth>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                if (name.isBlank()) continue
                out[name] = RuleHealth(
                    ok = o.optBoolean("ok"),
                    count = o.optInt("count"),
                    elapsedMs = o.optInt("elapsed_ms"),
                    error = if (o.isNull("error")) null else o.optString("error").ifEmpty { null },
                    checkedAt = o.optLong("checked_at"),
                    version = o.optString("version"),
                    failStreak = o.optInt("fail_streak"),
                )
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /** 把检测结果写盘。 */
    private fun savePersistedHealth(map: Map<String, RuleHealth>) {
        try {
            val arr = JSONArray()
            map.forEach { (name, h) ->
                arr.put(
                    JSONObject().apply {
                        put("name", name)
                        put("ok", h.ok)
                        put("count", h.count)
                        put("elapsed_ms", h.elapsedMs)
                        put("checked_at", h.checkedAt)
                        put("version", h.version)
                        put("fail_streak", h.failStreak)
                        if (h.error != null) put("error", h.error) else put("error", JSONObject.NULL)
                    },
                )
            }
            ruleHealthFile().writeText(arr.toString())
        } catch (e: Exception) {
            // 写盘失败不影响检测，只是不留档
        }
    }

    /** 健康落盘走 IO：搜索涌现期在主线程写文件会直接掉帧。 */
    private fun savePersistedHealthAsync(map: Map<String, RuleHealth>) {
        viewModelScope.launch(Dispatchers.IO) { savePersistedHealth(map) }
    }

    fun selectTab(i: Int) {
        selectedTab = i
    }

    fun isRuleEnabled(name: String) = name !in disabledRules

    fun setRuleEnabled(name: String, enabled: Boolean) {
        disabledRules = if (enabled) disabledRules - name else disabledRules + name
        prefs.edit().putStringSet(KEY_DISABLED, disabledRules).apply()
    }

    /** 当前启用的搜索源名；规则未加载完时返回 null（表示全部）。
     * 已标记失效（健康检测 ok=false）的规则直接跳过不参与搜索，
     * 未检测过的照常参与；手动检测更新后下次搜索自动按新名单。 */
    /** 失效标记是否仍生效：7 天过期、或规则版本已变，都自动解封。 */
    private fun isDeadMarked(rule: RuleUi): Boolean {
        val h = ruleHealth[rule.name] ?: return false
        if (h.ok) return false
        if (h.version.isNotEmpty() && rule.version.isNotEmpty() &&
            h.version != rule.version
        ) return false
        if (h.checkedAt > 0 &&
            System.currentTimeMillis() - h.checkedAt > HEALTH_TTL_MS
        ) return false
        return true
    }

    /** 清掉某条规则的健康记录（规则被更新/重装/导入覆盖后调用）。 */
    private fun clearHealth(name: String) {
        if (name in ruleHealth) {
            ruleHealth = ruleHealth - name
            savePersistedHealthAsync(ruleHealth)
        }
    }

    private fun enabledRuleNames(): List<String>? {
        if (rules.isEmpty()) return null
        val enabled = rules.filter { it.enabledInFile && isRuleEnabled(it.name) }
        val alive = enabled.filter { !isDeadMarked(it) }
        searchSkippedDeadRules = enabled.size - alive.size
        return alive.map { it.name }
    }

    fun search() {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        // 搜索中改词再搜：直接打断旧搜索，不静默拒绝（旧结果迟到由 gen 挡住）
        val enabled = enabledRuleNames()
        if (enabled != null && enabled.isEmpty()) {
            // 错误要上结果页可见，不能只写 error 就回首页装没反应
            searchJob?.cancel()
            searchGen++
            loading = false
            searched = true
            searchedKeyword = kw
            results = emptyList()
            error = if (searchSkippedDeadRules > 0) {
                "启用的规则均已标记失效，请到规则管理重新检测"
            } else {
                "请至少启用一个搜索源"
            }
            return
        }
        searched = true
        searchedKeyword = kw
        selectionMode = false
        selectedUrls = emptySet()
        // 筛选不跨搜索残留（onlyReachable 是持久偏好，保留）
        hiddenPanBrands = emptySet()
        sizeFilter = SizeFilter.ALL
        timeFilter = TimeFilter.ALL
        sortMode = SortMode.DEFAULT
        searchFailedRules = 0
        searchJob?.cancel()
        val gen = ++searchGen
        // 先清场：旧结果立刻消失，流式结果逐条追加（快源在前）
        loading = true
        error = null
        results = emptyList()
        selectedTab = 0 // 新搜索回到第一个 tab
        linkStatus = emptyMap()
        checkProgress = null
        filteredCount = 0
        searchFilteredTotal = 0
        searchDoneRules = 0
        searchTotalRules = enabled?.size ?: 0
        searchElapsedSec = 0.0
        searchJob = viewModelScope.launch {
            val startMs = SystemClock.uptimeMillis()
            try {
                // 规则还没加载完时先等它加载，再拿启用名单逐条跑
                val names = enabled ?: run {
                    loadRules()
                    enabledRuleNames().orEmpty()
                }
                if (searchGen != gen) return@launch
                if (names.isEmpty()) {
                    // 零规则（还没装）与全部禁用分开：前者走零规则空态，后者报错
                    if (rules.isNotEmpty()) {
                        error = if (searchSkippedDeadRules > 0) {
                            "启用的规则均已标记失效，请到规则管理重新检测"
                        } else {
                            "请至少启用一个搜索源"
                        }
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) { addToHistory(kw) }
                searchTotalRules = names.size
                // 并发限 8 条规则同时跑（与旧 search_all 的 max_workers 一致）；
                // 每条回来立刻追加，searchGen 守卫挡住旧搜索的迟到结果
                val semaphore = Semaphore(8)
                val seenUrls = mutableSetOf<String>()
                var filteredSum = 0
                // 结果合并刷新：攒 200ms 一批再上屏，子 pager 滑动期间
                // 由 queueFreshResults 暂缓，停稳后一次上屏（见字段区）。
                names.map { name ->
                    async {
                      try {
                        val jsonStr = semaphore.withPermit {
                            withContext(Dispatchers.IO) {
                                Python.getInstance()
                                    .getModule("engine_bridge")
                                    .callAttr("search_one", name, kw)
                                    .toString()
                            }
                        }
                        if (searchGen != gen) return@async
                        // JSON 解析/去重归一在 Default 线程：涌现期在主线程
                        // 解析几百条会挤占子 pager 切换与卡片入场动画帧。
                        val parsed = withContext(Dispatchers.Default) {
                            val o = JSONObject(jsonStr)
                            val err = if (o.isNull("error")) null
                                else o.optString("error").ifEmpty { null }
                            val freshParsed = parseResultArray(o.optJSONArray("results"))
                                .filter { synchronized(seenUrls) { seenUrls.add(normalizeUrl(it.url)) } }
                            Triple(err, freshParsed, o.optInt("filtered") to o.optInt("filtered_total"))
                        }
                        val ruleError = parsed.first
                        if (ruleError != null) {
                            searchFailedRules++
                            // 搜索成败回写健康：连续失败 2 次标失效，
                            // 成功一次清零并解封（手动检测口径不变）
                            val prev = ruleHealth[name]
                            val streak = (prev?.failStreak ?: 0) + 1
                            val ver = rules.firstOrNull { it.name == name }?.version.orEmpty()
                            ruleHealth = ruleHealth + (name to RuleHealth(
                                ok = streak < 2,
                                count = prev?.count ?: 0,
                                elapsedMs = prev?.elapsedMs ?: 0,
                                error = ruleError,
                                checkedAt = System.currentTimeMillis(),
                                version = ver,
                                failStreak = streak,
                            ))
                            savePersistedHealthAsync(ruleHealth)
                        } else if (ruleHealth[name]?.let { !it.ok || it.failStreak > 0 } == true) {
                            clearHealth(name)
                        }
                        val fresh = parsed.second
                        if (fresh.isNotEmpty()) queueFreshResults(gen, fresh)
                        val filteredDelta = parsed.third.first
                        filteredSum += filteredDelta
                        filteredCount = filteredSum
                        searchFilteredTotal += parsed.third.second
                        // 累计过滤数逐条累加落盘：流式搜索中途返回/取消时，
                        // 已拦截的条数也不能丢。口径只统计用户添加的过滤词，
                        // 内置词拦截由 Python 侧排除在 filtered 之外
                        if (filteredDelta > 0) {
                            totalFiltered += filteredDelta
                            prefs.edit().putLong(KEY_TOTAL_FILTERED, totalFiltered).apply()
                        }
                      } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                      } catch (e: Exception) {
                        // 单条桥接异常只算这条失败，不拖垮整批
                        if (searchGen == gen) searchFailedRules++
                      } finally {
                        if (searchGen == gen) searchDoneRules++
                      }
                    }
                }.awaitAll()
                flushPendingResults(force = true)
                if (searchGen != gen) return@launch
                searchElapsedSec = (SystemClock.uptimeMillis() - startMs) / 1000.0
                // 全部规则都失败：明确报网络/来源错误，不装作没搜到
                if (results.isEmpty() && names.isNotEmpty() &&
                    searchFailedRules >= names.size
                ) {
                    error = "全部搜索源都失败了，请检查网络后重试"
                }
                // 搜完先让排序/入场动画跑完，再启动链接检测，
                // 避免检测状态逐条刷新与动画抢帧
                viewModelScope.launch {
                    delay(400)
                    if (searchGen == gen) checkAllLinks()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 用户主动取消，不显示错误
                throw e
            } catch (e: Exception) {
                if (searchGen == gen) error = e.message ?: e.toString()
            } finally {
                // 只有最新任务才清 loading，避免旧任务覆盖新搜索状态
                if (searchGen == gen) loading = false
            }
        }
    }

    private suspend fun loadRules() {
        var loaded = false
        try {
            val jsonStr = withContext(Dispatchers.IO) {
                Python.getInstance()
                    .getModule("engine_bridge")
                    .callAttr("list_rules")
                    .toString()
            }
            val arr = JSONArray(jsonStr)
            rules = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RuleUi(
                    name = o.optString("name"),
                    type = if (o.optString("type") == "magnet") "magnet" else "pan",
                    source = o.optString("source", "builtin"),
                    version = o.optString("version"),
                    hasUpdateUrl = o.optBoolean("has_update_url"),
                    enabledInFile = o.optBoolean("enabled", true),
                    browse = o.optBoolean("browse", false),
                    browseHot = o.optBoolean("browse_hot", false),
                )
            }.distinctBy { it.name }
            loaded = true
        } catch (e: Exception) {
            // 规则加载失败就不展示管理界面，不阻塞搜索；
            // 失败时不裁剪健康/已下线记录，也不置 loaded（免得误报零规则）
        }
        if (loaded) {
            // 按现存规则清理检测结果：落盘的旧记录（规则已删/包里已无）不再算数
            val pruned = ruleHealth.filterKeys { name -> rules.any { it.name == name } }
            if (pruned != ruleHealth) {
                ruleHealth = pruned
                savePersistedHealth(pruned)
            }
            val prunedDelisted = delistedRules.filter { name ->
                rules.any { it.name == name }
            }.toSet()
            if (prunedDelisted != delistedRules) {
                delistedRules = prunedDelisted
                prefs.edit().putStringSet(KEY_DELISTED, prunedDelisted).apply()
            }
            rulesLoaded = true
        }
    }

    /** 解析 search_one 返回的 results 数组。 */
    private fun parseResultArray(arr: JSONArray?): List<SearchResultUi> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val r = arr.getJSONObject(i)
            SearchResultUi(
                title = r.optString("title"),
                url = r.optString("url"),
                size = r.optString("size"),
                time = r.optString("time"),
                source = r.optString("source"),
                kind = r.optString("kind", "pan"),
            )
        }
    }

    /** 返回首页：清空结果，回到空状态 */
    fun clearResults() {
        searchJob?.cancel()
        searchJob = null
        searchGen++ // 挡住已取消搜索的迟到结果
        loading = false
        results = emptyList()
        error = null
        searchedKeyword = ""
        searchFailedRules = 0
        filteredCount = 0
        searchDoneRules = 0
        searchTotalRules = 0
        searchElapsedSec = 0.0
        selectedTab = 0
        searched = false
        selectionMode = false
        selectedUrls = emptySet()
        linkStatus = emptyMap()
        checkProgress = null
        checkingLinks = false
        pendingLinkCheck = false
        checkGen++
        searchFilteredTotal = 0
        searchSkippedDeadRules = 0
    }

    /**
     * 检测当页所有 http(s) 链接的可访问性，磁力跳过。
     * 逐条出结果（先转圈再变有效/失效/未测出）；30 分钟内的缓存直接复用不重复请求；
     * force=true 时忽略缓存。新搜索开始后，旧检测的结果不再写入，
     * 避免覆盖新搜索的状态。
     */
    fun checkAllLinks(force: Boolean = false) {
        val targets = results.filter { it.url.startsWith("http") }
        if (targets.isEmpty()) return
        if (checkingLinks) {
            // 旧检测没完时新结果来了：排队，旧的收尾后自动补测新一批
            pendingLinkCheck = true
            return
        }
        checkingLinks = true
        val myGen = ++checkGen
        val searchAtStart = searchGen
        val now = SystemClock.uptimeMillis()
        val toProbe = mutableListOf<SearchResultUi>()
        val seeded = mutableMapOf<String, LinkStatus>()
        for (r in targets) {
            val cached = linkCheckCache[r.url]
            val ttl = if (cached?.first == LinkStatus.Unknown) 2 * 60_000L else LINK_CACHE_TTL_MS
            if (!force && cached != null && now - cached.second < ttl) {
                seeded[r.url] = cached.first
            } else {
                seeded[r.url] = LinkStatus.Checking
                toProbe.add(r)
            }
        }
        linkStatus = seeded
        checkProgress = if (toProbe.isEmpty()) null else 0 to toProbe.size
        if (toProbe.isEmpty()) {
            checkingLinks = false
            checkProgress = null
            return
        }
        viewModelScope.launch {
            val total = toProbe.size
            val done = AtomicInteger(0)
            // 状态合并刷新：攒 250ms 一批再写 linkStatus，
            // 避免每条检测完都让全部可见卡片重组、打断动画
            val pendingStatus = mutableMapOf<String, LinkStatus>()
            var lastStatusFlush = 0L
            fun flushStatus(force: Boolean = false) {
                synchronized(linkStatusLock) {
                    val nowMs = SystemClock.uptimeMillis()
                    if (pendingStatus.isEmpty()) return
                    if (!force && nowMs - lastStatusFlush < 250L) return
                    lastStatusFlush = nowMs
                    if (searchAtStart == searchGen) {
                        linkStatus = linkStatus + pendingStatus
                    }
                    pendingStatus.clear()
                }
            }
            // 进度条节流：最多 300ms 更新一次，避免逐条触发重组卡顿
            val lastProg = AtomicLong(0)
            try {
                withContext(Dispatchers.IO.limitedParallelism(8)) {
                    toProbe.map { r ->
                        async {
                            val st = checkLink(r.url)
                            if (searchAtStart == searchGen) {
                                linkCheckCache[r.url] = st to SystemClock.uptimeMillis()
                                synchronized(linkStatusLock) { pendingStatus[r.url] = st }
                                flushStatus()
                            }
                            val d = done.incrementAndGet()
                            val t = SystemClock.uptimeMillis()
                            if (searchAtStart == searchGen &&
                                (d == total || t - lastProg.get() >= 300)
                            ) {
                                lastProg.set(t)
                                checkProgress = d to total
                            }
                        }
                    }.awaitAll()
                }
                flushStatus(force = true)
            } finally {
                // 只在仍是最新检测任务时清状态，避免旧检测覆盖新检测
                if (myGen == checkGen) {
                    checkProgress = null
                    checkingLinks = false
                    if (pendingLinkCheck) {
                        pendingLinkCheck = false
                        checkAllLinks()
                    }
                }
            }
        }
    }

    /** 输入联想：历史记录中包含输入串的（空输入时返回最近 8 条） */
    fun suggestionsFor(input: String): List<String> {
        val h = history
        if (h.isEmpty()) return emptyList()
        return if (input.isBlank()) h.take(8)
        else h.filter { it.contains(input, ignoreCase = true) }.take(8)
    }

    fun clearHistory() {
        history = emptyList()
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    fun deleteHistoryItem(item: String) {
        history = history.filter { it != item }
        prefs.edit().putString(KEY_HISTORY, JSONArray(history).toString()).apply()
    }

    /** 在线实时搜索建议（百度 sugrec），失败返回空（只用历史联想）。 */
    suspend fun onlineSuggestions(input: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL(
                "https://www.baidu.com/sugrec?prod=pc&wd=" + URLEncoder.encode(input, "UTF-8"),
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36",
            )
            val text = conn.inputStream.bufferedReader().readText()
            val arr = JSONObject(text).optJSONArray("g") ?: return@withContext emptyList()
            List(arr.length()) { i -> arr.getJSONObject(i).optString("q") }
                .filter { it.isNotBlank() }
                .take(6)
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ===== 收藏 =====

    fun isFavorite(url: String) =
        favorites.any { normalizeUrl(it.url) == normalizeUrl(url) }

    fun toggleFavorite(r: SearchResultUi) {
        favorites = if (isFavorite(r.url)) {
            favorites.filter { normalizeUrl(it.url) != normalizeUrl(r.url) }
        } else {
            listOf(FavoriteUi(r.title, r.url, r.size, r.time, r.source, r.kind)) + favorites
        }
        saveFavorites()
    }

    fun removeFavorite(url: String) {
        favorites = favorites.filter { normalizeUrl(it.url) != normalizeUrl(url) }
        saveFavorites()
    }

    // ===== 浏览（收藏页下拉切换，无关键词自由浏览） =====

    /** 收藏页当前形态：false=收藏，true=浏览（底栏图标/文字同步）；
     *  落盘保持，切换后一直保持直到再改（2026-12-27 用户定）。 */
    var browseMode by mutableStateOf(prefs.getBoolean(KEY_BROWSE_MODE, false))
        private set
    /** 浏览页独立显示（默认关，落盘）：开则底栏四项（搜索/收藏/浏览/我的），
     *  收藏页不再切换；关则关闭独立、恢复收藏页内切换（2026-12-27 用户定）。 */
    var browseStandalone by mutableStateOf(prefs.getBoolean(KEY_BROWSE_STANDALONE, false))
        private set
    /** 浏览筛选：0=全部 1=热门 2=最新 */
    var browseFilter by mutableIntStateOf(0)
        private set
    var browseResults by mutableStateOf<List<SearchResultUi>>(emptyList())
        private set
    var browseLoading by mutableStateOf(false)
        private set
    var browseError by mutableStateOf<String?>(null)
        private set
    /** 浏览筛选：语言（默认汉语）/ 类型 / 来源（null=全部来源）/ 排序，本地过滤不重新拉源 */
    var browseLanguage by mutableStateOf(BrowseLanguage.ZH)
    var browseKind by mutableStateOf(BrowseKind.ALL)
    var browseSource by mutableStateOf<String?>(null)
    var browseSort by mutableStateOf(SortMode.DEFAULT)

    /** 当前浏览结果里出现过的来源（按混排出现顺序，筛选框用） */
    val browseSources: List<String>
        get() = browseResults.map { it.source }.distinct()

    val browseFilterActive: Boolean
        get() = browseLanguage != BrowseLanguage.ZH ||
            browseKind != BrowseKind.ALL ||
            browseSource != null ||
            browseSort != SortMode.DEFAULT

    /** 浏览结果经语言/类型/来源筛选与大小/时间排序后的可见列表 */
    val browseVisibleResults: List<SearchResultUi>
        get() {
            val filtered = browseResults.filter { r ->
                (browseLanguage == BrowseLanguage.ALL ||
                    browseLanguageOf(r.title) == browseLanguage) &&
                    (browseKind == BrowseKind.ALL ||
                        (browseKind == BrowseKind.MAGNET) == (r.kind == "magnet")) &&
                    (browseSource == null || r.source == browseSource)
            }
            return when (browseSort) {
                SortMode.SIZE_DESC ->
                    filtered.sortedByDescending { parseSizeBytes(it.size) ?: -1L }
                SortMode.SIZE_ASC ->
                    filtered.sortedBy { parseSizeBytes(it.size) ?: Long.MAX_VALUE }
                SortMode.TIME_DESC ->
                    filtered.sortedByDescending { parseTimeMs(it.time) ?: -1L }
                else -> filtered
            }
        }

    fun clearBrowseFilters() {
        browseLanguage = BrowseLanguage.ZH
        browseKind = BrowseKind.ALL
        browseSource = null
        browseSort = SortMode.DEFAULT
    }

    private var browseJob: Job? = null
    private var browseGen = 0
    private var browseLoadedFilter = -1

    fun updateBrowseMode(on: Boolean) {
        browseMode = on
        prefs.edit().putBoolean(KEY_BROWSE_MODE, on).apply()
        if (on) ensureBrowseLoaded()
    }

    /** 浏览页可见时确保已加载（独立页/重启后保持浏览形态都走这里）。 */
    fun ensureBrowseLoaded() {
        if (browseLoadedFilter != browseFilter && !browseLoading) loadBrowse()
    }

    fun updateBrowseStandalone(v: Boolean) {
        browseStandalone = v
        prefs.edit().putBoolean(KEY_BROWSE_STANDALONE, v).apply()
        if (v) ensureBrowseLoaded()
    }

    fun updateBrowseFilter(f: Int) {
        if (f == browseFilter && browseLoadedFilter == f) return
        browseFilter = f
        loadBrowse()
    }

    fun refreshBrowse() = loadBrowse()

    /** 并发拉各浏览源（只认已启用且带 browse_url 的规则），按源轮转混排。 */
    private fun loadBrowse() {
        browseJob?.cancel()
        val gen = ++browseGen
        val filter = browseFilter
        browseLoading = true
        browseError = null
        browseJob = viewModelScope.launch {
            try {
                if (rules.isEmpty()) loadRules()
                var targets = rules.filter {
                    it.browse && it.enabledInFile && it.name !in disabledRules
                }
                if (targets.isEmpty()) {
                    // 已装规则多半是加 browse_url 之前的旧版：静默拉规则更新，
                    // 只应用带浏览地址且未被本地改过的，用户不用去商店手动更新
                    val updates = checkRuleUpdates().filter {
                        !it.isNew && !it.localModified && it.error == null &&
                            it.newYaml.contains("browse_url")
                    }
                    var applied = false
                    for (u in updates) {
                        if (applyRuleUpdate(u.name, u.newYaml, u.file, u.hookSha256)) applied = true
                    }
                    if (applied) {
                        targets = rules.filter {
                            it.browse && it.enabledInFile && it.name !in disabledRules
                        }
                    }
                }
                // (规则名, 模式)：全部=最新全源+热门源的热门；热门=只热门；最新=只最新
                val jobs = when (filter) {
                    1 -> targets.filter { it.browseHot }.map { it.name to "hot" }
                    2 -> targets.map { it.name to "latest" }
                    else -> targets.map { it.name to "latest" } +
                        targets.filter { it.browseHot }.map { it.name to "hot" }
                }
                if (jobs.isEmpty()) {
                    if (browseGen == gen) {
                        browseResults = emptyList()
                        browseError = "没有可浏览的搜索源，请先在规则商店安装或更新规则"
                        browseLoadedFilter = filter
                    }
                    return@launch
                }
                val semaphore = Semaphore(8)
                val perSource = jobs.map { (name, mode) ->
                    async {
                        try {
                            val jsonStr = semaphore.withPermit {
                                withContext(Dispatchers.IO) {
                                    Python.getInstance()
                                        .getModule("engine_bridge")
                                        .callAttr("browse_one", name, mode)
                                        .toString()
                                }
                            }
                            val o = JSONObject(jsonStr)
                            if (o.isNull("error") || o.optString("error").isEmpty()) {
                                parseResultArray(o.optJSONArray("results"))
                            } else {
                                emptyList()
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            emptyList()
                        }
                    }
                }.awaitAll()
                if (browseGen != gen) return@launch
                // 按源轮转混排 + url 去重，避免单源霸屏
                val seen = mutableSetOf<String>()
                val mixed = mutableListOf<SearchResultUi>()
                var idx = 0
                while (mixed.size < 400) {
                    var added = false
                    for (list in perSource) {
                        if (idx < list.size) {
                            added = true
                            val r = list[idx]
                            if (seen.add(normalizeUrl(r.url))) mixed.add(r)
                        }
                    }
                    if (!added) break
                    idx++
                }
                browseResults = mixed
                // 换档后已选来源可能不在新结果里，失效就回到全部来源
                if (browseSource != null && mixed.none { it.source == browseSource }) {
                    browseSource = null
                }
                browseLoadedFilter = filter
                if (mixed.isEmpty()) browseError = "浏览加载失败，请检查网络后重试"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (browseGen == gen) browseError = "浏览加载失败，请检查网络后重试"
            } finally {
                if (browseGen == gen) browseLoading = false
            }
        }
    }

    private fun saveFavorites() {
        val arr = JSONArray()
        for (f in favorites) {
            arr.put(
                JSONObject().apply {
                    put("title", f.title)
                    put("url", f.url)
                    put("size", f.size)
                    put("time", f.time)
                    put("source", f.source)
                    put("kind", f.kind)
                },
            )
        }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    private fun loadFavorites(): List<FavoriteUi> {
        val json = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FavoriteUi(
                    title = o.optString("title"),
                    url = o.optString("url"),
                    size = o.optString("size"),
                    time = o.optString("time"),
                    source = o.optString("source"),
                    kind = o.optString("kind", "pan"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ===== 足迹 =====

    /** 点开一条结果时记录足迹（去重，最多 100 条）。 */
    fun addFootprint(r: SearchResultUi) {
        footprints = (
            listOf(
                FootprintUi(
                    title = r.title,
                    url = r.url,
                    source = r.source,
                    kind = r.kind,
                    clickedAt = System.currentTimeMillis(),
                    size = r.size,
                    time = r.time,
                ),
            ) + footprints.filter { normalizeUrl(it.url) != normalizeUrl(r.url) }
        ).take(100)
        saveFootprints()
    }

    fun removeFootprint(url: String) {
        footprints = footprints.filter { normalizeUrl(it.url) != normalizeUrl(url) }
        saveFootprints()
    }

    fun clearFootprints() {
        footprints = emptyList()
        prefs.edit().remove(KEY_FOOTPRINTS).apply()
    }

    private fun saveFootprints() {
        val arr = JSONArray()
        for (f in footprints) {
            arr.put(
                JSONObject().apply {
                    put("title", f.title)
                    put("url", f.url)
                    put("source", f.source)
                    put("kind", f.kind)
                    put("clickedAt", f.clickedAt)
                    put("size", f.size)
                    put("time", f.time)
                },
            )
        }
        prefs.edit().putString(KEY_FOOTPRINTS, arr.toString()).apply()
    }

    private fun loadFootprints(): List<FootprintUi> {
        val json = prefs.getString(KEY_FOOTPRINTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FootprintUi(
                    title = o.optString("title"),
                    url = o.optString("url"),
                    source = o.optString("source"),
                    kind = o.optString("kind", "pan"),
                    clickedAt = o.optLong("clickedAt", 0L),
                    size = o.optString("size"),
                    time = o.optString("time"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ===== 内容过滤 =====

    private fun blocklistFile(): File = stateFile("blocked_words.txt")

    private fun loadBlockedWords(): List<String> {
        val f = blocklistFile()
        if (!f.exists()) return emptyList()
        return f.readLines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    /** 界面展示用：过滤掉内置词，文件本身不动。 */
    private fun refreshBlockedWordsDisplay() {
        blockedWords = allBlockedWords.filter { it !in builtinWords }
    }

    private fun saveBlockedWords() {
        blocklistFile().writeText(allBlockedWords.joinToString("\n"))
    }

    /** 加过滤词（去重去空；已在内置词表中的不再重复添加），下次搜索生效。 */
    fun addBlockedWord(w: String) {
        val word = w.trim()
        if (word.isEmpty() || word in allBlockedWords || word in builtinWords) return
        allBlockedWords = allBlockedWords + word
        saveBlockedWords()
        refreshBlockedWordsDisplay()
    }

    /** 批量添加过滤词（导入/多行输入）：去空白去重合并，返回（新增，跳过）。 */
    fun addBlockedWords(words: List<String>): Pair<Int, Int> {
        var added = 0
        var skipped = 0
        val merged = allBlockedWords.toMutableList()
        for (raw in words) {
            val w = raw.trim()
            if (w.isEmpty() || w in merged || w in builtinWords) {
                skipped++
            } else {
                merged += w
                added++
            }
        }
        if (added > 0) {
            allBlockedWords = merged
            saveBlockedWords()
            refreshBlockedWordsDisplay()
        }
        return added to skipped
    }

    fun removeBlockedWord(w: String) {
        allBlockedWords = allBlockedWords - w
        saveBlockedWords()
        refreshBlockedWordsDisplay()
    }

    /** 清空用户自建过滤词（内置词表不受影响，仍在后台生效）。 */
    fun clearBlockedWords() {
        allBlockedWords = emptyList()
        saveBlockedWords()
        refreshBlockedWordsDisplay()
    }

    /** 批量删除用户过滤词。 */
    fun removeBlockedWords(words: Set<String>) {
        if (words.isEmpty()) return
        allBlockedWords = allBlockedWords - words
        saveBlockedWords()
        refreshBlockedWordsDisplay()
    }

    // ===== 多选 =====

    fun toggleSelectionMode() {
        selectionMode = !selectionMode
        if (!selectionMode) selectedUrls = emptySet()
    }

    fun toggleSelect(url: String) {
        selectedUrls = if (url in selectedUrls) selectedUrls - url else selectedUrls + url
    }

    /** 选中的结果（按当前列表顺序） */
    fun selectedResults(): List<SearchResultUi> {
        val sel = selectedUrls
        // 跨子页选中都算，不能只取当前子页把另一页的选中静默丢掉
        return results.filter { it.url in sel }
    }

    // ===== 规则管理（导入/删除/测试/更新） =====

    /** 单条规则试跑。 */
    suspend fun testRule(
        name: String,
        keyword: String,
        recordHealth: Boolean = true,
    ): RuleTestResult = try {
        withContext(Dispatchers.IO) {
            val jsonStr = Python.getInstance()
                .getModule("engine_bridge")
                .callAttr("test_rule", name, keyword)
                .toString()
            val o = JSONObject(jsonStr)
            val arr = o.optJSONArray("results") ?: JSONArray()
            val parsedError = if (o.isNull("error")) null else o.optString("error").ifEmpty { null }
            if (parsedError != null) {
                android.util.Log.e(
                    "RuleSearch",
                    "test_rule原始返回 [$name]: $jsonStr".take(2000),
                )
            }
            val result = RuleTestResult(
                results = List(arr.length()) { i ->
                    val r = arr.getJSONObject(i)
                    SearchResultUi(
                        title = r.optString("title"),
                        url = r.optString("url"),
                        size = r.optString("size"),
                        time = r.optString("time"),
                        source = r.optString("source"),
                        kind = r.optString("kind", "pan"),
                    )
                },
                error = parsedError,
                elapsedMs = o.optInt("elapsed_ms"),
            )
            // 单条测通即解封、测失败即标记，不必跑满检测全部
            if (recordHealth) withContext(Dispatchers.Main) {
                val ver = rules.firstOrNull { it.name == name }?.version.orEmpty()
                ruleHealth = ruleHealth + (name to RuleHealth(
                    ok = result.error == null,
                    count = result.results.size,
                    elapsedMs = result.elapsedMs,
                    error = result.error,
                    checkedAt = System.currentTimeMillis(),
                    version = ver,
                    failStreak = if (result.error == null) 0 else 2,
                ))
                savePersistedHealth(ruleHealth)
            }
            result
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        RuleTestResult(emptyList(), "${e.javaClass.simpleName}: ${e.message}", 0)
    }

    /**
     * 冷启动静默复查失效规则（2026-12-23 用户定）：只查已标记失效的，
     * 测通即解封，测不通保持原标记原样（不刷新时间、不新标记），
     * 防止一次误检（代理假活等）让可用规则一直被跳过。
     * 全程后台不挡界面；用户开始搜索（或手动检测全部）时让路：
     * 未派发的复查等搜索结束再续，已在跑的单条不打断（Python 调用
     * 取消不了，硬取消只会丢结果还占着线程）。
     */
    private fun silentRecheckDeadRules() {
        if (silentRecheckJob != null) return
        val dead = rules.filter { isDeadMarked(it) }
        if (dead.isEmpty()) return
        silentRecheckJob = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO.limitedParallelism(4)) {
                    dead.map { rule ->
                        async {
                            // 搜索/手动检测优先：等它们结束再派发这一条
                            while (loading || testingAllRules) delay(300)
                            val r = try {
                                testRule(rule.name, "三体", recordHealth = false)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                null
                            }
                            // 只认测通：报错/异常一律不动原标记
                            if (r != null && r.error == null) {
                                withContext(Dispatchers.Main) {
                                    // 复查期间规则可能已被删/更新/手动测过，
                                    // 只在仍是失效标记时才解封，不覆盖新结果
                                    val cur = rules.firstOrNull { it.name == rule.name }
                                    if (cur != null && isDeadMarked(cur)) {
                                        ruleHealth = ruleHealth + (rule.name to RuleHealth(
                                            ok = true,
                                            count = r.results.size,
                                            elapsedMs = r.elapsedMs,
                                            error = null,
                                            checkedAt = System.currentTimeMillis(),
                                            version = cur.version,
                                            failStreak = 0,
                                        ))
                                        savePersistedHealthAsync(ruleHealth)
                                        android.util.Log.i(
                                            "RuleSearch",
                                            "静默复查解封 ${rule.name}: ${r.results.size} 条",
                                        )
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 静默复查失败不打扰用户，下次冷启动再试
                android.util.Log.e("RuleSearch", "静默复查异常", e)
            }
        }
    }

    /** 一键检测全部搜索源：逐个试跑，实时更新每条的健康状态。 */
    fun testAllRules(keyword: String = "三体") {
        if (testingAllRules || rules.isEmpty()) return
        testingAllRules = true
        viewModelScope.launch {
            val total = rules.size
            val done = AtomicInteger(0)
            // 不先清空：旧结果留着，哪条出新结果就覆盖哪条
            val out = ConcurrentHashMap<String, RuleHealth>(
                ruleHealth.filterKeys { name -> rules.any { it.name == name } },
            )
            try {
                withContext(Dispatchers.IO.limitedParallelism(4)) {
                    rules.map { rule ->
                        async {
                            val h = try {
                                val r = testRule(rule.name, keyword, recordHealth = false)
                                RuleHealth(
                                    // 只报错才算失效；无报错但 0 条结果也算能搜（站上可能没这个资源）
                                    ok = r.error == null,
                                    count = r.results.size,
                                    elapsedMs = r.elapsedMs,
                                    error = r.error,
                                    checkedAt = System.currentTimeMillis(),
                                    version = rule.version,
                                    failStreak = if (r.error == null) 0 else 2,
                                )
                            } catch (e: Exception) {
                                android.util.Log.e(
                                    "RuleSearch",
                                    "规则检测异常 ${rule.name}",
                                    e,
                                )
                                RuleHealth(
                                    ok = false,
                                    error = "${e.javaClass.simpleName}: ${e.message}",
                                    checkedAt = System.currentTimeMillis(),
                                    version = rule.version,
                                    failStreak = 2,
                                )
                            }
                            out[rule.name] = h
                            ruleTestProgress = done.incrementAndGet() to total
                            val snapshot = HashMap(out)
                            ruleHealth = snapshot // 逐步刷新 UI
                            savePersistedHealth(snapshot)
                            if (!h.ok) {
                                android.util.Log.e(
                                    "RuleSearch",
                                    "规则检测失败 ${rule.name}: ${h.error}",
                                )
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                ruleTestProgress = null
                testingAllRules = false
            }
        }
    }

    /** 导入 YAML 规则：先校验，通过后写入用户规则目录并重载。 */
    suspend fun importRule(fileName: String, yamlText: String): ImportResult = try {
        withContext(Dispatchers.IO) {
            if (yamlText.length > 512 * 1024) {
                return@withContext ImportResult(false, error = "规则文件过大")
            }
            val mod = Python.getInstance().getModule("engine_bridge")
            val v = JSONObject(mod.callAttr("validate_rule", yamlText).toString())
            if (!v.optBoolean("ok")) {
                val importErr = if (v.isNull("error")) null else v.optString("error").ifEmpty { null }
                return@withContext ImportResult(false, error = importErr.orEmpty())
            }
            val name = v.optString("name")
            // 同名导入覆盖旧的，不留两条同名规则
            if (rules.any { it.name == name && it.source == "user" }) {
                mod.callAttr("delete_user_rule", name)
            }
            // 文件名只取 basename 并净化，防文件提供方给 ../../ 之类名字写出目录
            val base = fileName.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9_.-]"), "_").trim('.', '_')
                .ifBlank { "rule-${System.currentTimeMillis()}" }
            val safeName =
                if (base.endsWith(".yaml") || base.endsWith(".yml")) base else "$base.yaml"
            File(userRulesDir(), safeName).writeText(yamlText)
            mod.callAttr("reload_rules")
            loadRules()
            withContext(Dispatchers.Main) { clearHealth(name) }
            ImportResult(true, name = name)
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        ImportResult(false, error = e.message ?: e.toString())
    }

    /** zip 规则包导入结果：成功/跳过条数与说明。 */
    data class ZipImportResult(val imported: Int, val skipped: Int, val message: String)

    /**
     * 导入规则包 zip：包内 rules 目录的 yaml（或根目录 yaml）+ hooks 目录的 py，
     * manifest.json 可选。逐条校验，冲突按版本号高者覆盖，低/等版本跳过。
     * zip 内结构一律英文名；路径穿越条目直接跳过。
     */
    suspend fun importRuleZip(bytes: ByteArray): ZipImportResult =
        withContext(Dispatchers.IO) {
            // 先查后解：中央目录核对条目数与将读内容总量，超限整包拒绝不落盘
            val within = zipWithinLimits(bytes, 200, 20L * 1024 * 1024, Long.MAX_VALUE) {
                val p = it.replace('\\', '/')
                p.endsWith(".yaml") || p.endsWith(".yml") ||
                    (p.endsWith(".py") && (p.startsWith("hooks/") || "/hooks/" in p))
            }
            if (!within) {
                return@withContext ZipImportResult(0, 0, "规则包过大，已停止导入")
            }
            val mod = Python.getInstance().getModule("engine_bridge")
            var imported = 0
            var skipped = 0
            var totalBytes = 0L
            var entryCount = 0
            val importedNames = mutableListOf<String>()
            val importedVersions = mutableMapOf<String, String>()
            lateinit var zipRef: ZipInputStream
            // 单条限读，防 zip 炸弹把内存吃爆；超限返回 null
            fun readCapped(cap: Int): ByteArray? {
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = zipRef.read(buf)
                    if (n < 0) break
                    if (out.size() + n > cap) return null
                    out.write(buf, 0, n)
                }
                return out.toByteArray()
            }
            val hooksDir = File(getApplication<Application>().filesDir, "hooks")
                .also { it.mkdirs() }
            try {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                    zipRef = zip
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (++entryCount > 200 || totalBytes > 20L * 1024 * 1024) {
                            return@withContext ZipImportResult(
                                imported, skipped, "规则包过大，已停止导入",
                            )
                        }
                        val path = entry.name.replace('\\', '/')
                        val baseName = path.substringAfterLast('/')
                        when {
                            entry.isDirectory || path.contains("..") -> Unit
                            (path.endsWith(".yaml") || path.endsWith(".yml")) &&
                                !baseName.startsWith(".") -> {
                                val raw = readCapped(512 * 1024)
                                if (raw == null) {
                                    skipped++
                                    zip.closeEntry()
                                    entry = zip.nextEntry
                                    continue
                                }
                                totalBytes += raw.size
                                val text = raw.toString(Charsets.UTF_8)
                                val v = JSONObject(
                                    mod.callAttr("validate_rule", text).toString()
                                )
                                if (!v.optBoolean("ok")) {
                                    skipped++
                                } else {
                                    val name = v.optString("name")
                                    val newVer = Regex(
                                        "(?m)^version:\\s*[\"']?([^\"'\\s]+)"
                                    ).find(text)?.groupValues?.get(1).orEmpty()
                                    // 同包内同名多条：跟已导入的版本比，不被低版本覆盖
                                    val localVer = importedVersions[name]
                                        ?: rules.firstOrNull { it.name == name }
                                            ?.version.orEmpty()
                                    if (localVer.isNotEmpty() && newVer.isNotEmpty() &&
                                        compareVersions(localVer, newVer) >= 0
                                    ) {
                                        skipped++
                                    } else {
                                        // 同名旧规则先删，避免两文件同名
                                        if (rules.any { it.name == name && it.source == "user" }) {
                                            mod.callAttr("delete_user_rule", name)
                                        }
                                        File(userRulesDir(), baseName).writeText(text)
                                        importedNames += name
                                        importedVersions[name] = newVer
                                        imported++
                                    }
                                }
                            }
                            path.endsWith(".py") &&
                                (path.startsWith("hooks/") || "/hooks/" in path) -> {
                                // hook 名必须是合法模块名，且不能影子劫持常用库
                                val modName = baseName.removeSuffix(".py")
                                val shadow = setOf(
                                    "requests", "yaml", "json", "os", "sys", "re",
                                    "time", "hashlib", "bs4", "urllib", "http",
                                )
                                if (modName.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) &&
                                    modName !in shadow
                                ) {
                                    val raw = readCapped(512 * 1024)
                                    if (raw != null) {
                                        totalBytes += raw.size
                                        File(hooksDir, baseName).writeBytes(raw)
                                    } else {
                                        skipped++
                                    }
                                } else {
                                    skipped++
                                }
                            }
                            else -> Unit
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } catch (e: Exception) {
                return@withContext ZipImportResult(
                    imported, skipped, "导入失败：${e.message ?: e}",
                )
            }
            // 只导了 hook 也要重载失效旧模块
            run {
                mod.callAttr("reload_rules")
                loadRules()
                withContext(Dispatchers.Main) {
                    importedNames.forEach { clearHealth(it) }
                }
            }
            ZipImportResult(
                imported, skipped,
                "导入完成：成功 $imported 条，跳过 $skipped 条",
            )
        }

    /** 导出全部规则为 zip 字节：rules 目录 yaml + hooks 目录 py + manifest.json。 */
    suspend fun exportRulesZip(): ByteArray = withContext(Dispatchers.IO) {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val manifest = JSONArray()
            val usedNames = mutableSetOf<String>()
            for (rule in rules) {
                val yaml = getRuleYaml(rule.name)
                if (yaml.isBlank()) continue
                // 中文名净化后全变下划线会重名（____.yaml 重复条目致导出失败），
                // 加名字哈希后缀保证唯一，导入按 yaml 内 name 认规则不受影响
                val base = rule.name.replace(Regex("[^A-Za-z0-9_.-]"), "_")
                    .trim('_').ifBlank { "rule" }
                var fileName = base + "-" +
                    rule.name.hashCode().toUInt().toString(16) + ".yaml"
                var n = 2
                while (!usedNames.add(fileName)) {
                    fileName = base + "-" + (n++) + ".yaml"
                }
                zip.putNextEntry(ZipEntry("rules/$fileName"))
                zip.write(yaml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                manifest.put(
                    JSONObject()
                        .put("name", rule.name)
                        .put("type", rule.type)
                        .put("version", rule.version)
                        .put("file", fileName),
                )
            }
            val hooksDir = File(getApplication<Application>().filesDir, "hooks")
            hooksDir.listFiles { f -> f.extension == "py" }?.forEach { f ->
                zip.putNextEntry(ZipEntry("hooks/${f.name}"))
                zip.write(f.readBytes())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                JSONObject().put("rules", manifest).toString()
                    .toByteArray(Charsets.UTF_8),
            )
            zip.closeEntry()
        }
        out.toByteArray()
    }


    // ===== 数据备份与恢复（只备用户数据，不备软件本身） =====
    // 范围：已安装规则+hooks、收藏/历史/足迹/设置（prefs 全量）、
    // 用户自加过滤词与累计计数、规则健康结果、背景图文件。
    // 内置过滤词、内置资源、字体不进备份。

    /** 导出用户数据备份 zip 字节。 */
    suspend fun exportBackupZip(): ByteArray = withContext(Dispatchers.IO) {
        val filesDir = getApplication<Application>().filesDir
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put(
                "backup.json",
                JSONObject()
                    .put("app", "rulesearch")
                    .put("type", "user-backup")
                    .put("version", 1)
                    .put("createdAt", System.currentTimeMillis())
                    .toString().toByteArray(Charsets.UTF_8),
            )
            // prefs 全量带类型序列化：收藏/历史/足迹/设置/启用状态/计数都在里面
            val prefsJson = JSONObject()
            for ((k, v) in prefs.all) {
                val item = when (v) {
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Set<*> -> JSONObject().put("t", "ss")
                        .put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                if (item != null) prefsJson.put(k, item)
            }
            put("prefs.json", prefsJson.toString().toByteArray(Charsets.UTF_8))
            // 用户文件目录：规则/hooks/状态（过滤词/健康）/背景图
            for (dirName in listOf("rules", "hooks", "state", "background")) {
                val dir = File(filesDir, dirName)
                dir.walkTopDown().filter { it.isFile }.forEach { f ->
                    if (f.path.contains("__pycache__")) return@forEach
                    val rel = f.relativeTo(filesDir).path
                    put(rel, f.readBytes())
                }
            }
        }
        out.toByteArray()
    }

    /**
     * 导入恢复用户数据备份：先校验 backup.json 与 prefs.json，
     * 通过后替换用户文件目录并全量恢复 prefs。返回（成功，说明）；
     * 成功后需重启应用让各状态重新读取。
     */
    suspend fun importBackupZip(bytes: ByteArray): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val filesDir = getApplication<Application>().filesDir
            val staging = File(filesDir, "restore_staging")
            val rollback = File(filesDir, "restore_rollback")
            try {
                // 先查后解：中央目录核对条目数/单条/总量，超限整包拒绝，
                // 不把恶意压缩包先全量解进内存再查限额
                if (!zipWithinLimits(
                        bytes, 1000, 128L * 1024 * 1024, 64L * 1024 * 1024,
                    ) { true }
                ) {
                    return@withContext false to "备份文件异常过大"
                }
                val entries = mutableMapOf<String, ByteArray>()
                var totalSize = 0L
                var entryCount = 0
                ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                    var e = zip.nextEntry
                    while (e != null) {
                        if (!e.isDirectory) {
                            // 流式限读兜底（中央目录可造假）：边读边查，
                            // 超限在多分配一个缓冲块内就停，不整条读完
                            if (++entryCount > 1000) {
                                return@withContext false to "备份文件异常过大"
                            }
                            val cap = minOf(
                                64L * 1024 * 1024,
                                128L * 1024 * 1024 - totalSize,
                            )
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var over = false
                            while (true) {
                                val n = zip.read(buf)
                                if (n < 0) break
                                if (out.size() + n > cap) {
                                    over = true
                                    break
                                }
                                out.write(buf, 0, n)
                            }
                            if (over) {
                                return@withContext false to "备份文件异常过大"
                            }
                            val data = out.toByteArray()
                            totalSize += data.size
                            entries[e.name] = data
                        }
                        e = zip.nextEntry
                    }
                }
                val meta = entries["backup.json"]?.let {
                    JSONObject(it.toString(Charsets.UTF_8))
                } ?: return@withContext false to "不是有效的备份文件"
                if (meta.optString("app") != "rulesearch" ||
                    meta.optString("type") != "user-backup"
                ) {
                    return@withContext false to "不是 RuleSearch 数据备份"
                }
                if (meta.optInt("version", 0) !in 1..1) {
                    return@withContext false to "备份版本不兼容，请更新应用后重试"
                }
                val prefsJson = entries["prefs.json"]?.let {
                    JSONObject(it.toString(Charsets.UTF_8))
                } ?: return@withContext false to "备份缺少设置数据"
                // prefs 白名单+期望类型：未知键跳过，已知键类型不对整份拒绝，
                // 防构造备份把布尔键写成字符串致重启后类型化读取崩溃环
                val prefTypes = mapOf(
                    "disabled_rules" to "ss", "delisted_rules" to "ss",
                    "search_history" to "s", "favorites" to "s", "footprints" to "s",
                    "total_filtered" to "l", "theme_mode" to "s", "ui_style" to "s",
                    "accent_color" to "s", "glass_effect" to "s", "glass_global" to "b",
                    "predictive_back" to "b", "home_history_visible" to "b",
                    "browse_mode" to "b", "browse_standalone" to "b",
                    "background_mask" to "f", "app_font" to "s",
                    "auto_check_update" to "b", "mirror_source_enabled" to "b",
                    "update_source_mode" to "s", "known_latest_version" to "s",
                    "update_remind_version_b2" to "s", "update_remind_count_b2" to "i",
                    "update_remind_last_date_b2" to "s", "update_skipped_version_b2" to "s",
                    "announcement_seen_ids" to "ss", "announcement_important_last" to "s",
                    "only_reachable" to "b", "app_icon" to "s",
                )
                val pkeys = prefsJson.keys()
                while (pkeys.hasNext()) {
                    val key = pkeys.next()
                    val item = prefsJson.getJSONObject(key)
                    val want = prefTypes[key] ?: continue
                    val v = item.opt("v")
                    val typeOk = item.optString("t") == want && when (want) {
                        "s" -> v is String
                        "b" -> v is Boolean
                        "i", "l" -> v is Number
                        "f" -> v is Number
                        "ss" -> v is JSONArray &&
                            (0 until v.length()).all { v.opt(it) is String }
                        else -> false
                    }
                    if (!typeOk) return@withContext false to "备份设置数据损坏"
                }
                val allowed = listOf("rules/", "hooks/", "state/", "background/")
                val shadowHooks = setOf(
                    "requests", "yaml", "json", "os", "sys", "re", "time",
                    "hashlib", "bs4", "urllib", "http",
                )
                val fileEntries = entries.filterKeys { name ->
                    if (!allowed.any { name.startsWith(it) } || name.contains("..") ||
                        name.contains("\\")
                    ) return@filterKeys false
                    val base = name.substringAfterLast('/')
                    when {
                        name.startsWith("rules/") ->
                            (base.endsWith(".yaml") || base.endsWith(".yml")) &&
                                !base.startsWith(".")
                        name.startsWith("hooks/") -> {
                            val mod = base.removeSuffix(".py")
                            base.endsWith(".py") &&
                                mod.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) &&
                                mod !in shadowHooks
                        }
                        name.startsWith("state/") ->
                            base in setOf("blocked_words.txt", "rule_health.json")
                        else -> base == "background.jpg"
                    }
                }
                // 原子恢复：先写暂存区，全部成功才与现目录交换；
                // 任一步失败回滚旧目录，不出现删光后写一半
                staging.deleteRecursively()
                rollback.deleteRecursively()
                for ((name, data) in fileEntries) {
                    val target = File(staging, name)
                    target.parentFile?.mkdirs()
                    target.writeBytes(data)
                }
                val dirs = listOf("rules", "hooks", "state", "background")
                try {
                    for (dirName in dirs) {
                        val cur = File(filesDir, dirName)
                        if (cur.exists()) {
                            val bak = File(rollback, dirName)
                            bak.parentFile?.mkdirs()
                            if (!cur.renameTo(bak)) {
                                cur.copyRecursively(bak, overwrite = true)
                                cur.deleteRecursively()
                            }
                        }
                        val staged = File(staging, dirName)
                        if (staged.exists()) {
                            if (!staged.renameTo(cur)) {
                                staged.copyRecursively(cur, overwrite = true)
                            }
                        } else {
                            cur.mkdirs()
                        }
                    }
                    val editor = prefs.edit().clear()
                    val keys = prefsJson.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k !in prefTypes) continue
                        val item = prefsJson.getJSONObject(k)
                        when (item.optString("t")) {
                            "s" -> editor.putString(k, item.optString("v"))
                            "i" -> editor.putInt(k, item.optInt("v"))
                            "l" -> editor.putLong(k, item.optLong("v"))
                            "f" -> editor.putFloat(k, item.optDouble("v").toFloat())
                            "b" -> editor.putBoolean(k, item.optBoolean("v"))
                            "ss" -> {
                                val arr = item.optJSONArray("v") ?: JSONArray()
                                editor.putStringSet(
                                    k,
                                    (0 until arr.length()).map { arr.optString(it) }.toSet(),
                                )
                            }
                        }
                    }
                    if (!editor.commit()) throw IllegalStateException("设置写入失败")
                } catch (e: Exception) {
                    // 回滚：删掉已换上的新目录，把旧目录搬回
                    for (dirName in dirs) {
                        val cur = File(filesDir, dirName)
                        val bak = File(rollback, dirName)
                        if (bak.exists()) {
                            cur.deleteRecursively()
                            if (!bak.renameTo(cur)) {
                                bak.copyRecursively(cur, overwrite = true)
                            }
                        }
                    }
                    throw e
                }
                staging.deleteRecursively()
                rollback.deleteRecursively()
                true to "恢复完成（${fileEntries.size} 个文件），重启后生效"
            } catch (e: Exception) {
                staging.deleteRecursively()
                rollback.deleteRecursively()
                false to "恢复失败：${e.message ?: e}"
            }
        }

    /** 删除用户自建规则。 */
    suspend fun deleteUserRule(name: String): Boolean = try {
        withContext(Dispatchers.IO) {
        val ok = Python.getInstance()
            .getModule("engine_bridge")
            .callAttr("delete_user_rule", name)
            .toString().toBoolean()
        if (ok) {
            loadRules()
            // 规则删了，它的检测结果一起删
            val updated = ruleHealth - name
            ruleHealth = updated
            savePersistedHealth(updated)
            if (name in delistedRules) {
                delistedRules = delistedRules - name
                prefs.edit().putStringSet(KEY_DELISTED, delistedRules).apply()
            }
            // 同名规则日后重装不应继承旧的禁用状态
            if (name in disabledRules) {
                disabledRules = disabledRules - name
                prefs.edit().putStringSet(KEY_DISABLED, disabledRules).apply()
            }
        }
        ok
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /**
     * 对比商店清单刷新已下线标记。清单拉不到/为空时保留旧标记，
     * 返回 false；成功返回 true（哪怕一条下线都没有）。
     */
    suspend fun refreshDelistedRules(): Boolean = withContext(Dispatchers.IO) {
        try {
            val arr = JSONArray(
                Python.getInstance()
                    .getModule("engine_bridge")
                    .callAttr("delisted_rules", mirrorSourceEnabled)
                    .toString(),
            )
            if (arr.length() > 0 && !arr.getJSONObject(0).isNull("error")) {
                return@withContext false
            }
            val names = List(arr.length()) { i ->
                arr.getJSONObject(i).optString("name")
            }.filter { it.isNotBlank() }.toSet()
            withContext(Dispatchers.Main) {
                delistedRules = names
                prefs.edit().putStringSet(KEY_DELISTED, names).apply()
            }
            true
        } catch (e: Exception) {
            android.util.Log.e("RuleSearch", "已下线规则检查失败", e)
            false
        }
    }

    /** 取规则原文（导出用）。 */
    suspend fun getRuleYaml(name: String): String = try {
        withContext(Dispatchers.IO) {
            Python.getInstance()
                .getModule("engine_bridge")
                .callAttr("get_rule_yaml", name)
                .toString()
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        ""
    }

    /** 检查规则更新：先拉 rules/manifest.json，发现新规则与新版本。 */
    suspend fun checkRuleUpdates(): List<RuleUpdate> = try {
        withContext(Dispatchers.IO) {
        val arr = JSONArray(
            Python.getInstance()
                .getModule("engine_bridge")
                .callAttr("check_updates", mirrorSourceEnabled)
                .toString(),
        )
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            RuleUpdate(
                name = o.optString("name"),
                currentVersion = o.optString("current_version"),
                newVersion = o.optString("new_version"),
                newYaml = o.optString("new_yaml"),
                error = if (o.isNull("error")) null else o.optString("error").ifEmpty { null },
                isNew = o.optBoolean("is_new", false),
                file = o.optString("file"),
                localModified = o.optBoolean("local_modified", false),
                hookSha256 = o.optString("hook_sha256"),
            )
        }
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        listOf(RuleUpdate(name = "部分规则", error = "检查更新失败：${e.message ?: e}"))
    }

    /** 写入新版规则并重载；写进用户规则目录（装下来的规则 source 为 user、才可删）。 */
    suspend fun applyRuleUpdate(name: String, newYaml: String, file: String = "", hookSha256: String = ""): Boolean = try {
        withContext(Dispatchers.IO) {
            val ok = Python.getInstance()
                .getModule("engine_bridge")
                .callAttr("apply_rule_update", name, newYaml, file, hookSha256)
                .toString().toBoolean()
            if (ok) {
                loadRules()
                withContext(Dispatchers.Main) { clearHealth(name) }
            }
            ok
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** 规则商店本次实际走的源（GitHub/jsdelivr 镜像/国内镜像），界面展示用。 */
    var storeSource by mutableStateOf("")
        private set

    /** 规则商店：拉清单并与本地比 version。返回（列表，错误信息）；清单拉不到时错误非空。 */
    suspend fun fetchStore(): Pair<List<StoreRule>, String?> = try {
        withContext(Dispatchers.IO) {
        val arr = JSONArray(
            Python.getInstance()
                .getModule("engine_bridge")
                .callAttr("fetch_store", mirrorSourceEnabled)
                .toString(),
        )
        if (arr.length() > 0) {
            val first = arr.getJSONObject(0)
            if (!first.isNull("error")) {
                return@withContext emptyList<StoreRule>() to first.optString("error")
            }
        }
        val list = List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            StoreRule(
                name = o.optString("name"),
                type = o.optString("type", "pan"),
                version = o.optString("version"),
                localVersion = o.optString("local_version"),
                file = o.optString("file"),
                status = o.optString("status"),
            )
        }
        if (arr.length() > 0) {
            storeSource = arr.getJSONObject(0).optString("source")
        }
        list to null
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList<StoreRule>() to "清单拉取失败，请稍后再试"
    }

    /** 规则商店批量安装：返回（装成功的规则名，失败条数）。 */
    suspend fun installStoreRules(names: List<String>): Pair<List<String>, Int> = try {
        withContext(Dispatchers.IO) {
            val o = JSONObject(
                Python.getInstance()
                    .getModule("engine_bridge")
                    .callAttr("install_store_rules", JSONArray(names).toString(), mirrorSourceEnabled)
                    .toString(),
            )
            val installedArr = o.optJSONArray("installed")
            val installed = List(installedArr?.length() ?: 0) { i ->
                installedArr!!.getString(i)
            }
            val failed = o.optJSONObject("failed")?.length() ?: 0
            if (installed.isNotEmpty()) {
                loadRules()
                withContext(Dispatchers.Main) {
                    installed.forEach { clearHealth(it) }
                }
            }
            installed to failed
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList<String>() to names.size
    }

    private fun loadHistory(): List<String> {
        val json = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun addToHistory(kw: String) {
        val updated = (listOf(kw) +
            history.filter { !it.equals(kw, ignoreCase = true) }).take(20)
        history = updated
        prefs.edit().putString(KEY_HISTORY, JSONArray(updated).toString()).apply()
    }

    /**
     * 按 kind 分组：网盘在前，磁力在后（derivedStateOf 缓存，避免每次重组都重算）。
     * 两组恒定存在（可为空）：流式搜索中分段位置不跳、计数实时涨。
     */
    val groupedResults: List<Pair<String, List<SearchResultUi>>> by derivedStateOf {
        val pan = ArrayList<SearchResultUi>()
        val magnet = ArrayList<SearchResultUi>()
        // 未知 kind 归网盘：子 pager 固定两页，第三组会让分段与页面对不上
        for (r in results) if (r.kind == "magnet") magnet.add(r) else pan.add(r)
        listOf("网盘" to pan, "磁力" to magnet)
    }

    /** tab 标题（按实际有结果的分组） */
    val tabTitles: List<String> by derivedStateOf { groupedResults.map { it.first } }

    /** 筛选框"只显示可访问的链接"开关：开启时若还没检测过就自动跑一遍。 */
    fun setOnlyReachableFilter(v: Boolean) {
        onlyReachable = v
        prefs.edit().putBoolean("only_reachable", v).apply()
        if (v && linkStatus.isEmpty() && !checkingLinks) {
            checkAllLinks()
        }
    }

    /** 切换外观模式：themeMode 是 State，读它的组合会重组，整 App 立即变色。 */
    // 注意：不能叫 setThemeMode——属性 themeMode 的 JVM setter 就叫这个，会平台声明冲突。
    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
    }

    /** 切换界面样式：uiStyle 是 State，读它的组合会重组，整 App 立即换装。 */
    // 注意：不能叫 setUiStyle——属性 uiStyle 的 JVM setter 就叫这个，会平台声明冲突。
    fun setStyle(style: UiStyle) {
        uiStyle = style
        prefs.edit().putString(KEY_UI_STYLE, style.key).apply()
    }

    /** 切换高亮色：accentColor 是 State，读它的组合会重组，整 App 立即变色。 */
    // 注意：不能叫 setAccentColor——属性 accentColor 的 JVM setter 就叫这个，会平台声明冲突。
    fun setAccent(accent: AccentColor) {
        accentColor = accent
        prefs.edit().putString(KEY_ACCENT_COLOR, accent.key).apply()
    }

    /** 切换玻璃效果：glassEffect 是 State，底栏形态立即联动。 */
    // 注意：不能叫 setGlassEffect——属性 glassEffect 的 JVM setter 就叫这个，会平台声明冲突。
    fun setGlass(effect: GlassEffect) {
        glassEffect = effect
        prefs.edit().putString(KEY_GLASS_EFFECT, effect.key).apply()
    }

    /** 切换全局玻璃适配：glassGlobal 是 State，组件表面立即联动，不重置导航。 */
    fun updateGlassGlobal(v: Boolean) {
        glassGlobal = v
        prefs.edit().putBoolean(KEY_GLASS_GLOBAL, v).apply()
    }

    /** 切换预测性返回：predictiveBack 是 State，返回容器立即联动。 */
    fun updatePredictiveBack(v: Boolean) {
        predictiveBack = v
        prefs.edit().putBoolean(KEY_PREDICTIVE_BACK, v).apply()
    }

    fun updateHomeHistoryVisible(v: Boolean) {
        homeHistoryVisible = v
        prefs.edit().putBoolean(KEY_HOME_HISTORY_VISIBLE, v).apply()
    }

    /** 切换应用字体：appFont 是 State，根部 Typography 立即换字体。 */
    fun setFont(font: AppFont) {
        appFont = font
        prefs.edit().putString(KEY_APP_FONT, font.key).apply()
    }

    /** 设置全局背景图：复制进 filesDir/background/（英文名），落盘即生效。 */
    fun setBackgroundImage(uri: android.net.Uri) {
        val app = getApplication<android.app.Application>()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = java.io.File(app.filesDir, "background").apply { mkdirs() }
                val dest = java.io.File(dir, "background.jpg")
                val tmp = java.io.File(dir, "background.tmp")
                app.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                } ?: error("无法读取所选图片")
                // 先写临时文件再改名，拷贝中途失败不毁旧图
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                withContext(Dispatchers.Main) {
                    backgroundImage = dest.absolutePath
                    backgroundVersion++
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        app, "背景图设置失败", android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    fun clearBackgroundImage() {
        val app = getApplication<android.app.Application>()
        java.io.File(app.filesDir, "background/background.jpg").delete()
        backgroundImage = null
        backgroundVersion++
    }

    fun updateBackgroundMask(v: Float) {
        backgroundMask = v
        prefs.edit().putFloat(KEY_BACKGROUND_MASK, v).apply()
    }

    /** 筛选框里切换网盘品牌的勾选 */
    fun togglePanBrandHidden(brand: String) {
        hiddenPanBrands =
            if (brand in hiddenPanBrands) hiddenPanBrands - brand else hiddenPanBrands + brand
    }

    /** 当前 tab 出现过的网盘品牌（筛选框用） */
    val tabPanBrands: List<String> by derivedStateOf {
        groupedResults.getOrNull(selectedTab)?.second
            ?.mapNotNull { panBrandOf(it.url) }?.distinct().orEmpty()
    }

    /** 当前 tab 的结果（含可访问筛选、网盘品牌筛选和排序） */
    /** 指定子页（网盘/磁力）的结果列表，子 pager 每页一份。 */
    fun tabResults(index: Int): List<SearchResultUi> {
        val base = groupedResults.getOrNull(index)?.second ?: emptyList()
        // 快路：无筛选且默认排序时直接用分组列表。旧实现每批结果都对
        // 全量结果逐条解析品牌/大小/时间（正则+日期解析），涌现期
        // 每 100ms 在主线程重算两页，是切页与入场卡顿的大头。
        val noFilters = !onlyReachable && hiddenPanBrands.isEmpty() &&
            sizeFilter == SizeFilter.ALL && timeFilter == TimeFilter.ALL
        val list = if (noFilters) base else base.filter { r ->
            (!onlyReachable || linkStatus[r.url] != LinkStatus.Unreachable) &&
                (hiddenPanBrands.isEmpty() || panBrandOf(r.url)?.let { it !in hiddenPanBrands } != false) &&
                (sizeFilter == SizeFilter.ALL || parseSizeBytes(r.size)?.let { bytes ->
                    when (sizeFilter) {
                        SizeFilter.ALL -> true
                        SizeFilter.SMALL -> bytes < 1L * 1024 * 1024 * 1024
                        SizeFilter.MEDIUM -> bytes in (1L * 1024 * 1024 * 1024)..(5L * 1024 * 1024 * 1024)
                        SizeFilter.LARGE -> bytes > 5L * 1024 * 1024 * 1024
                    }
                } != false) &&
                (timeFilter == TimeFilter.ALL || parseTimeMs(r.time)?.let { ms ->
                    when (timeFilter) {
                        TimeFilter.ALL -> true
                        TimeFilter.TODAY -> {
                            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                            fmt.format(java.util.Date(ms)) == fmt.format(java.util.Date())
                        }
                        TimeFilter.LAST_3_DAYS ->
                            System.currentTimeMillis() - ms in -86_400_000L..3L * 24 * 60 * 60 * 1000
                        TimeFilter.LAST_7_DAYS ->
                            System.currentTimeMillis() - ms in -86_400_000L..7L * 24 * 60 * 60 * 1000
                    }
                } != false)
        }
        return when (sortMode) {
            SortMode.DEFAULT -> {
                // 相关性排序随每批结果增量进行（0.2.1 口径）：旧改法搜索中
                // 按到达顺序、搜完才一次排序，且同帧启用 animateItem，
                // 5 条全可见时整列重排上移（2026-12-19 用户实证）。
                // 现在上屏已 200ms 合并、切页暂缓、解析移后台，增量排序
                // 把位移摊到各批，搜完顺序不再变化。
                val kw = searchedKeyword.trim()
                if (kw.isEmpty()) list
                else list.sortedByDescending { relevanceScore(it.title, kw) }
            }
            SortMode.SIZE_DESC ->
                list.sortedByDescending { parseSizeBytes(it.size) ?: Long.MIN_VALUE }
            SortMode.SIZE_ASC ->
                list.sortedBy { parseSizeBytes(it.size) ?: Long.MAX_VALUE }
            SortMode.TIME_DESC ->
                list.sortedByDescending { parseTimeMs(it.time) ?: Long.MIN_VALUE }
            SortMode.SOURCE -> list.sortedBy { it.source }
        }
    }

    val currentTabResults: List<SearchResultUi> by derivedStateOf {
        tabResults(selectedTab)
    }

    /**
     * 两子页结果缓存：子 pager 滑动每帧重组时直接取缓存，
     * 不再对两页全量过滤+排序+相关性打分（横滑卡顿根因）。
     * 输入状态变化时 derivedStateOf 自动失效重算。
     */
    val tabResultsCached: List<List<SearchResultUi>> by derivedStateOf {
        listOf(tabResults(0), tabResults(1))
    }

    companion object {
        private const val KEY_DISABLED = "disabled_rules"
        private const val KEY_DELISTED = "delisted_rules"
        private const val KEY_HISTORY = "search_history"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_FOOTPRINTS = "footprints"
        private const val KEY_TOTAL_FILTERED = "total_filtered"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_UI_STYLE = "ui_style"
        private const val KEY_ACCENT_COLOR = "accent_color"
        private const val KEY_GLASS_EFFECT = "glass_effect"
        private const val KEY_GLASS_GLOBAL = "glass_global"
        private const val KEY_PREDICTIVE_BACK = "predictive_back"
        private const val KEY_HOME_HISTORY_VISIBLE = "home_history_visible"
        private const val KEY_BROWSE_MODE = "browse_mode"
        private const val KEY_BROWSE_STANDALONE = "browse_standalone"
        private const val KEY_BACKGROUND_MASK = "background_mask"
        private const val KEY_APP_FONT = "app_font"
        private const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
        private const val KEY_MIRROR_SOURCE = "mirror_source_enabled"
        private const val KEY_UPDATE_SOURCE_MODE = "update_source_mode"
        private const val KEY_KNOWN_LATEST = "known_latest_version"
        private const val KEY_REMIND_VERSION = "update_remind_version_b2"
        private const val KEY_REMIND_COUNT = "update_remind_count_b2"
        private const val KEY_REMIND_LAST_DATE = "update_remind_last_date_b2"
        private const val KEY_SKIPPED_VERSION = "update_skipped_version_b2"
        private const val KEY_ANNOUNCEMENT_SEEN = "announcement_seen_ids"
        private const val KEY_ANNOUNCEMENT_IMPORTANT_LAST = "announcement_important_last"
        /** 链接检测结果缓存有效期：30 分钟 */
        private const val LINK_CACHE_TTL_MS = 30L * 60 * 1000
        /** 失效标记有效期：7 天，过期自动解封重试 */
        private const val HEALTH_TTL_MS = 7L * 24 * 60 * 60 * 1000
    }
}

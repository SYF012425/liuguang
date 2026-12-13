package com.liuguang.space.content

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 留光 · 云端同步客户端
 *
 * ════════════════════════════════════════════════════════════════
 * 设计原则(改这个文件前先读)
 * ════════════════════════════════════════════════════════════════
 *
 * 1. **只同步公开光团**
 *    私密光团永远留在这台设备上。这不是"目前没做",是设计:
 *    用户原话「有些是不想被别人看见的隐私」。
 *    所以这里的每个方法都只处理 `isPublic == true` 的光团,
 *    私密数据从架构上就不可能被发出去。
 *
 * 2. **离线优先,任何失败都不能影响本地**
 *    所有网络调用都:
 *      - 在后台线程跑(主线程绝不阻塞)
 *      - 有 5 秒超时
 *      - 失败只打日志,不抛给 UI,不弹错误
 *    理由:12/13 真机测试、12/26 决赛,现场网络不可控。
 *    服务器挂了 App 也必须能正常用 —— 只是"看不到别人的光团"而已。
 *
 * 3. **账号登录必须经过云端**
 *    这是用户明确要求的:「账号和密码是否能通过云端,都需要云端验证」。
 *    本地不再保存密码副本,`login()` 只认服务器返回的 token。
 *    改本地文件绕过密码这条路走不通了。
 *
 * 4. **删除是真的删云端**
 *    用户明确要求:「删除光团是否是真的删了而不是只是本地的」。
 *    `deleteMemory()` 会调 `/api/unshare`,服务器把 deleted 置 1,
 *    之后任何人拉 nearby 都拿不到它。
 *
 * ════════════════════════════════════════════════════════════════
 * 为什么用 HttpURLConnection 而不是 OkHttp/Retrofit
 * ════════════════════════════════════════════════════════════════
 * 项目现在零第三方网络依赖。加 OkHttp 要多一个依赖、多一份体积、
 * 多一个可能和 SDK 冲突的版本。比赛只有几个接口,标准库够用。
 */

internal object CloudApi {
    /**
     * 服务器地址。
     *
     * ⚠️ 10.0.2.2 是 Android 模拟器访问宿主机 localhost 的特殊地址,
     *    真机上它不可达,所以放在后面只是给本地调试用。
     *    正式地址必须是公网 IP。
     */
    private const val BASE = "http://39.96.19.51:8080"

    /** 网络超时(毫秒)。5 秒:够慢网络完成,又不会让用户等太久 */
    private const val TIMEOUT_MS = 5000

    /** 所有网络操作在这个线程池里跑,绝不占用主线程 */
    private val io = Executors.newFixedThreadPool(2)

    // ---- 状态(Compose 观察) ----

    /** 当前是否已连接云端。false 时所有上传/拉取都跳过 */
    val online = androidx.compose.runtime.mutableStateOf(false)

    /** 最近一次网络错误,便于界面显示"离线"提示 */
    val lastError = androidx.compose.runtime.mutableStateOf<String?>(null)

    /** 云端统计(光团数 / 贡献者数),演示时可以直接念给评委听 */
    val cloudOrbCount = androidx.compose.runtime.mutableStateOf(0)

    // -----------------------------------------------------------------------
    // HTTP 基础设施
    // -----------------------------------------------------------------------

    private fun request(
        path: String,
        body: JSONObject?,
        method: String = if (body == null) "GET" else "POST",
    ): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(BASE + path)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                if (body != null) doOutput = true
            }
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body.toString())
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r ->
                    r.readText()
                }
            }.orEmpty()
            if (text.isBlank()) return null
            val obj = JSONObject(text)
            if (code in 200..299) {
                obj
            } else {
                lastError.value = obj.optString("error", "HTTP $code")
                null
            }
        } catch (e: Exception) {
            // 断网、超时、DNS 失败、明文被拦都走这里 —— 只记录,不抛。
            // 记录异常**类名**:很多网络异常 getMessage() 是 null,
            // 只看 message 会得到 "failed: null",根本分不清是超时还是权限问题。
            val detail = "${e.javaClass.simpleName}: ${e.message}"
            lastError.value = detail
            android.util.Log.w("liuguang", "cloud $path failed -> $detail", e)
            if (e is java.io.IOException) {
                online.value = false
            }
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    // -----------------------------------------------------------------------
    // 账号:必须云端验证
    // -----------------------------------------------------------------------

    /**
     * 注册(异步)。回调在主线程执行:成功传 null,失败传错误提示。
     *
     * ⚠️ 为什么必须是异步:
     *    Android 主线程禁止网络操作,同步调用会抛
     *    `NetworkOnMainThreadException`(message 是 null,极难排查 —— 一开始
     *    只看到 "failed: null",完全不知道为什么失败)。
     *    现在所有网络都进 io 线程池,主线程只负责收结果。
     */
    fun register(context: Context, name: String, password: String, onResult: (String?) -> Unit) {
        io.execute {
            val body = JSONObject().apply {
                put("name", name)
                put("password", password)
            }
            val res = request("/api/register", body)
            val err = when {
                res == null -> lastError.value ?: "无法连接云端"
                res.optString("token").isEmpty() -> "服务器没有返回 token"
                else -> {
                    saveSession(context, res.optString("user", name), res.optString("token"))
                    online.value = true
                    null
                }
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(err) }
        }
    }

    /**
     * 登录(异步)。**只认云端**。
     *
     * ⚠️ 和旧版的区别:
     *    旧版 AuthStore 在本地比对密码哈希,改一下 SharedPreferences 就能绕过。
     *    现在本地没有密码副本,唯一依据是服务器返回的 token ——
     *    这就是用户要的「云端验证」。
     */
    fun login(context: Context, name: String, password: String, onResult: (String?) -> Unit) {
        io.execute {
            val body = JSONObject().apply {
                put("name", name)
                put("password", password)
            }
            val res = request("/api/login", body)
            val err = when {
                res == null -> lastError.value ?: "无法连接云端"
                res.optString("token").isEmpty() -> "服务器没有返回 token"
                else -> {
                    saveSession(context, res.optString("user", name), res.optString("token"))
                    online.value = true
                    null
                }
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(err) }
        }
    }

    /** 退出登录:吊销云端 token,并清掉本地会话 */
    fun logout(context: Context) {
        val token = token(context)
        if (!token.isNullOrEmpty()) {
            io.execute {
                request("/api/logout", JSONObject().put("token", token))
            }
        }
        clearSession(context)
    }

    /** 会话 token 是否还有效(服务器说了算) */
    fun verifySession(context: Context, onResult: (Boolean) -> Unit) {
        val token = token(context)
        if (token.isNullOrEmpty()) {
            onResult(false)
            return
        }
        io.execute {
            val res = request("/api/whoami", JSONObject().put("token", token))
            val ok = res != null
            online.value = ok
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(ok) }
        }
    }

    // -----------------------------------------------------------------------
    // 公开光团:上传 / 拉取 / 删除
    // -----------------------------------------------------------------------

    /**
     * 上传一个公开光团。
     *
     * ⚠️ 调用方必须自己判断 `memory.isPublic`。
     *    这里再校验一次,双重保险 —— 私密数据漏上去是不可挽回的。
     */
    fun shareMemory(context: Context, memory: Memory) {
        if (!memory.isPublic) {
            // 私密光团绝不上传。这条日志只打一次警告,不打扰用户。
            android.util.Log.d("liuguang", "skip sharing private memory ${memory.id}")
            return
        }
        val token = token(context) ?: return
        io.execute {
            val body = JSONObject().apply {
                put("token", token)
                put("id", memory.id)
                put("title", memory.title)
                put("quote", memory.quote)
                put("name", memory.name)
                memory.image?.let { put("image", it) }
                memory.audio?.let { put("audio", it) }
                memory.model?.let { put("model", it) }
                memory.video?.let { put("video", it) }
                // 坐标可能为 null(旧数据),服务器按 0 处理
                put("x", memory.posX ?: 0f)
                put("y", memory.posY ?: 0f)
                put("z", memory.posZ ?: 0f)
                put("createdAt", memory.createdAt)
            }
            val res = request("/api/share", body)
            online.value = res != null
            android.util.Log.i(
                "liuguang",
                "cloud share ${memory.id}: ${if (res != null) "ok" else lastError.value}",
            )
        }
    }

    /**
     * 从云端删除一个光团。
     *
     * 用户明确要求:「删除光团是否是真的删了而不是只是本地的」。
     * 这里调 `/api/unshare`,服务器把该行 deleted 置 1,
     * 之后任何人的 nearby 查询都不会再返回它。
     */
    /**
     * 从云端删除一个公开光团。
     *
     * 用户明确要求:「删除光团是否是真的删了而不是只是本地的」。
     * 这里调 `/api/unshare`,服务器把该行 deleted 置 1,
     * 之后任何人的 nearby 查询都不会再返回它。
     *
     * @param onResult 回调主线程:null=成功,非 null=失败原因。
     *   ⚠️ 2026-12-13 真机实测修复「删不掉」:
     *     原实现在**没有 token 时静默 return** —— 删除看起来成功(本地没了),
     *     实际云端没删,下次同步光团复活。
     *     现在把失败原因传出去,调用方必须让用户知道。
     */
    fun unshareMemory(context: Context, memoryId: String, onResult: ((String?) -> Unit)? = null) {
        val token = token(context)
        if (token == null) {
            android.util.Log.w("liuguang", "cloud unshare $memoryId: NO TOKEN (未登录/会话丢失)")
            onResult?.let { cb ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    cb("登录会话已失效,请重新登录后再删除")
                }
            }
            return
        }
        io.execute {
            val body = JSONObject().apply {
                put("token", token)
                put("id", memoryId)
            }
            var res = request("/api/unshare", body)
            if (res == null) {
                // 第一次失败(可能超时):等 1.5 秒重试一次
                android.util.Log.w("liuguang", "cloud unshare $memoryId failed, retrying...")
                Thread.sleep(1500)
                res = request("/api/unshare", body)
            }
            val err = if (res != null) null else (lastError.value ?: "网络异常")
            android.util.Log.i(
                "liuguang",
                "cloud unshare $memoryId: ${if (res != null) "ok" else "FAILED twice: $err"}",
            )
            onResult?.let { cb ->
                android.os.Handler(android.os.Looper.getMainLooper()).post { cb(err) }
            }
        }
    }

    /**
     * 拉取附近的公开光团(别人留下的)。
     *
     * ⚠️ 坐标语义:每个人的空间原点都是自己房间的中心,
     *    所以这是"相对位置相近",不是真实世界地图。
     *    要做真地图需要 PICO Spatial Anchor —— 赛后的事。
     *
     * @param onResult 回调在主线程执行,拿到的是可以直接塞进 MemoryListState 的 Memory 列表
     */
    /**
     * 拉取附近的公开光团。
     *
     * @param onResult 回调在主线程执行。
     *   ⚠️ 语义区分(2026-12-13 真机实测修复):
     *     · 成功 → onResult(列表,可能为空) — 调用方应**替换**本地地图光团
     *     · 失败(网络超时/断网) → onResult(**null**) — 调用方应**保留**现有地图光团
     *
     *   为什么必须区分:头显 WiFi 到服务器会间歇性超时(实测连续 4 次 5s 超时)。
     *   原实现失败也回调空列表,applyRemoteOrbs 就把已有的别人的光团全清掉了 ——
     *   表现为「test 号下看不见别人公开的光团」,其实是同步失败把它们弄没了。
     *   保留旧数据比显示空场景正确得多:网络恢复后下一次同步会更新。
     */
    fun fetchNearby(
        context: Context,
        x: Float,
        y: Float,
        z: Float,
        radius: Float,
        onResult: (List<Memory>?) -> Unit,
    ) {
        val me = AuthStore.currentUser(context) ?: return
        io.execute {
            val body = JSONObject().apply {
                put("x", x)
                put("y", y)
                put("z", z)
                put("radius", radius)
                // ⚠️ 不再传 excludeUser(2026-12-13 真机实测修复):
                //   旧语义"排除自己"导致换设备/重装后,自己上传的公开光团
                //   两边都查不到(本地没存档 + 云端排除自己)→ 彻底丢失。
                //   现在服务器返回全部公开光团,客户端按 owner 区分归属:
                //     · owner == 自己 → 是"找回的自己的光团"(source 仍标 mine)
                //     · owner != 自己 → 别人的(地图光团)
            }
            val res = request("/api/nearby", body)
            var list: MutableList<Memory>? = null
            if (res != null) {
                online.value = true
                list = mutableListOf()
                val arr: JSONArray = res.optJSONArray("memories") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val owner = o.optString("user")
                    val isMine = owner == me
                    list += Memory(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        time = "",
                        quote = o.optString("quote"),
                        name = o.optString("name"),
                        image = o.optStringOrNullLocal("image"),
                        audio = o.optStringOrNullLocal("audio"),
                        model = o.optStringOrNullLocal("model"),
                        video = o.optStringOrNullLocal("video"),
                        posX = o.optDouble("x", 0.0).toFloat(),
                        posY = o.optDouble("y", 0.0).toFloat(),
                        posZ = o.optDouble("z", 0.0).toFloat(),
                        isPublic = true,
                        createdAt = o.optLong("createdAt", 0L),
                        // ⚠️ source 归属(2026-12-13 修正):
                        //   自己的(含云端找回的)标 mine → 出现在「我的光团」区,可管理
                        //   别人的标 map → 地图光团区,只读
                        source = if (isMine) SOURCE_MINE else SOURCE_MAP,
                        // 主人:服务器 /api/nearby 返回的 user 字段(分享者用户名)。
                        owner = owner,
                        // 空间重建:服务器 hasRoom=true 时,约定用 "<id>.json" 作标记。
                        roomMesh = if (o.optBoolean("hasRoom", false)) "${o.optString("id")}.json" else null,
                    )
                }
            } else {
                online.value = false
                // res == null = 请求失败:list 保持 null,告诉调用方"这次没拉到,
                // 保留现有数据",而不是"云端真的是空的"。
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                onResult(list)
            }
        }
    }

    /** 刷新云端统计(演示时用来证明"数据真的在服务器上") */
    fun refreshStats() {
        io.execute {
            val res = request("/api/stats", null, "GET") ?: return@execute
            cloudOrbCount.value = res.optInt("totalOrbs", 0)
            online.value = true
        }
    }

    /**
     * 启动时探测一次连通性。
     * 失败也不影响 App 使用 —— 只是界面会显示"离线"。
     */
    fun probe() {
        io.execute {
            val res = request("/api/health", null, "GET")
            online.value = res != null
        }
    }

    // -----------------------------------------------------------------------
    // 本地会话存储(只存 token 和用户名,不存密码)
    // -----------------------------------------------------------------------

    private const val PREF = "liuguang_cloud"
    private const val KEY_TOKEN = "token"
    private const val KEY_USER = "user"

    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun saveSession(c: Context, user: String, token: String) {
        sp(c).edit().putString(KEY_USER, user).putString(KEY_TOKEN, token).apply()
    }

    fun token(c: Context): String? = sp(c).getString(KEY_TOKEN, null)

    fun clearSession(c: Context) {
        sp(c).edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
    }

    // -----------------------------------------------------------------------
    // 房间网格(空间重建文件)上传 / 下载
    // -----------------------------------------------------------------------

    /**
     * 上传某个光团的房间网格到云端。
     *
     * 用户需求:「重建完之后是一个文件,可以保存,然后上传云端」
     * 网格 JSON 可能几 MB,所以用更长的超时,后台线程跑。
     *
     * @param onResult 回调(主线程):成功传 null,失败传错误信息
     */
    fun uploadRoomMesh(
        context: Context,
        memoryId: String,
        data: String,
        onResult: (String?) -> Unit,
    ) {
        val tk = token(context) ?: run {
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult("未登录") }
            return
        }
        io.execute {
            val body = JSONObject().apply {
                put("token", tk)
                put("id", memoryId)
                put("data", data)
            }
            val res = requestLong("/api/roommesh/upload", body)
            val err = when {
                res == null -> lastError.value ?: "无法连接云端"
                else -> null
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(err) }
        }
    }

    /**
     * 下载某个光团的房间网格。
     *
     * 别人公开的光团的空间也能打开 —— 登录后即可下载。
     *
     * @param onResult 回调(主线程):成功传网格 JSON 字符串,失败传 null
     */
    fun downloadRoomMesh(
        context: Context,
        memoryId: String,
        onResult: (String?) -> Unit,
    ) {
        io.execute {
            val body = JSONObject().apply {
                // 下载也带上 token(如果有),服务器对公开光团不强求
                token(context)?.let { put("token", it) }
                put("id", memoryId)
            }
            val res = requestLong("/api/roommesh/download", body)
            val data = res?.optString("data", null)?.takeIf { it.isNotEmpty() }
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(data) }
        }
    }

    /**
     * 长超时请求(给房间网格这种大 body 用)。
     *
     * 和 [request] 的区别:超时 30 秒,足够几 MB 的 JSON 走完;
     * 其余逻辑完全一致。
     */
    private fun requestLong(path: String, body: JSONObject): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(BASE + path)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 30_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(body.toString())
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r ->
                    r.readText()
                }
            }.orEmpty()
            if (text.isBlank()) return null
            val obj = JSONObject(text)
            if (code in 200..299) {
                obj
            } else {
                lastError.value = obj.optString("error", "HTTP $code")
                null
            }
        } catch (e: Exception) {
            val detail = "${e.javaClass.simpleName}: ${e.message}"
            lastError.value = detail
            android.util.Log.w("liuguang", "cloud $path failed -> $detail", e)
            if (e is java.io.IOException) online.value = false
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun JSONObject.optStringOrNullLocal(key: String): String? {
        if (isNull(key) || !has(key)) return null
        val v = optString(key, "")
        return if (v.isEmpty()) null else v
    }
}

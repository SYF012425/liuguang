package com.liuguang.space.content

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * 记忆本地存储。
 *
 * 为什么需要:用户反馈"新建的光团重启就没了"。之前 MemoryListState 是纯内存 list,
 * 应用一退出就清空。现在把整个记忆列表用 SharedPreferences + JSON 存下来。
 *
 * 设计取舍:
 * - 用 SharedPreferences 而不是 Room/DataStore:只需要存几十条记录,
 *   引数据库会增加编译依赖和启动开销,不值得。
 * - JSON 手写而不是 kotlinx.serialization:避免加 Gradle 插件,保持构建简单。
 *
 * ⚠️ 关于位置(2026-12-10 起):
 * **必须存世界坐标**。之前注释写着"不存 3D 坐标,位置由创建顺序推算",
 * 结果用户把光团拖到床边、重启后又回到排排站的默认位 —— 位置信息全丢,
 * 而"光团留在真实发生的地方"正是「留光」的核心卖点。
 * 现在存 posX/posY/posZ;旧数据没有这三个字段时读出来是 null,
 * 由 UI 层用默认位置兜底,不会崩。
 *
 * 后续(真机测试后):再加 anchorUuid 字段,
 * 用 WorldTrackingManager 的空间锚点做真正的"真实世界绑定"。
 */
internal object MemoryStore {
    private const val FILE = "liuguang_memories"
    /** 未登录时用的 key(理论上进不了主界面,兜底用) */
    private const val KEY_GUEST = "memories_json_guest"

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * 当前账号对应的存档 key。
     *
     * ⚠️ 为什么 key 必须带用户名(2026-12-10 修复的真实缺陷):
     *   原来所有账号共用同一个 `memories_json`,结果同一台设备上换个账号登录,
     *   **能看到上一个账号的全部光团,包括标着「仅自己」的**。
     *   实测:cs 建了 6 个光团(其中 4 个私密),换成 xiaoming 登录后,
     *   6 个全部照常出现 —— 隐私设计完全失效。
     *
     *   光团是隐私,这是「留光」存在的理由。
     *   所以存档必须按账号隔离:每个用户名一个独立的 key。
     *
     * 用户名里理论上可能含有 SharedPreferences 不喜欢被当 key 前缀的字符,
     * 这里统一做一次转义,避免极端用户名把存档写坏。
     */
    private fun keyFor(c: Context): String {
        val user = AuthStore.currentUser(c)
        if (user.isNullOrEmpty()) return KEY_GUEST
        // ⚠️ 用 SHA-256 摘要做 key(2026-12-13 修复 A4 跨账号隐私泄露)。
        //
        //   旧实现:`user.replace(Regex("[^A-Za-z0-9_\\-\\u4e00-\\u9fa5]"), "_")`
        //   是**有损映射**,不是无碰撞哈希:
        //     "a b" / "a@b" / "a.b" / "a_b" 全部坍缩成 `memories_json_a_b`。
        //   四个不同用户名落到同一个存档 key,后登录者读到前者的私密光团 ——
        //   这等于把注释里宣称"已修复的串号"重新引入。
        //
        //   SHA-256 是无碰撞(密码学意义上)的,任何两个不同用户名
        //   摘要不同的概率可以忽略。key 只取前 16 字节(32 个 hex 字符),
        //   长度可控,且共享出去也不泄露原始用户名。
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(user.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "memories_json_" + hex.take(32)
    }

    /** 读取已保存的记忆列表;没有数据时返回空列表(不返回演示数据) */
    fun load(c: Context): List<Memory> {
        val raw = sp(c).getString(keyFor(c), null) ?: return emptyList()
        // 当前账号:用于给「主人字段为空」的旧存档补齐归属。
        //
        // ⚠️ 为什么在这里补、而不是在 Memory.ownerName() 里兜底(2026-12-13 修复):
        //   存档 key 本身已经按账号隔离(见 keyFor 的 SHA-256 说明),
        //   所以「读这份存档的人」就是「这份存档的主人」—— 在这里补是**有事实依据**的。
        //   而 ownerName() 里兜底是**错的**:那个函数不知道数据来自谁的存档,
        //   换账号时会把别人的光团认成新账号的。
        //   职责分开:存档层负责把归属补全并落盘,判断层只看 owner 字段。
        val currentUser = AuthStore.currentUser(c) ?: ""
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        Memory(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            time = o.optString("time"),
                            quote = o.optString("quote"),
                            name = o.optString("name"),
                            image = o.optStringOrNull("image"),
                            audio = o.optStringOrNull("audio"),
                            model = o.optStringOrNull("model"),
                            video = o.optStringOrNull("video"),
                            // 位置:旧存档没有这三个字段 -> null(由 UI 层兜底)
                            posX = o.optFloatOrNull("posX"),
                            posY = o.optFloatOrNull("posY"),
                            posZ = o.optFloatOrNull("posZ"),
                            // 可见性:旧存档没有这个字段 -> 默认 false(私密,隐私优先)
                            isPublic = o.optBoolean("isPublic", false),
                            // 创建时间戳:旧存档没有 -> 0,展示时退回 time 字符串
                            createdAt = o.optLong("createdAt", 0L),
                            // 来源:旧存档没有 -> 我的光团
                            source = o.optString("source", SOURCE_MINE),
                            // 主人:旧存档没有 -> **用当前账号补齐**(见下方说明)
                            owner = o.optString("owner", "").ifEmpty { currentUser },
                            // 空间重建文件:旧存档没有 -> null
                            roomMesh = o.optStringOrNull("roomMesh"),
                        )
                    )
                }
            }
        }.getOrElse {
            android.util.Log.e("liuguang", "MemoryStore.load failed: ${it.message}")
            emptyList()
        }
    }

    /** 保存整个列表(简单起见全量覆盖,数据量很小) */
    fun save(c: Context, memories: List<Memory>) {
        runCatching {
            val arr = JSONArray()
            memories.forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("title", m.title)
                        put("time", m.time)
                        put("quote", m.quote)
                        put("name", m.name)
                        put("image", m.image ?: JSONObject.NULL)
                        put("audio", m.audio ?: JSONObject.NULL)
                        put("model", m.model ?: JSONObject.NULL)
                        put("video", m.video ?: JSONObject.NULL)
                        // 位置:没有就写 null,读到时会变成 null
                        put("posX", m.posX ?: JSONObject.NULL)
                        put("posY", m.posY ?: JSONObject.NULL)
                        put("posZ", m.posZ ?: JSONObject.NULL)
                        // 公开 / 私密
                        put("isPublic", m.isPublic)
                        // 创建时间戳(展示时用 formatMemoryTime 格式化)
                        put("createdAt", m.createdAt)
                        // 来源:我的 / 地图
                        put("source", m.source)
                        // 主人(用户名):谁的记忆
                        put("owner", m.owner)
                        // 空间重建文件(可能为 null)
                        put("roomMesh", m.roomMesh ?: JSONObject.NULL)
                    }
                )
            }
            sp(c).edit().putString(keyFor(c), arr.toString()).apply()
        }.onFailure {
            android.util.Log.e("liuguang", "MemoryStore.save failed: ${it.message}")
        }
    }

    /** 清空**当前账号**的存档(用于调试或"重置"功能) */
    fun clear(c: Context) {
        sp(c).edit().remove(keyFor(c)).apply()
    }

    /**
     * 一次性数据迁移:把旧版共用的 `memories_json` 迁给当前账号。
     *
     * 旧版本只有一个全局 key,升级后如果直接按用户名读,老用户会以为"光团全丢了"。
     * 所以登录状态下如果新 key 不存在、而旧 key 存在,就把旧数据搬过来。
     *
     * 只在**从未迁移过**且**已登录**时执行一次;迁移完删掉旧 key,
     * 避免下一个账号登录时又被搬一次(那就又串号了)。
     */
    fun migrateLegacyIfNeeded(c: Context) {
        val user = AuthStore.currentUser(c)
        if (user.isNullOrEmpty()) return
        val p = sp(c)
        val legacyKey = "memories_json"
        val legacy = p.getString(legacyKey, null) ?: return
        val target = keyFor(c)
        if (target == legacyKey) return
        // 新 key 已经有数据:不动,只清理旧 key
        if (p.getString(target, null) == null) {
            p.edit().putString(target, legacy).apply()
            android.util.Log.i("liuguang", "migrated legacy memories -> $target")
        }
        p.edit().remove(legacyKey).apply()
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (isNull(key)) return null
        val v = optString(key, "")
        return if (v.isEmpty()) null else v
    }

    /** 读取可空 Float:缺失或 JSON null 都返回 null */
    private fun JSONObject.optFloatOrNull(key: String): Float? {
        if (isNull(key) || !has(key)) return null
        val d = optDouble(key, Double.NaN)
        return if (d.isNaN()) null else d.toFloat()
    }
}

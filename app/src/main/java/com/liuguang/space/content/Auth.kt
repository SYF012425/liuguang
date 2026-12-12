package com.liuguang.space.content

import android.content.Context
import androidx.compose.runtime.mutableStateOf

/**
 * 账号与登录状态。
 *
 * 为什么要登录:光团是**个人隐私**——有些想给别人看,有些只想自己看见。
 * 没有账号就无法区分"谁的光团",也就无法做可见性控制。
 *
 * 当前实现是**纯本地**(SharedPreferences),没有服务器:
 * - 适合原型演示,断网也能用;
 * - 接口按"以后要接服务器"的形状设计:注册/登录/登出三个入口,
 *   将来把内部实现换成网络请求即可,调用方不用改。
 *
 * 内置演示账号:**cs / 123456**(首次启动自动创建,见 [seedBuiltinIfNeeded])
 * 演示时可直接登录,不用现场注册。
 *
 * 安全说明:密码只做简单哈希后存本地。这是原型级别,不是生产级安全。
 * 真要做服务端时,密码绝不能以任何形式留在客户端,内置账号也必须删除。
 */
internal object AuthStore {
    private const val FILE = "liuguang_auth"
    private const val KEY_USERS = "users"            // 格式:name\u0001hash\u0002name\u0001hash
    private const val KEY_CURRENT = "current_user"
    private const val KEY_SEEDED = "builtin_seeded"

    /**
     * 内置演示账号。
     *
     * 为什么要有:比赛演示时现场注册容易出岔子(输入法、时间紧张),
     * 预置一个可直接登录的账号更稳。
     *
     * ⚠️ 现在是 **internal** 而不是 private:HomeStage 里登录失败时
     *    要判断"是不是内置演示账号",若是则自动向云端注册一次,
     *    避免现场因为"云端还没这个号"而登不进去。
     *
     * ⚠️ 这是演示用的弱口令。正式发布前必须删掉自动注册逻辑。
     */
    internal const val BUILTIN_USER = "cs"
    internal const val BUILTIN_PASS = "123456"

    /**
     * 第二个内置账号。
     *
     * 为什么需要:要验证「A 设为公开的光团,B 能不能看见」——
     * 这必须用两个不同账号对比。原来只有一个 cs,切号要先退出、再手打密码,
     * 现场测起来很麻烦。
     *
     * 现在登录页有两个「点击填入」入口,一键切换,不用手打。
     *
     * 用途(和 cs 配对):
     *   cs   建的公开光团 → 用 test 登录后应该看得见
     *   cs   建的私密光团 → 用 test 登录后一定看不见
     */
    internal const val BUILTIN_USER_2 = "test"
    internal const val BUILTIN_PASS_2 = "123456"

    /** 内置账号列表(user to password),供登录页渲染「点击填入」按钮 */
    internal val builtinAccounts: List<Pair<String, String>> = listOf(
        BUILTIN_USER to BUILTIN_PASS,
        BUILTIN_USER_2 to BUILTIN_PASS_2,
    )

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * 确保内置账号存在(幂等)。
     *
     * 只在第一次调用时写入,之后即使内置账号被清空也不重复写 ——
     * 否则用户"删掉/改密码"的意图会被覆盖。
     */
    fun seedBuiltinIfNeeded(c: Context) {
        val p = sp(c)
        if (p.getBoolean(KEY_SEEDED, false)) return
        val users = loadUsers(c).toMutableMap()
        var changed = false
        builtinAccounts.forEach { (name, pass) ->
            if (!users.containsKey(name)) {
                users[name] = hash(pass)
                changed = true
            }
        }
        if (changed) {
            saveUsers(c, users)
            android.util.Log.i(
                "liuguang",
                "builtin accounts seeded: ${builtinAccounts.joinToString { it.first }}",
            )
        }
        p.edit().putBoolean(KEY_SEEDED, true).apply()
    }

    /** 当前登录用户名;null = 未登录 */
    fun currentUser(c: Context): String? = sp(c).getString(KEY_CURRENT, null)

    fun isLoggedIn(c: Context): Boolean = !currentUser(c).isNullOrEmpty()

    /** 用户名是否已存在 */
    fun userExists(c: Context, name: String): Boolean {
        return loadUsers(c).containsKey(name)
    }

    /**
     * 注册:成功返回 null,失败返回错误提示。
     * 用户名 2-16 字符,密码至少 4 位。
     */
    fun register(c: Context, name: String, password: String): String? {
        val n = name.trim()
        if (n.length < 2) return "用户名至少 2 个字符"
        if (n.length > 16) return "用户名最多 16 个字符"
        if (password.length < 4) return "密码至少 4 位"
        val users = loadUsers(c).toMutableMap()
        if (users.containsKey(n)) return "这个用户名已经被注册了"
        users[n] = hash(password)
        saveUsers(c, users)
        // 注册成功后直接登录
        sp(c).edit().putString(KEY_CURRENT, n).apply()
        return null
    }

    /** 登录:成功返回 null,失败返回错误提示 */
    fun login(c: Context, name: String, password: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "请输入用户名"
        if (password.isEmpty()) return "请输入密码"
        val users = loadUsers(c)
        val stored = users[n] ?: return "用户名或密码不正确"
        if (stored != hash(password)) return "用户名或密码不正确"
        sp(c).edit().putString(KEY_CURRENT, n).apply()
        return null
    }

    fun logout(c: Context) {
        sp(c).edit().remove(KEY_CURRENT).apply()
    }

    /**
     * 记录"谁登录了"。
     *
     * ⚠️ 只写用户名,不写密码、不写哈希。
     *    账号和密码的校验已经全部移到云端(见 CloudApi.login),
     *    本地这份只是一个缓存,用来:
     *      1. 决定存档按哪个用户名分目录;
     *      2. 启动时直接显示"已登录"。
     *    改掉本地这个文件,只能让 App 以为"切换了账号",
     *    但存档是按用户名隔离的,拿不到别人的光团;
     *    上传/删除也带不上有效 token,云端会拒绝。
     */
    fun saveUserLocally(c: Context, name: String) {
        sp(c).edit().putString(KEY_CURRENT, name).apply()
    }

    // ---- 内部 ----

    private fun loadUsers(c: Context): Map<String, String> {
        val raw = sp(c).getString(KEY_USERS, "") ?: return emptyMap()
        if (raw.isEmpty()) return emptyMap()
        return raw.split("\u0002").mapNotNull { rec ->
            val parts = rec.split("\u0001")
            if (parts.size == 2 && parts[0].isNotEmpty()) parts[0] to parts[1] else null
        }.toMap()
    }

    private fun saveUsers(c: Context, users: Map<String, String>) {
        val raw = users.entries.joinToString("\u0002") { it.key + "\u0001" + it.value }
        sp(c).edit().putString(KEY_USERS, raw).apply()
    }

    /**
     * 原型级密码哈希。
     * 用 Java 内置的 SHA-256 + 固定盐,足够避免明文存储。
     * ⚠️ 接服务器后客户端不应保存任何密码派生值。
     */
    private fun hash(pw: String): String {
        val salted = "liuguang\$" + pw
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(salted.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/** 驱动登录/注册界面重组的全局状态 */
internal object AuthState {
    /**
     * 认证窗口当前显示哪一页:true=注册,false=登录。
     * 两页共用同一个 auth_window,切换只改这个值,不开关窗口(避免卡顿)。
     */
    val showRegister = mutableStateOf(false)
    /** 登录窗口是否**正在显示**(控制 Stage 是否让出输入) */
    val showLogin = mutableStateOf(false)
    /** 当前登录用户(null = 未登录) */
    val currentUser = mutableStateOf<String?>(null)
    /** 登录/注册表单的错误提示 */
    val error = mutableStateOf<String?>(null)
    /**
     * 是否正在等待云端返回。
     *
     * 网络是异步的:点了「进入空间」不会立刻知道密码对不对,
     * 中间这段时间如果没有任何反馈,用户会以为按钮坏了、反复点。
     */
    val pending = mutableStateOf(false)

    /** 切换认证窗口里显示的页面 */
    fun showSession(page: String) {
        showRegister.value = page == "register"
    }
}

/** 由 Activity 注入的"改用户"回调,避免各界面各自持有 Context */
internal object AuthControl {
    var login: ((String, String) -> String?)? = null
    var register: ((String, String) -> String?)? = null
    var logout: (() -> Unit)? = null
    /**
     * 关闭认证窗口(调试用)。
     *
     * 真实路径是用户点标题栏 ✕,由 AuthWindowContent 的 isOnstage 监听收尾;
     * 这条回调只是让模拟器能触发同一条路径(射线点不到窗口内控件)。
     */
    var closeWindow: (() -> Unit)? = null
    /**
     * 最小化认证窗口(调试用)。
     *
     * 和 [closeWindow] 的区别:
     *   closeWindow   → 窗口**销毁**,走 onDispose
     *   这个          → 窗口**离场**,走 isOnstage 监听
     * 两条路都要回退到确认页,但触发机制完全不同,必须分别验证。
     */
    var minimizeWindow: (() -> Unit)? = null
}

/**
 * 界面之间的跳转意图(由 HomeStage 注入实际实现)。
 * 用回调而不是直接调 navigator,是因为窗口开关的决策逻辑集中在 HomeStage 里。
 */
internal object AuthEvents {
    /** 点"注册"小字(需关登录窗口、开注册窗口) */
    var onOpenRegister: (() -> Unit)? = null
    /** 点"去登录"小字(需关注册窗口、开登录窗口) */
    var onOpenLogin: (() -> Unit)? = null
    /** 设置里点「我的」(需关设置窗口、开我的窗口) */
    var onOpenProfile: (() -> Unit)? = null
}

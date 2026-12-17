#!/usr/bin/env python3
"""
留光 · 公开光团同步服务

════════════════════════════════════════════════════════════════
设计原则(重要,改代码前先读)
════════════════════════════════════════════════════════════════

1. **只存公开光团**
   私密光团永远留在手机本地。用户原话:
   "光团可以算作每个人的隐私,有能给别人看的,也有不想被别人看见的隐私"
   所以这里连私密数据的字段都不设计 —— 从架构上就不可能泄露。

2. **零第三方依赖**
   服务器是 2 核 1.7G 的入门配置,只装了 python3 标准库。
   不用 Flask/FastAPI:那些要 pip 装、要常驻内存、要处理依赖冲突。
   http.server + sqlite3 足够撑比赛场景,且永远不会因为升级而挂掉。

3. **明文 HTTP 是刻意的妥协**
   境内服务器用域名必须 ICP 备案,dpdns.org 不是我们的域名,备不了。
   所以走 http://IP:8080。
   这不是"没做好",是比赛周期内的明确取舍,写在代码里免得后来人困惑。

4. **坐标是"相对的",不是绝对的**
   PICO 的空间坐标以每个用户的房间原点为基准。
   A 在自家记录的 (0, 1.4, -1.8),对 B 没有意义。
   所以服务端只存坐标原样,由客户端用 **距离阈值** 判断"是否在附近",
   而不是把坐标当成世界地图。

════════════════════════════════════════════════════════════════
接口
════════════════════════════════════════════════════════════════

GET  /api/health                 健康检查
POST /api/nearby                 拉取附近的公开光团
                                 入参 {"x":0,"y":1.4,"z":-1.8,"radius":5,"excludeUser":"cs"}
POST /api/share                  上传一个公开光团
                                 入参 {"user":"cs","title":"...","...":...}
POST /api/unshare                下线一个光团  {"user":"cs","id":"u12345"}
GET  /api/stats                  统计(演示用,给评委看"真的有人上传")

════════════════════════════════════════════════════════════════
安全边界(比赛级,不是生产级)
════════════════════════════════════════════════════════════════

- 没有任何鉴权。任何人都能 POST。
  这是**故意**的:比赛只有你和评委用,加认证只会拖慢联调。
  上线到公网长期运行前必须加重放保护和鉴权 —— 见 README 的"后续"。
- 输入长度全部截断,防止一条巨长的 title 撑爆数据库。
- 单条光团大小上限 64KB,整体数据库定期清理超过 30 天的记录。
"""

import hashlib
import json
import os
import re
import secrets
import sqlite3
import sys
import threading
import time
import traceback
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# ---------------------------------------------------------------------------
# 配置
# ---------------------------------------------------------------------------

PORT = int(os.environ.get("LIUGUANG_PORT", "8080"))
DB_PATH = os.environ.get("LIUGUANG_DB", "/opt/liuguang/data/liuguang.db")

# 单条光团 JSON 最大字节数。手机端一个光团的所有字段加起来远小于这个。
MAX_BODY = 64 * 1024

# 字段长度上限(字符)
LIMITS = {
    "user": 32,
    "id": 40,
    "title": 200,
    "quote": 2000,
    "name": 200,
    "image": 500,
    "audio": 500,
    "model": 500,
    "video": 500,
}

# 附近查询的半径上限(米)。防止有人传 radius=99999 把整个库拉走。
MAX_RADIUS = 50.0

# 记录保留天数
RETENTION_DAYS = 30

# ---------------------------------------------------------------------------
# 数据库
# ---------------------------------------------------------------------------

_db_lock = threading.Lock()


def db_connect():
    conn = sqlite3.connect(DB_PATH, timeout=10)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL")
    conn.execute("PRAGMA synchronous=NORMAL")
    return conn


def db_init():
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    with db_connect() as conn:
        conn.executescript(
            """
            -- 账号表:账号必须在这里,才说明"账号在云端"
            CREATE TABLE IF NOT EXISTS users (
                name       TEXT PRIMARY KEY,
                pw_hash    TEXT NOT NULL,
                salt       TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                last_login INTEGER
            );

            -- 令牌表:登录成功后发一个 token,后续操作带上它
            -- ⚠️ 比赛级做法:token 明文存、永不过期。
            --    正式产品必须用过期时间 + 刷新机制,见 README 的"后续"。
            CREATE TABLE IF NOT EXISTS tokens (
                token      TEXT PRIMARY KEY,
                user       TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_tokens_user ON tokens(user);

            CREATE TABLE IF NOT EXISTS memories (
                uid        INTEGER PRIMARY KEY AUTOINCREMENT,
                user       TEXT NOT NULL,
                id         TEXT NOT NULL,
                title      TEXT NOT NULL DEFAULT '',
                quote      TEXT NOT NULL DEFAULT '',
                name       TEXT NOT NULL DEFAULT '',
                image      TEXT,
                audio      TEXT,
                model      TEXT,
                video      TEXT,
                x          REAL NOT NULL DEFAULT 0,
                y          REAL NOT NULL DEFAULT 0,
                z          REAL NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL DEFAULT 0,
                shared_at  INTEGER NOT NULL,
                deleted    INTEGER NOT NULL DEFAULT 0,
                UNIQUE(user, id)
            );
            CREATE INDEX IF NOT EXISTS idx_memories_shared_at
                ON memories(shared_at);
            CREATE INDEX IF NOT EXISTS idx_memories_user
                ON memories(user);
            """
        )
        # 老库兼容:memories 表可能没有 deleted 列
        cols = {r[1] for r in conn.execute("PRAGMA table_info(memories)").fetchall()}
        if "deleted" not in cols:
            conn.execute(
                "ALTER TABLE memories ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0"
            )
            log("migrated: added deleted column")
    log(f"db ready at {DB_PATH}")


# ---------------------------------------------------------------------------
# 工具
# ---------------------------------------------------------------------------


def log(msg):
    print(f"[{time.strftime('%Y-%m-%d %H:%M:%S')}] {msg}", flush=True)


def clean_str(value, limit):
    """把任意输入变成安全的、限长的字符串。"""
    if value is None:
        return ""
    if not isinstance(value, str):
        value = str(value)
    # 去掉控制字符(会破坏 JSON 和终端显示)
    value = re.sub(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", "", value)
    return value[:limit]


def clean_float(value, default=0.0):
    try:
        f = float(value)
    except (TypeError, ValueError):
        return default
    if f != f or f in (float("inf"), float("-inf")):  # NaN / Inf
        return default
    return f


class ApiError(Exception):
    def __init__(self, status, message):
        self.status = status
        self.message = message
        super().__init__(message)


# ---------------------------------------------------------------------------
# 账号 / 认证
# ---------------------------------------------------------------------------

# 密码哈希迭代次数。手机端登录是一次性操作,20 万次 PBKDF2 约 100ms,
# 对用户体验无感,但把破解成本抬高了几个数量级。
PBKDF2_ITER = 200_000


def hash_password(password: str, salt_hex: str) -> str:
    dk = hashlib.pbkdf2_hmac(
        "sha256",
        password.encode("utf-8"),
        bytes.fromhex(salt_hex),
        PBKDF2_ITER,
    )
    return dk.hex()


def new_token() -> str:
    return secrets.token_hex(24)


def require_user(body):
    """
    从请求里取出 token 并校验,返回用户名。

    ⚠️ 为什么用 token 而不是每次带账号密码:
       密码每次明文传输,一旦日志泄露就全完了;
       token 泄露只影响这一个会话,能单点吊销。
    """
    token = clean_str(body.get("token"), 100).strip()
    if not token:
        raise ApiError(401, "缺少 token,请先登录")
    with db_connect() as conn:
        row = conn.execute(
            "SELECT user FROM tokens WHERE token=?", (token,)
        ).fetchone()
    if row is None:
        raise ApiError(401, "token 无效,请重新登录")
    return row["user"]


def handle_register(body):
    """
    注册。账号真正写进云端 users 表 —— 这一点是"云端验证"的关键:
    换一台设备、重装 App 都能用同一个账号登录。
    """
    name = clean_str(body.get("name"), LIMITS["user"]).strip()
    password = body.get("password") or ""
    if len(name) < 2:
        raise ApiError(400, "用户名至少 2 个字符")
    if len(str(password)) < 4:
        raise ApiError(400, "密码至少 4 位")

    salt = secrets.token_hex(16)
    pw_hash = hash_password(str(password), salt)
    now = int(time.time())
    with _db_lock, db_connect() as conn:
        exists = conn.execute(
            "SELECT 1 FROM users WHERE name=?", (name,)
        ).fetchone()
        if exists:
            raise ApiError(409, "这个用户名已经被注册了")
        conn.execute(
            "INSERT INTO users(name,pw_hash,salt,created_at,last_login) "
            "VALUES(?,?,?,?,?)",
            (name, pw_hash, salt, now, now),
        )
        token = new_token()
        conn.execute(
            "INSERT INTO tokens(token,user,created_at) VALUES(?,?,?)",
            (token, name, now),
        )
    log(f"register user={name}")
    return {"ok": True, "user": name, "token": token}


def handle_login(body):
    """
    登录。校验发生在**云端** —— 本地没有任何密码副本,
    所以"改本地文件绕过密码"这条路走不通。
    """
    name = clean_str(body.get("name"), LIMITS["user"]).strip()
    password = body.get("password") or ""
    with _db_lock, db_connect() as conn:
        row = conn.execute(
            "SELECT name,pw_hash,salt FROM users WHERE name=?", (name,)
        ).fetchone()
        if row is None:
            raise ApiError(401, "用户名或密码不正确")
        expect = hash_password(str(password), row["salt"])
        # 定长比较,避免时序侧信道
        if not secrets.compare_digest(expect, row["pw_hash"]):
            raise ApiError(401, "用户名或密码不正确")
        token = new_token()
        now = int(time.time())
        conn.execute(
            "INSERT INTO tokens(token,user,created_at) VALUES(?,?,?)",
            (token, row["name"], now),
        )
        conn.execute(
            "UPDATE users SET last_login=? WHERE name=?", (now, row["name"])
        )
    log(f"login user={name}")
    return {"ok": True, "user": row["name"], "token": token}


def handle_logout(body):
    token = clean_str(body.get("token"), 100).strip()
    with _db_lock, db_connect() as conn:
        cur = conn.execute("DELETE FROM tokens WHERE token=?", (token,))
    return {"ok": True, "revoked": cur.rowcount}


def handle_whoami(body):
    user = require_user(body)
    return {"ok": True, "user": user}


# ---------------------------------------------------------------------------
# 业务逻辑
# ---------------------------------------------------------------------------


def handle_health(_body):
    with db_connect() as conn:
        total = conn.execute("SELECT COUNT(*) FROM memories").fetchone()[0]
    return {"ok": True, "service": "liuguang-public-orbits", "total": total}


def handle_share(body):
    """
    上传/更新一个公开光团。**必须带 token**。
    用户名从 token 推导,不接受客户端自己报 —— 否则任何人都能冒充别人发内容。
    """
    user = require_user(body)
    mem_id = clean_str(body.get("id"), LIMITS["id"]).strip()
    if not mem_id:
        raise ApiError(400, "缺少 id")

    row = (
        user,
        mem_id,
        clean_str(body.get("title"), LIMITS["title"]),
        clean_str(body.get("quote"), LIMITS["quote"]),
        clean_str(body.get("name"), LIMITS["name"]),
        clean_str(body.get("image"), LIMITS["image"]) or None,
        clean_str(body.get("audio"), LIMITS["audio"]) or None,
        clean_str(body.get("model"), LIMITS["model"]) or None,
        clean_str(body.get("video"), LIMITS["video"]) or None,
        clean_float(body.get("x")),
        clean_float(body.get("y")),
        clean_float(body.get("z")),
        int(clean_float(body.get("createdAt"), 0)),
        int(time.time()),
    )

    with _db_lock, db_connect() as conn:
        conn.execute(
            """
            INSERT INTO memories
                (user,id,title,quote,name,image,audio,model,video,x,y,z,created_at,shared_at,deleted)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)
            ON CONFLICT(user,id) DO UPDATE SET
                title=excluded.title, quote=excluded.quote, name=excluded.name,
                image=excluded.image, audio=excluded.audio, model=excluded.model,
                video=excluded.video, x=excluded.x, y=excluded.y, z=excluded.z,
                created_at=excluded.created_at, shared_at=excluded.shared_at,
                deleted=0
            """,
            row,
        )
    log(f"share user={user} id={mem_id} title={row[2][:20]!r}")
    return {"ok": True, "id": mem_id, "user": user}


def handle_unshare(body):
    """
    下线一个光团。

    ⚠️ 用**软删除**(deleted=1)而不是 DELETE:
       1. 可以留审计痕迹,知道"谁在什么时候删了什么";
       2. 万一客户端误删能恢复;
       3. 真正验证"云端删掉了"看的是 nearby 不再返回它 ——
          软删除和硬删除对客户端来说完全一样。
    """
    user = require_user(body)
    mem_id = clean_str(body.get("id"), LIMITS["id"]).strip()
    if not mem_id:
        raise ApiError(400, "缺少 id")
    with _db_lock, db_connect() as conn:
        cur = conn.execute(
            "UPDATE memories SET deleted=1, shared_at=? "
            "WHERE user=? AND id=? AND deleted=0",
            (int(time.time()), user, mem_id),
        )
        deleted = cur.rowcount
    log(f"unshare user={user} id={mem_id} affected={deleted}")
    return {"ok": True, "deleted": deleted}


def handle_nearby(body):
    """
    拉取附近的公开光团。**不需要 token** —— 路过的任何人都能看,
    这正是"公开光团"的定义。

    ⚠️ 坐标语义(改这里前务必理解):
       PICO 的空间坐标以**每个用户自己的房间原点**为基准,
       A 记在 (0,1.4,-1.8) 的位置对 B 来说不是一个"世界坐标"。

       所以这里是"同房间内相对位置相近"的近似,
       而不是真实的 GPS / 空间锚点地图。
       真要做跨用户空间锚点,需要接入 PICO 的 Spatial Anchor —— 赛后的事。
    """
    x = clean_float(body.get("x"))
    y = clean_float(body.get("y"))
    z = clean_float(body.get("z"))
    radius = clean_float(body.get("radius"), 5.0)
    radius = max(0.5, min(radius, MAX_RADIUS))
    exclude_user = clean_str(body.get("excludeUser"), LIMITS["user"]).strip()

    r2 = radius * radius
    with db_connect() as conn:
        # ⚠️ excludeUser 语义修正(2026-12-13 真机实测):
        #   传了用户名 → 排除该用户(旧语义:只看别人的)
        #   传空字符串 → **不排除任何人**,包括自己的公开光团也返回。
        #
        #   为什么改:真机实测发现「自己上传的公开光团,自己看不见」——
        #   换设备/重装后本地存档没了,而 nearby 又排除自己,
        #   这颗光团就两处都不存在,彻底"丢失"。
        #   客户端现在用 owner 字段自己区分"我的/别人的",
        #   服务器只负责把公开数据都给出去。
        if exclude_user:
            rows = conn.execute(
                """
                SELECT user,id,title,quote,name,image,audio,model,video,
                       x,y,z,created_at,shared_at,
                       ((x-?)*(x-?)) + ((y-?)*(y-?)) + ((z-?)*(z-?)) AS d2
                FROM memories
                WHERE deleted=0 AND user != ?
                ORDER BY d2 ASC
                LIMIT 500
                """,
                (x, x, y, y, z, z, exclude_user),
            ).fetchall()
        else:
            rows = conn.execute(
                """
                SELECT user,id,title,quote,name,image,audio,model,video,
                       x,y,z,created_at,shared_at,
                       ((x-?)*(x-?)) + ((y-?)*(y-?)) + ((z-?)*(z-?)) AS d2
                FROM memories
                WHERE deleted=0
                ORDER BY d2 ASC
                LIMIT 500
                """,
                (x, x, y, y, z, z),
            ).fetchall()

    result = []
    # 一次性查出哪些光团绑定了房间网格,避免循环里查库
    room_ids = set()
    with db_connect() as conn:
        for row in conn.execute("SELECT DISTINCT id FROM roommesh").fetchall():
            room_ids.add(row["id"])
    for r in rows:
        if r["d2"] > r2:
            continue
        result.append(
            {
                "user": r["user"],
                "id": r["id"],
                "title": r["title"],
                "quote": r["quote"],
                "name": r["name"],
                "image": r["image"],
                "audio": r["audio"],
                "model": r["model"],
                "video": r["video"],
                "x": r["x"],
                "y": r["y"],
                "z": r["z"],
                "createdAt": r["created_at"],
                "sharedAt": r["shared_at"],
                "source": "map",
                # 是否属于请求者本人(客户端用它把"找回的自己的光团"
                # 归入"我的",而不是"地图光团")
                "mine": bool(exclude_user) and r["user"] == exclude_user,
                # 这个光团是否绑定了房间网格(客户端据此显示「进入空间」)
                "hasRoom": r["id"] in room_ids,
            }
        )
        if len(result) >= 100:
            break

    return {"ok": True, "count": len(result), "memories": result, "radius": radius}


def handle_stats(_body):
    with db_connect() as conn:
        total = conn.execute(
            "SELECT COUNT(*) FROM memories WHERE deleted=0"
        ).fetchone()[0]
        users = conn.execute(
            "SELECT COUNT(DISTINCT user) FROM memories WHERE deleted=0"
        ).fetchone()[0]
        accounts = conn.execute("SELECT COUNT(*) FROM users").fetchone()[0]
        latest = conn.execute(
            "SELECT MAX(shared_at) FROM memories WHERE deleted=0"
        ).fetchone()[0]
    return {
        "ok": True,
        "totalOrbs": total,
        "contributors": users,
        "accounts": accounts,
        "lastSharedAt": latest,
    }


def handle_debug_dump(body):
    """
    调试用:把云端数据库的原始内容吐出来。

    ⚠️ 这个接口是**故意**留的,用途是向评委/自己证明
       "数据真的在云端,不是本地缓存"。
       正式上线前必须删掉(见 README 的"后续")。
    """
    user = require_user(body)
    with db_connect() as conn:
        rows = conn.execute(
            "SELECT user,id,title,name,deleted,shared_at FROM memories "
            "WHERE user=? ORDER BY shared_at DESC LIMIT 50",
            (user,),
        ).fetchall()
        total_all = conn.execute(
            "SELECT COUNT(*) FROM memories"
        ).fetchone()[0]
    return {
        "ok": True,
        "you": user,
        "yourOrbsInCloud": [dict(r) for r in rows],
        "allRowsInCloudTable": total_all,
    }


def cleanup_old():
    cutoff = int(time.time()) - RETENTION_DAYS * 86400
    with _db_lock, db_connect() as conn:
        cur = conn.execute("DELETE FROM memories WHERE shared_at < ?", (cutoff,))
        n = cur.rowcount
    if n:
        log(f"cleanup removed {n} old records")


# ---------------------------------------------------------------------------
# HTTP 层
# ---------------------------------------------------------------------------

ROUTES = {
    "/api/health": handle_health,
    "/api/register": handle_register,
    "/api/login": handle_login,
    "/api/logout": handle_logout,
    "/api/whoami": handle_whoami,
    "/api/share": handle_share,
    "/api/unshare": handle_unshare,
    "/api/nearby": handle_nearby,
    "/api/stats": handle_stats,
    "/api/debug/dump": handle_debug_dump,
}


# 下载页与安装包所在的静态目录(与服务器脚本同级)。
STATIC_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "static")

# 静态文件扩展名 -> Content-Type。只允许这些类型,避免意外暴露其它文件。
STATIC_TYPES = {
    ".html": "text/html; charset=utf-8",
    ".apk": "application/vnd.android.package-archive",
    ".png": "image/png",
    ".jpg": "image/jpeg",
    ".jpeg": "image/jpeg",
    ".txt": "text/plain; charset=utf-8",
}


def resolve_static(path):
    """把 URL 映射为 STATIC_DIR 下的安全文件路径;非法或不存在返回 None。

    支持:
      GET /                            -> static/index.html
      GET /index.html                  -> static/index.html
      GET /download/<文件名>            -> static/<文件名>
    文件名不允许带目录或 ..,防止目录穿越。
    """
    if path in ("/", "/index.html"):
        rel = "index.html"
    elif path.startswith("/download/"):
        rel = path[len("/download/"):]
    else:
        return None
    rel = rel.replace("\\", "/")
    if not rel or "/" in rel or rel in (".", "..") or ".." in rel:
        return None
    root = os.path.normpath(STATIC_DIR)
    full = os.path.normpath(os.path.join(root, rel))
    if not full.startswith(root + os.sep) or not os.path.isfile(full):
        return None
    return full


class Handler(BaseHTTPRequestHandler):
    server_version = "LiuguangSync/1.0"

    def log_message(self, fmt, *args):
        # 覆盖默认实现,避免刷屏;只记录我们关心的
        pass

    def _send(self, status, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        # 比赛内测:允许任意来源,方便用浏览器/curl 直接调试
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.end_headers()
        self.wfile.write(body)

    def _read_body(self):
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            raise ApiError(400, "Content-Length 非法")
        if length > MAX_BODY:
            raise ApiError(413, f"请求体超过 {MAX_BODY} 字节")
        if length <= 0:
            return {}
        raw = self.rfile.read(length)
        try:
            data = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            raise ApiError(400, "请求体不是合法 JSON")
        if not isinstance(data, dict):
            raise ApiError(400, "请求体必须是 JSON 对象")
        return data

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET,POST,OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.end_headers()

    def do_GET(self):
        path = self.path.split("?")[0].rstrip("/") or "/"
        if path in ("/", "/index.html") or path.startswith("/download/"):
            self._serve_static(path)
            return
        fn = ROUTES.get(path)
        if fn is None:
            self._send(404, {"ok": False, "error": "not found"})
            return
        try:
            self._send(200, fn({}))
        except ApiError as e:
            self._send(e.status, {"ok": False, "error": e.message})
        except Exception:
            traceback.print_exc()
            self._send(500, {"ok": False, "error": "internal error"})

    def do_HEAD(self):
        path = self.path.split("?")[0].rstrip("/") or "/"
        if path in ("/", "/index.html") or path.startswith("/download/"):
            self._serve_static(path, head_only=True)
            return
        self.send_error(404)

    def _serve_static(self, path, head_only=False):
        """流式返回静态文件(下载页 / APK),不把整个文件读进内存。"""
        full = resolve_static(path)
        if full is None:
            self._send(404, {"ok": False, "error": "not found"})
            return
        ext = os.path.splitext(full)[1].lower()
        ctype = STATIC_TYPES.get(ext)
        if ctype is None:
            self._send(404, {"ok": False, "error": "not found"})
            return
        try:
            size = os.path.getsize(full)
            self.send_response(200)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(size))
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Cache-Control", "no-store")
            if ext == ".apk":
                self.send_header(
                    "Content-Disposition",
                    'attachment; filename="%s"' % os.path.basename(full),
                )
            self.end_headers()
            if head_only:
                return
            with open(full, "rb") as f:
                while True:
                    chunk = f.read(64 * 1024)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
        except (BrokenPipeError, ConnectionResetError):
            # 浏览器/下载器中途断开,属正常情况,丢弃即可。
            pass
        except Exception:
            traceback.print_exc()
            try:
                self._send(500, {"ok": False, "error": "internal error"})
            except Exception:
                pass

    def do_POST(self):
        path = self.path.split("?")[0].rstrip("/") or "/"
        fn = ROUTES.get(path)
        if fn is None:
            self._send(404, {"ok": False, "error": "not found"})
            return
        try:
            body = self._read_body()
            self._send(200, fn(body))
        except ApiError as e:
            self._send(e.status, {"ok": False, "error": e.message})
        except Exception:
            traceback.print_exc()
            self._send(500, {"ok": False, "error": "internal error"})


def main():
    db_init()
    cleanup_old()
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    srv.daemon_threads = True
    log(f"listening on 0.0.0.0:{PORT}")
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        log("shutting down")
        srv.shutdown()
        return 0
    return 0


if __name__ == "__main__":
    sys.exit(main())

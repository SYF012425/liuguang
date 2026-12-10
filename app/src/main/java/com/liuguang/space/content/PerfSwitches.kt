package com.liuguang.space.content

/**
 * 性能调试开关。
 *
 * 只用于**隔离瓶颈**,不参与正常业务逻辑 ——
 * 每个开关都通过 adb 广播控制,默认值保证功能和观感与原来完全一致。
 *
 * 存在的理由:模拟器上实测 FPS 只有 22-30,但 `FrmCpu` 只有 5-9ms、
 * 帧预算却有 40ms 以上,`FrmLate` 高达 50+。
 * 这说明瓶颈不在"计算量",而在别处(主线程阻塞 / 渲染 / 合成 / 系统层)。
 * 想优化就必须先把瓶颈**单独隔离**出来,否则改了半天不知道有没有用 ——
 * 这个项目已经吃过"凭感觉优化反而更慢"的亏(把主循环 16ms 改成 33ms,
 * FPS 从 31 掉到 25)。
 */
internal object PerfSwitches {
    /**
     * 光团呼吸动画是否启用。
     *
     * 关掉后 `LightCluster.animate()` 直接 return ——
     * 不再有每帧的 Vector3 分配和组件写入。
     * 这只是诊断开关:真要做优化,应该改成"只在变化时写 + 复用计算",
     * 而不是把动画停掉(动画是产品体验的一部分)。
     */
    var animateEnabled: Boolean = true

    /** 视频控制条每帧位置同步是否启用(另一处每帧写 Transform 的地方) */
    var controlSyncEnabled: Boolean = true
}

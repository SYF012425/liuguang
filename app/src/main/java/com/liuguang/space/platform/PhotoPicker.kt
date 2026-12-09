package com.liuguang.space.platform

import android.net.Uri

/**
 * 全局照片选择器:LaunchActivity 通过 ActivityResult 拿到图片 URI 后写入这里,
 * 新建窗口监听 selectedUri 的变化来加载照片。
 */
object PhotoPicker {
    var selectedUri: Uri? = null
    var version = 0 // 每次选中 +1,方便 Compose 监听变化
}

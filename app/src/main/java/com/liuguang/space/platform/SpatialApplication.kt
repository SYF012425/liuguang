package com.liuguang.space.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.liuguang.space.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}

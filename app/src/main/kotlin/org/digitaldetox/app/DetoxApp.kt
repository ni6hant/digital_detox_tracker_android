package org.digitaldetox.app

import android.app.Application

class DetoxApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        graph.initialize()
    }
}

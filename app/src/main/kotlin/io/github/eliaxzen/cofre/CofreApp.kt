package io.github.eliaxzen.cofre

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner

class CofreApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(graph.processLockObserver)
    }
}

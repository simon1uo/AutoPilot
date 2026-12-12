package io.github.simon1uo.autopilot

import android.app.Application
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.HolidayCalendar

class AutoPilotApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        HolidayCalendar.ensureLoaded(this)
    }
    companion object {
        lateinit var instance: AutoPilotApp
            private set
        fun repo() = TaskRepository(instance)
    }
}

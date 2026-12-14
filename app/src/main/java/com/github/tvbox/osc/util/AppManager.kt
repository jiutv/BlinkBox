package com.github.tvbox.osc.util

import android.app.Activity
import java.util.Stack

class AppManager private constructor() {
    companion object {
        private val activityStack: Stack<Activity> = Stack()

        private val holder = object {
            val instance = AppManager()
        }

        @JvmStatic fun getInstance(): AppManager = holder.instance
    }

    fun addActivity(activity: Activity) { activityStack.add(activity) }
    fun isActivity(): Boolean = activityStack.isNotEmpty()

    fun currentActivity(): Activity? = try { activityStack.lastElement() } catch (e: Exception) { null }

    fun finishActivity() {
        val activity = activityStack.lastElement()
        if (!activity.isFinishing) activity.finish()
    }

    fun finishActivity(activity: Activity) { activityStack.remove(activity) }

    fun finishActivity(cls: Class<*>) {
        for (activity in activityStack) {
            if (activity.javaClass == cls) { if (!activity.isFinishing) activity.finish(); break }
        }
    }

    fun backActivity(cls: Class<*>) {
        while (activityStack.isNotEmpty()) {
            val activity = activityStack.pop()
            if (activity.javaClass == cls) { activityStack.push(activity); break }
            else activity.finish()
        }
    }

    fun finishAllActivity() {
        if (activityStack.isNotEmpty()) {
            for (activity in activityStack) {
                if (!activity.isFinishing) activity.finish()
            }
            activityStack.clear()
        }
    }

    fun getActivity(cls: Class<*>): Activity? {
        for (activity in activityStack) {
            if (activity.javaClass == cls) return activity
        }
        return null
    }

    fun appExit(code: Int) {
        try {
            finishAllActivity()
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(code)
        } catch (e: Exception) { activityStack.clear(); e.printStackTrace() }
    }
}

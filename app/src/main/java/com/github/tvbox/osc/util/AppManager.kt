package com.github.tvbox.osc.util

import android.app.Activity
import java.util.Stack

/**
 * @author pj567
 * @date :2020/12/23
 * @description:
 */
class AppManager private constructor() {

    /**
     * 添加Activity到堆栈
     */
    fun addActivity(activity: Activity) {
        if (activityStack == null) {
            activityStack = Stack()
        }
        activityStack!!.add(activity)
    }

    /**
     * 是否有activity
     */
    fun isActivity(): Boolean {
        return activityStack?.isNotEmpty() ?: false
    }

    /**
     * 获取当前Activity（堆栈中最后一个压入的）。
     * 跳过已 finishing / 已销毁的页面，避免第三方 Spider 拿到失效的 Activity 上下文。
     */
    fun currentActivity(): Activity? {
        val stack = activityStack ?: return null
        while (stack.isNotEmpty()) {
            val activity = stack.lastElement()
            if (activity.isFinishing || activity.isDestroyed) {
                stack.removeElementAt(stack.size - 1)
                continue
            }
            return activity
        }
        return null
    }

    /**
     * 结束当前Activity（堆栈中最后一个压入的）
     */
    fun finishActivity() {
        val activity = activityStack!!.lastElement()
        if (!activity.isFinishing) {
            activity.finish()
        }
    }

    fun finishActivity(activity: Activity) {
        activityStack?.remove(activity)
    }

    /**
     * 结束指定类名的Activity
     */
    fun finishActivity(cls: Class<*>) {
        for (activity in activityStack!!) {
            if (activity.javaClass == cls) {
                if (!activity.isFinishing) {
                    activity.finish()
                }
                break
            }
        }
    }

    fun backActivity(cls: Class<*>) {
        while (!activityStack!!.empty()) {
            val activity = activityStack!!.pop()
            if (activity.javaClass == cls) {
                activityStack!!.push(activity)
                break
            } else {
                activity.finish()
            }
        }
    }

    /**
     * 结束所有Activity
     */
    fun finishAllActivity() {
        if (activityStack != null && activityStack!!.size > 0) {
            var i = 0
            val size = activityStack!!.size
            while (i < size) {
                val activity = activityStack!![i]
                if (!activity.isFinishing) {
                    activity.finish()
                }
                i++
            }
            activityStack!!.clear()
        }
    }

    /**
     * 获取指定的Activity
     */
    fun getActivity(cls: Class<*>): Activity? {
        if (activityStack != null) {
            for (activity in activityStack!!) {
                if (activity.javaClass == cls) {
                    return activity
                }
            }
        }
        return null
    }

    fun appExit(code: Int) {
        try {
            finishAllActivity()
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(code)
        } catch (e: Exception) {
            activityStack?.clear()
            e.printStackTrace()
        }
    }

    companion object {
        private var activityStack: Stack<Activity>? = null

        private val instanceValue: AppManager by lazy { AppManager() }

        @JvmStatic
        fun getInstance(): AppManager {
            return instanceValue
        }
    }
}

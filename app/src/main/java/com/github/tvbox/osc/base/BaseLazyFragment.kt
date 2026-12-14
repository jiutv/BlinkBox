package com.github.tvbox.osc.base

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.annotation.NonNull
import androidx.fragment.app.Fragment
import com.github.tvbox.osc.callback.EmptyCallback
import com.github.tvbox.osc.callback.LoadingCallback
import com.kingja.loadsir.core.LoadService
import com.kingja.loadsir.core.LoadSir
import me.jessyan.autosize.AutoSize
import me.jessyan.autosize.internal.CustomAdapt

abstract class BaseLazyFragment : Fragment(), CustomAdapt {
    protected var rootView: View? = null
    protected var isViewCreated: Boolean = false
    protected var currentVisibleState: Boolean = false
    protected var mIsFirstVisible: Boolean = true
    protected var mContext: android.content.Context? = null
    protected var mActivity: Activity? = null
    private var mLoadService: LoadService? = null

    override fun onAttach(@NonNull context: android.content.Context) {
        super.onAttach(context)
        mContext = context
        mActivity = context as Activity
    }

    override fun onCreateView(
        @NonNull inflater: LayoutInflater,
        @Nullable container: ViewGroup?,
        @Nullable savedInstanceState: Bundle?
    ): View? {
        AutoSize.autoConvertDensity(activity, sizeInDp, isBaseOnWidth)
        if (rootView == null) rootView = inflater.inflate(layoutResID, container, false)
        isViewCreated = true
        return rootView
    }

    override fun onViewCreated(@NonNull view: View, @Nullable savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!isHidden && userVisibleHint) dispatchUserVisibleHint(true)
    }

    override fun setUserVisibleHint(isVisibleToUser: Boolean) {
        super.setUserVisibleHint(isVisibleToUser)
        if (isViewCreated) {
            if (isVisibleToUser && !currentVisibleState) dispatchUserVisibleHint(true)
            else if (!isVisibleToUser && currentVisibleState) dispatchUserVisibleHint(false)
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        dispatchUserVisibleHint(!hidden)
    }

    private fun dispatchUserVisibleHint(isVisible: Boolean) {
        if (isVisible && isParentInvisible()) return
        if (currentVisibleState == isVisible) return
        currentVisibleState = isVisible
        if (isVisible) {
            if (mIsFirstVisible) {
                mIsFirstVisible = false
                init()
            }
            onFragmentResume()
            dispatchChildVisibleState(true)
        } else {
            onFragmentPause()
            dispatchChildVisibleState(false)
        }
    }

    private fun dispatchChildVisibleState(visible: Boolean) {
        val fragments = childFragmentManager.fragments ?: return
        for (fragment in fragments) {
            if (fragment is BaseLazyFragment && !fragment.isHidden && fragment.userVisibleHint) {
                fragment.dispatchUserVisibleHint(visible)
            }
        }
    }

    protected open fun onFragmentPause() {}
    protected open fun onFragmentResume() {}

    private fun isParentInvisible(): Boolean {
        val parent = parentFragment
        return if (parent is BaseLazyFragment) !parent.isSupportVisible() else false
    }

    private fun isSupportVisible(): Boolean = currentVisibleState

    override fun onResume() {
        AutoSize.autoConvertDensity(activity, sizeInDp, isBaseOnWidth)
        super.onResume()
        if (!mIsFirstVisible) {
            if (!isHidden && !currentVisibleState && userVisibleHint) dispatchUserVisibleHint(true)
        }
    }

    override fun onPause() {
        super.onPause()
        if (currentVisibleState && userVisibleHint) dispatchUserVisibleHint(false)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        isViewCreated = false
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : View> findViewById(@IdRes viewId: Int): T? = rootView?.findViewById(viewId) as? T

    protected abstract val layoutResID: Int
    protected abstract fun init()

    protected fun setLoadSir(view: View) {
        if (mLoadService == null) {
            mLoadService = LoadSir.getDefault().register(view) { }
        }
    }

    protected fun setLoadSir2(view: View) {
        mLoadService = LoadSir.getDefault().register(view) { }
    }

    protected fun showLoading() {
        mLoadService?.showCallback(LoadingCallback::class.java)
    }

    protected fun showEmpty() {
        mLoadService?.showCallback(EmptyCallback::class.java)
    }

    protected fun showSuccess() {
        mLoadService?.showSuccess()
    }

    fun jumpActivity(clazz: Class<out BaseActivity>) {
        startActivity(Intent(mContext, clazz))
    }

    fun jumpActivity(clazz: Class<out BaseActivity>, bundle: Bundle) {
        startActivity(Intent(mContext, clazz).apply { putExtras(bundle) })
    }

    override fun getSizeInDp(): Float {
        val act = activity
        return if (act is CustomAdapt) act.sizeInDp else 0f
    }

    override fun isBaseOnWidth(): Boolean {
        val act = activity
        return if (act is CustomAdapt) act.isBaseOnWidth else true
    }
}

private typealias Activity = android.app.Activity
private typealias android.content.Context = android.content.Context
private typealias android.os.Bundle = android.os.Bundle

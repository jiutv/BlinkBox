package com.github.tvbox.osc.callback;

import com.github.tvbox.osc.R
import com.kingja.loadsir.callback.Callback

/**
 * @author pj567
 * @date :2020/12/24
 * @description:
 */
class LoadingCallback : Callback() {
    override fun onCreateView(): Int {
        return R.layout.loadsir_loading_layout
    }
}

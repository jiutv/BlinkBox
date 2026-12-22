package com.github.tvbox.osc.ui.theme

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk

@Stable
class UiPrefs private constructor() {
    var themeAccent by mutableStateOf(Hawk.get(HawkConfig.THEME_ACCENT, DEFAULT_ACCENT))
        private set
    var customAccentHex by mutableStateOf(Hawk.get(HawkConfig.THEME_ACCENT_CUSTOM, ""))
        private set
    var dynamicColor by mutableStateOf(Hawk.get(HawkConfig.THEME_DYNAMIC_COLOR, true))
        private set
    var blur by mutableStateOf(Hawk.get(HawkConfig.THEME_BLUR, true))
        private set
    var bgMode by mutableStateOf(Hawk.get(HawkConfig.BG_MODE, DEFAULT_BG_MODE))
        private set
    var themePack by mutableStateOf(
        BlinkThemePacks.of(Hawk.get(HawkConfig.THEME_PACK, DEFAULT_THEME_PACK)).id
    )
        private set
    var homeLayout by mutableStateOf(Hawk.get(HawkConfig.HOME_LAYOUT, DEFAULT_HOME_LAYOUT))
        private set
    var cardDensity by mutableStateOf(Hawk.get(HawkConfig.CARD_DENSITY, DEFAULT_CARD_DENSITY))
        private set
    var motionLevel by mutableStateOf(Hawk.get(HawkConfig.MOTION_LEVEL, DEFAULT_MOTION_LEVEL))
        private set
    var fontScaleIndex by mutableStateOf(Hawk.get(HawkConfig.FONT_SCALE, DEFAULT_FONT_SCALE))
        private set
    var showProgressOnCard by mutableStateOf(Hawk.get(HawkConfig.SHOW_PROGRESS_ON_CARD, true))
        private set

    internal var posterAccent by mutableStateOf<Color?>(null)

    val fontScale: Float
        get() = when (fontScaleIndex) {
            0 -> 0.9f
            2 -> 1.1f
            else -> 1.0f
        }

    val spanCount: Int
        get() = when (cardDensity) {
            1 -> 2
            2 -> 4
            else -> 3
        }

    fun setThemeAccent(value: Int) {
        val valid = value in 0..8 || value == BlinkAccents.ID_CUSTOM
        update(HawkConfig.THEME_ACCENT, if (valid) value else DEFAULT_ACCENT) { themeAccent = it }
    }

    fun setCustomAccent(hex: String) {
        val normalized = hex.trim().removePrefix("#")
        if (BlinkAccents.parseHex(normalized) == null) return
        update(HawkConfig.THEME_ACCENT_CUSTOM, normalized.uppercase()) { customAccentHex = it }
    }
    fun setDynamicColor(value: Boolean) = update(HawkConfig.THEME_DYNAMIC_COLOR, value) { dynamicColor = it }
    fun setBlur(value: Boolean) = update(HawkConfig.THEME_BLUR, value) { blur = it }
    fun setBgMode(value: Int) = update(HawkConfig.BG_MODE, value.coerceIn(0, 1)) { bgMode = it }
    fun applyThemePack(value: Int) {
        val id = BlinkThemePacks.of(value).id
        update(HawkConfig.THEME_PACK, id) { themePack = it }
    }
    fun setHomeLayout(value: Int) = update(HawkConfig.HOME_LAYOUT, value.coerceIn(0, 2)) { homeLayout = it }
    fun setCardDensity(value: Int) = update(HawkConfig.CARD_DENSITY, value.coerceIn(0, 2)) { cardDensity = it }
    fun setMotionLevel(value: Int) = update(HawkConfig.MOTION_LEVEL, value.coerceIn(0, 2)) { motionLevel = it }
    fun setFontScale(value: Int) = update(HawkConfig.FONT_SCALE, value.coerceIn(0, 2)) { fontScaleIndex = it }
    fun setShowProgressOnCard(value: Boolean) = update(HawkConfig.SHOW_PROGRESS_ON_CARD, value) { showProgressOnCard = it }

    fun refresh() {
        themeAccent = Hawk.get(HawkConfig.THEME_ACCENT, DEFAULT_ACCENT)
        customAccentHex = Hawk.get(HawkConfig.THEME_ACCENT_CUSTOM, "")
        dynamicColor = Hawk.get(HawkConfig.THEME_DYNAMIC_COLOR, true)
        blur = Hawk.get(HawkConfig.THEME_BLUR, true)
        bgMode = Hawk.get(HawkConfig.BG_MODE, DEFAULT_BG_MODE)
        themePack = BlinkThemePacks.of(Hawk.get(HawkConfig.THEME_PACK, DEFAULT_THEME_PACK)).id
        homeLayout = Hawk.get(HawkConfig.HOME_LAYOUT, DEFAULT_HOME_LAYOUT)
        cardDensity = Hawk.get(HawkConfig.CARD_DENSITY, DEFAULT_CARD_DENSITY)
        motionLevel = Hawk.get(HawkConfig.MOTION_LEVEL, DEFAULT_MOTION_LEVEL)
        fontScaleIndex = Hawk.get(HawkConfig.FONT_SCALE, DEFAULT_FONT_SCALE)
        showProgressOnCard = Hawk.get(HawkConfig.SHOW_PROGRESS_ON_CARD, true)
    }

    internal fun updatePosterAccent(value: Color?) {
        posterAccent = value
    }

    private fun <T> update(key: String, value: T, apply: (T) -> Unit) {
        Hawk.put(key, value)
        apply(value)
    }

    companion object {
        const val DEFAULT_ACCENT = 0
        const val DEFAULT_BG_MODE = 0
        const val DEFAULT_THEME_PACK = 0
        const val DEFAULT_HOME_LAYOUT = 0
        const val DEFAULT_CARD_DENSITY = 0
        const val DEFAULT_MOTION_LEVEL = 0
        const val DEFAULT_FONT_SCALE = 1

        val shared: UiPrefs by lazy { UiPrefs() }
    }
}

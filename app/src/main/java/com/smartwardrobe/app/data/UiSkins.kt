package com.smartwardrobe.app.data

import android.app.Activity
import androidx.core.view.WindowCompat
import com.smartwardrobe.app.R

/**
 * 界面皮肤：使用独立的 uiTheme，不受桌面图标主题影响。
 */
object UiSkins {

    fun styleFor(id: String?): Int = when (id) {
        "opera" -> R.style.Theme_SmartWardrobe_Opera
        "sakura" -> R.style.Theme_SmartWardrobe_Sakura
        "lantern" -> R.style.Theme_SmartWardrobe_Lantern
        "deer" -> R.style.Theme_SmartWardrobe_Deer
        "christmas" -> R.style.Theme_SmartWardrobe_Christmas
        else -> R.style.Theme_SmartWardrobe
    }

    /** 必须在 super.onCreate 之前调用。 */
    fun apply(activity: Activity) {
        activity.setTheme(styleFor(Prefs(activity).uiTheme))
    }

    /** 深色皮肤下系统栏图标要反过来，否则看不见。 */
    fun applyBarIcons(activity: Activity) {
        val dark = Prefs(activity).uiTheme == "opera"
        val controller = WindowCompat.getInsetsController(
            activity.window,
            activity.window.decorView
        )
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

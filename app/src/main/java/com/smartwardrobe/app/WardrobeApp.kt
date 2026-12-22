package com.smartwardrobe.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.smartwardrobe.app.data.IconThemes
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.Prefs

class WardrobeApp : Application() {

    override fun onCreate() {
        super.onCreate()
        LocalLlm.init(this)
        val prefs = Prefs(this)
        AppCompatDelegate.setDefaultNightMode(nightModeFor(prefs.themeMode))
        // 保证桌面图标主题与设置一致（重装或云备份恢复后可能不同步）
        runCatching { IconThemes.ensureApplied(this, prefs.iconTheme) }
    }

    companion object {
        fun nightModeFor(mode: Int): Int = when (mode) {
            1 -> AppCompatDelegate.MODE_NIGHT_NO
            2 -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    }
}

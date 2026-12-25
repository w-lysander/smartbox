package com.smartwardrobe.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.smartwardrobe.app.R

/**
 * 桌面图标主题：每个主题对应 Manifest 里的一个 activity-alias，
 * 切换时只启用目标别名，其余全部禁用。
 */
data class AppIconTheme(
    val id: String,
    val title: String,
    val note: String,
    val iconRes: Int,
    val alias: String
)

object IconThemes {

    val ALL = listOf(
        AppIconTheme(
            id = "star",
            title = "星星 · 经典",
            note = "手绘描边五角星，默认",
            iconRes = R.mipmap.ic_launcher,
            alias = "IconStar"
        ),
        AppIconTheme(
            id = "opera",
            title = "歌剧夜 · 芙宁娜风格",
            note = "深夜蓝紫、金色舞台环与泪滴星芒",
            iconRes = R.mipmap.ic_launcher_opera,
            alias = "IconOpera"
        ),
        AppIconTheme(
            id = "sakura",
            title = "樱语 · 小乔风格",
            note = "樱粉底色、折扇与飘落花瓣",
            iconRes = R.mipmap.ic_launcher_sakura,
            alias = "IconSakura"
        ),
        AppIconTheme(
            id = "lantern",
            title = "青灯 · 大乔风格",
            note = "青碧水波、暖色灯影与流苏",
            iconRes = R.mipmap.ic_launcher_lantern,
            alias = "IconLantern"
        ),
        AppIconTheme(
            id = "deer",
            title = "林鹿 · 瑶风格",
            note = "森野绿、鹿角与落叶",
            iconRes = R.mipmap.ic_launcher_deer,
            alias = "IconDeer"
        ),
        AppIconTheme(
            id = "christmas",
            title = "圣诞 · 雪夜",
            note = "松绿底色、金色星星与飘雪",
            iconRes = R.mipmap.ic_launcher_christmas,
            alias = "IconChristmas"
        )
    )

    fun find(id: String?): AppIconTheme = ALL.firstOrNull { it.id == id } ?: ALL.first()

    /** 已经和目标状态一致时不再调用，避免每次启动都触发桌面刷新。 */
    fun ensureApplied(context: Context, id: String) {
        val pkg = context.packageName
        val manager = context.packageManager
        val mismatch = ALL.any { theme ->
            val current = runCatching {
                manager.getComponentEnabledSetting(ComponentName(pkg, "$pkg.${theme.alias}"))
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val want = if (theme.id == id) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            current != want
        }
        if (mismatch) apply(context, id)
    }

    /** 切换桌面图标；桌面可能需要几秒才会刷新。 */
    fun apply(context: Context, id: String) {
        val pkg = context.packageName
        val manager = context.packageManager
        ALL.forEach { theme ->
            val component = ComponentName(pkg, "$pkg.${theme.alias}")
            val state = if (theme.id == id) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                manager.setComponentEnabledSetting(
                    component,
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}

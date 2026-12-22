package com.smartwardrobe.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.OutfitRecord
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.TravelPlans
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.ui.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 桌面小组件：按设置展示今日穿搭、旅行计划、DIY 穿搭或历史穿搭。
 * 数据全部来自本机记录，不需要联网。
 */
class OutfitWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, manager, it) }
    }

    private fun update(context: Context, manager: AppWidgetManager, id: Int) {
        val (title, body) = WidgetContent.build(context)
        val views = RemoteViews(context.packageName, R.layout.widget_outfit).apply {
            setTextViewText(R.id.tv_widget_title, title)
            setTextViewText(R.id.tv_widget_body, body)
            setOnClickPendingIntent(R.id.widget_root, openApp(context))
        }
        manager.updateAppWidget(id, views)
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        /** 主动刷新所有已放置的小组件。 */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, OutfitWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            ids.forEach { id ->
                val (title, body) = WidgetContent.build(context)
                val views = RemoteViews(context.packageName, R.layout.widget_outfit).apply {
                    setTextViewText(R.id.tv_widget_title, title)
                    setTextViewText(R.id.tv_widget_body, body)
                    setOnClickPendingIntent(
                        R.id.widget_root,
                        PendingIntent.getActivity(
                            context,
                            0,
                            Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }
                manager.updateAppWidget(id, views)
            }
        }
    }
}

/** 小组件内容生成：标题 + 正文，按用户选择的内容类型渲染。 */
object WidgetContent {

    fun build(context: Context): Pair<String, String> = when (Prefs(context).widgetMode) {
        "travel" -> travel(context)
        "diy" -> history(context, "diy")
        "history" -> history(context, null)
        else -> today(context)
    }

    private fun today(context: Context): Pair<String, String> {
        val records = HistoryRepository.get(context).all()
        val todayKey = dayKey(System.currentTimeMillis())
        val today = records.firstOrNull { dayKey(it.timestamp) == todayKey }
        if (today != null) {
            return "今日穿搭 · ${weatherOf(today)}" to describe(context, today)
        }
        val last = records.firstOrNull()
            ?: return "今日穿搭" to "还没有记录，点开搭配一套吧"
        return "今日穿搭" to "今天还没记录\n最近：${describe(context, last)}"
    }

    private fun history(context: Context, source: String?): Pair<String, String> {
        val records = HistoryRepository.get(context).all()
            .filter { source == null || it.source == source }
        val record = records.firstOrNull()
        if (record == null) {
            return if (source == "diy") "DIY 穿搭" to "还没有自己搭的记录"
            else "历史穿搭" to "还没有穿搭记录"
        }
        val day = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(record.timestamp))
        val title = if (source == "diy") "DIY 穿搭 · $day" else "历史穿搭 · $day"
        return title to "${weatherOf(record)}\n${describe(context, record)}"
    }

    private fun travel(context: Context): Pair<String, String> {
        val plan = TravelPlans.load(Prefs(context)).firstOrNull()
            ?: return "旅行计划" to "还没有计划，点开添加目的地"
        val note = plan.note.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
        return "旅行计划 · ${plan.city}" to "${plan.startDate} 起 ${plan.days} 天$note"
    }

    private fun weatherOf(record: OutfitRecord): String =
        "${WeatherCodes.describe(record.weatherCode)} ${record.temp.roundToInt()}°C"

    private fun describe(context: Context, record: OutfitRecord): String {
        val repository = WardrobeRepository.get(context)
        val names = listOfNotNull(
            record.outerId,
            record.topId,
            record.bottomId,
            record.shoesId,
            record.accessoryId
        ).mapNotNull { repository.find(it)?.name }
        return if (names.isEmpty()) record.advice.take(40) else names.joinToString(" + ")
    }

    private fun dayKey(timestamp: Long): String =
        SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date(timestamp))
}

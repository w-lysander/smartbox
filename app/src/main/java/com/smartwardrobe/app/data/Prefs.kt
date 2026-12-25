package com.smartwardrobe.app.data

import android.content.Context
import org.json.JSONObject

/**
 * 本地偏好：通勤地点、主题、AI 配置、节假日开关与天气缓存。
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var cityName: String
        get() = sp.getString(KEY_CITY, DEFAULT_CITY) ?: DEFAULT_CITY
        set(value) {
            sp.edit().putString(KEY_CITY, value).apply()
        }

    var latitude: Double
        get() = sp.getString(KEY_LAT, null)?.toDoubleOrNull() ?: DEFAULT_LAT
        set(value) {
            sp.edit().putString(KEY_LAT, value.toString()).apply()
        }

    var longitude: Double
        get() = sp.getString(KEY_LON, null)?.toDoubleOrNull() ?: DEFAULT_LON
        set(value) {
            sp.edit().putString(KEY_LON, value.toString()).apply()
        }

    var seeded: Boolean
        get() = sp.getBoolean(KEY_SEEDED, false)
        set(value) {
            sp.edit().putBoolean(KEY_SEEDED, value).apply()
        }

    var heightCm: Int
        get() = sp.getInt(KEY_HEIGHT, 0)
        set(value) {
            sp.edit().putInt(KEY_HEIGHT, value).apply()
        }

    var weightKg: Float
        get() = sp.getFloat(KEY_WEIGHT, 0f)
        set(value) {
            sp.edit().putFloat(KEY_WEIGHT, value).apply()
        }

    var age: Int
        get() = sp.getInt(KEY_AGE, 0)
        set(value) {
            sp.edit().putInt(KEY_AGE, value).apply()
        }

    var styles: List<String>
        get() = sp.getString(KEY_STYLES, "").orEmpty()
            .split(",")
            .filter { it.isNotBlank() }
        set(value) {
            sp.edit().putString(KEY_STYLES, value.joinToString(",")).apply()
        }

    fun bodyProfile(): BodyProfile = BodyProfile(heightCm, weightKg, age, styles)

    fun saveBodyProfile(profile: BodyProfile) {
        sp.edit()
            .putInt(KEY_HEIGHT, profile.heightCm)
            .putFloat(KEY_WEIGHT, profile.weightKg)
            .putInt(KEY_AGE, profile.age)
            .putString(KEY_STYLES, profile.styles.joinToString(","))
            .apply()
    }

    /** 0 跟随系统，1 浅色，2 深色 */
    var themeMode: Int
        get() = sp.getInt(KEY_THEME, 0)
        set(value) {
            sp.edit().putInt(KEY_THEME, value).apply()
        }

    /** 桌面图标主题 id，对应 IconThemes.ALL。 */
    var iconTheme: String
        get() = sp.getString(KEY_ICON, "star") ?: "star"
        set(value) {
            sp.edit().putString(KEY_ICON, value).apply()
        }

    /** 界面配色主题，与桌面图标独立。 */
    var uiTheme: String
        get() = sp.getString(KEY_UI_THEME, "star") ?: "star"
        set(value) {
            sp.edit().putString(KEY_UI_THEME, value).apply()
        }

    /** 桌面小组件展示的内容：today / travel / diy / history。 */
    var widgetMode: String
        get() = sp.getString(KEY_WIDGET_MODE, "today") ?: "today"
        set(value) {
            sp.edit().putString(KEY_WIDGET_MODE, value).apply()
        }

    /** AI 或用户新增的自定义分类与标签，和内置预置合并使用。 */
    var customCategories: List<String>
        get() = sp.getString(KEY_CUSTOM_CATEGORIES, "").orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        set(value) {
            sp.edit().putString(KEY_CUSTOM_CATEGORIES, value.distinct().joinToString(",")).apply()
        }

    var customTags: List<String>
        get() = sp.getString(KEY_CUSTOM_TAGS, "").orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        set(value) {
            sp.edit().putString(KEY_CUSTOM_TAGS, value.distinct().joinToString(",")).apply()
        }

    /** 对话摘要与最近几轮原始记录，用于自动压缩上下文。 */
    var aiChatSummary: String
        get() = sp.getString(KEY_AI_SUMMARY, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_AI_SUMMARY, value).apply()
        }

    var aiChatHistory: String
        get() = sp.getString(KEY_AI_HISTORY, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_AI_HISTORY, value).apply()
        }

    /** 云端模型配置列表（JSON），支持保存多个模型并随时切换。 */
    var aiProfilesJson: String
        get() = sp.getString(KEY_AI_PROFILES, "[]").orEmpty()
        set(value) {
            sp.edit().putString(KEY_AI_PROFILES, value).apply()
        }

    /** 旅行计划列表（JSON）。 */
    var travelPlansJson: String
        get() = sp.getString(KEY_TRAVEL_PLANS, "[]").orEmpty()
        set(value) {
            sp.edit().putString(KEY_TRAVEL_PLANS, value).apply()
        }

    var holidayEnabled: Boolean
        get() = sp.getBoolean(KEY_HOLIDAY, true)
        set(value) {
            sp.edit().putBoolean(KEY_HOLIDAY, value).apply()
        }

    /** 每天早上 8:30 的穿搭提醒。 */
    var dailyReminder: Boolean
        get() = sp.getBoolean(KEY_REMINDER, false)
        set(value) {
            sp.edit().putBoolean(KEY_REMINDER, value).apply()
        }

    var aiEnabled: Boolean
        get() = sp.getBoolean(KEY_AI_ENABLED, false)
        set(value) {
            sp.edit().putBoolean(KEY_AI_ENABLED, value).apply()
        }

    var aiBaseUrl: String
        get() = sp.getString(KEY_AI_BASE, DEFAULT_AI_BASE) ?: DEFAULT_AI_BASE
        set(value) {
            sp.edit().putString(KEY_AI_BASE, value.trim()).apply()
        }

    var aiModel: String
        get() = sp.getString(KEY_AI_MODEL, DEFAULT_AI_MODEL) ?: DEFAULT_AI_MODEL
        set(value) {
            sp.edit().putString(KEY_AI_MODEL, value.trim()).apply()
        }

    var aiApiKey: String
        get() = sp.getString(KEY_AI_KEY, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_AI_KEY, value.trim()).apply()
        }

    fun aiConfig(): AiConfig = AiConfig(aiBaseUrl, aiApiKey, aiModel)

    /** 图像识别（视觉）模型的接口地址。 */
    var visionBaseUrl: String
        get() = sp.getString(KEY_VISION_BASE, DEFAULT_VISION_BASE) ?: DEFAULT_VISION_BASE
        set(value) {
            sp.edit().putString(KEY_VISION_BASE, value.trim()).apply()
        }

    var visionModel: String
        get() = sp.getString(KEY_VISION_MODEL, DEFAULT_VISION_MODEL) ?: DEFAULT_VISION_MODEL
        set(value) {
            sp.edit().putString(KEY_VISION_MODEL, value.trim()).apply()
        }

    var visionApiKey: String
        get() = sp.getString(KEY_VISION_KEY, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_VISION_KEY, value.trim()).apply()
        }

    /** 视觉模型配置；没单独填 Key 时复用文本模型的 Key，方便同一平台。 */
    fun visionConfig(): AiConfig = AiConfig(
        baseUrl = visionBaseUrl,
        apiKey = visionApiKey.ifBlank { aiApiKey },
        model = visionModel
    )

    /** 已下载的本地 Gemma 模型（GGUF）绝对路径，空表示未下载。 */
    var localModelPath: String
        get() = sp.getString(KEY_LOCAL_MODEL_PATH, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_LOCAL_MODEL_PATH, value).apply()
        }

    var localModelLabel: String
        get() = sp.getString(KEY_LOCAL_MODEL_LABEL, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_LOCAL_MODEL_LABEL, value).apply()
        }

    /** 是否优先在手机本地运行已下载的模型。 */
    var onDeviceEnabled: Boolean
        get() = sp.getBoolean(KEY_ON_DEVICE, false)
        set(value) {
            sp.edit().putBoolean(KEY_ON_DEVICE, value).apply()
        }

    /** 速度优先：使用更多线程并简化采样，出字更快。 */
    var localSpeedMode: Boolean
        get() = sp.getBoolean(KEY_LOCAL_SPEED, true)
        set(value) {
            sp.edit().putBoolean(KEY_LOCAL_SPEED, value).apply()
        }

    /** 自定义模型：HuggingFace 仓库 id 与文件名（走 hf-mirror）。 */
    var customModelRepo: String
        get() = sp.getString(KEY_CUSTOM_REPO, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_CUSTOM_REPO, value.trim()).apply()
        }

    var customModelFile: String
        get() = sp.getString(KEY_CUSTOM_FILE, "").orEmpty()
        set(value) {
            sp.edit().putString(KEY_CUSTOM_FILE, value.trim()).apply()
        }

    /** 本地推理服务地址，默认指向本机 Ollama 的 OpenAI 兼容接口。 */
    var localServiceUrl: String
        get() = sp.getString(KEY_LOCAL_SERVICE_URL, DEFAULT_LOCAL_SERVICE) ?: DEFAULT_LOCAL_SERVICE
        set(value) {
            sp.edit().putString(KEY_LOCAL_SERVICE_URL, value.trim()).apply()
        }

    var localServiceModel: String
        get() = sp.getString(KEY_LOCAL_SERVICE_MODEL, DEFAULT_LOCAL_MODEL_NAME)
            ?: DEFAULT_LOCAL_MODEL_NAME
        set(value) {
            sp.edit().putString(KEY_LOCAL_SERVICE_MODEL, value.trim()).apply()
        }

    fun localConfig(): AiConfig = AiConfig(localServiceUrl, "local", localServiceModel)

    fun saveWeather(weather: WeatherNow) {
        sp.edit().putString(KEY_WEATHER, weather.toJson().toString()).apply()
    }

    fun cachedWeather(): WeatherNow? {
        val raw = sp.getString(KEY_WEATHER, null) ?: return null
        return runCatching { WeatherNow.fromJson(JSONObject(raw)) }.getOrNull()
    }

    companion object {
        private const val NAME = "smart_wardrobe"
        private const val KEY_CITY = "city_name"
        private const val KEY_LAT = "city_lat"
        private const val KEY_LON = "city_lon"
        private const val KEY_SEEDED = "seeded"
        private const val KEY_HEIGHT = "body_height"
        private const val KEY_WEIGHT = "body_weight"
        private const val KEY_AGE = "body_age"
        private const val KEY_STYLES = "body_styles"
        private const val KEY_WEATHER = "weather_cache"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ICON = "icon_theme"
        private const val KEY_UI_THEME = "ui_theme"
        private const val KEY_WIDGET_MODE = "widget_mode"
        private const val KEY_CUSTOM_CATEGORIES = "custom_categories"
        private const val KEY_CUSTOM_TAGS = "custom_tags"
        private const val KEY_AI_SUMMARY = "ai_chat_summary"
        private const val KEY_AI_HISTORY = "ai_chat_history"
        private const val KEY_AI_PROFILES = "ai_profiles"
        private const val KEY_TRAVEL_PLANS = "travel_plans"
        private const val KEY_HOLIDAY = "holiday_enabled"
        private const val KEY_REMINDER = "daily_reminder"
        private const val KEY_AI_ENABLED = "ai_enabled"
        private const val KEY_AI_BASE = "ai_base_url"
        private const val KEY_AI_MODEL = "ai_model"
        private const val KEY_AI_KEY = "ai_api_key"
        private const val KEY_VISION_BASE = "vision_base_url"
        private const val KEY_VISION_MODEL = "vision_model"
        private const val KEY_VISION_KEY = "vision_api_key"
        private const val KEY_LOCAL_MODEL_PATH = "local_model_path"
        private const val KEY_LOCAL_MODEL_LABEL = "local_model_label"
        private const val KEY_ON_DEVICE = "local_on_device"
        private const val KEY_LOCAL_SPEED = "local_speed_mode"
        private const val KEY_CUSTOM_REPO = "local_custom_repo"
        private const val KEY_CUSTOM_FILE = "local_custom_file"
        private const val KEY_LOCAL_SERVICE_URL = "local_service_url"
        private const val KEY_LOCAL_SERVICE_MODEL = "local_service_model"

        private const val DEFAULT_CITY = "西安"
        private const val DEFAULT_LAT = 34.3416
        private const val DEFAULT_LON = 108.9398
        private const val DEFAULT_AI_BASE = "https://open.bigmodel.cn/api/paas/v4"
        private const val DEFAULT_AI_MODEL = "glm-4.7-flash"
        private const val DEFAULT_VISION_BASE = "https://open.bigmodel.cn/api/paas/v4"
        private const val DEFAULT_VISION_MODEL = "glm-4v-flash"
        private const val DEFAULT_LOCAL_SERVICE = "http://127.0.0.1:11434/v1"
        private const val DEFAULT_LOCAL_MODEL_NAME = "gemma3:1b"
    }
}

data class AiConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String
) {
    val isReady: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}

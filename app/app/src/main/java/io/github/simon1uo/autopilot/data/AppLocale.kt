package io.github.simon1uo.autopilot.data

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * 应用内语言（跟随系统 / 简体中文 / English）。
 *
 * Compose 界面通过 MainActivity.attachBaseContext 包装后的 Resources 读取字符串；
 * 后台服务、通知、ViewModel 等非 Activity 上下文统一用 [wrap] 后再取文案。
 * 切换语言时由设置页调用 Activity.recreate()，当前页面由 rememberSaveable 保留。
 */
object AppLocale {
    const val SYSTEM = "system"
    const val ZH = "zh"
    const val EN = "en"
    val all = listOf(SYSTEM, ZH, EN)

    var mode by mutableStateOf(SYSTEM)
        private set
    private var initialized = false

    fun init(ctx: Context) {
        if (initialized) return
        val app = ctx.applicationContext ?: ctx
        mode = SettingsStore(app).languageMode
        initialized = true
        applyDefaultLocale()
    }

    fun localeFor(mode: String): Locale? = when (mode) {
        ZH -> Locale.SIMPLIFIED_CHINESE
        EN -> Locale.ENGLISH
        else -> null
    }

    fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()

    /** 显式语言时返回包装了 Locale 的 Context；跟随系统时原样返回。 */
    fun wrap(ctx: Context): Context {
        val locale = localeFor(mode) ?: return ctx
        val config = Configuration(ctx.resources.configuration)
        config.setLocales(LocaleList(locale))
        return ctx.createConfigurationContext(config)
    }

    fun set(ctx: Context, newMode: String) {
        val app = ctx.applicationContext ?: ctx
        SettingsStore(app).languageMode = newMode
        mode = newMode
        applyDefaultLocale()
    }

    /** 系统语言变化时刷新默认 Locale（仅跟随系统模式）。 */
    fun onSystemConfigurationChanged() {
        if (mode == SYSTEM) applyDefaultLocale()
    }

    private fun applyDefaultLocale() {
        Locale.setDefault(localeFor(mode) ?: systemLocale())
    }
}

/** 非 Activity 上下文取用户可见文案前先包装语言。 */
fun Context.localized(): Context = AppLocale.wrap(this)

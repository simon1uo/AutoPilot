package io.github.simon1uo.autopilot.engine

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale

/**
 * 可靠性自检 + OEM 防杀向导（v0.8.0）。
 *
 * 原则：能查的项读真实状态（精确闹钟 / 电池白名单 / 通知 / 通知渠道 / 悬浮窗）；
 * 厂商私有权限（自启动 / 后台弹出界面 / 关联启动 / 常驻通知 / 省电策略）Android 无公开 API，
 * 一律诚实标 UNKNOWN 并给文字路径引导，绝不硬判「已授权」。
 * 所有跳转 best-effort：先品牌专属深链，失败/不可解析回退应用详情页，全程 try/catch 不崩溃。
 */
object ReliabilityAdvisor {

    enum class OemBrand { XIAOMI, HUAWEI, HONOR, OPPO, VIVO, SAMSUNG, MEIZU, OTHER }

    enum class Status { OK, NEED_ACTION, UNKNOWN }

    data class CheckItem(
        val key: String,
        val title: String,
        val status: Status,
        val desc: String,
    )

    /** 由 Build.MANUFACTURER + Build.BRAND 大小写不敏感包含匹配推断厂商。 */
    fun detectBrand(): OemBrand {
        val raw = ((Build.MANUFACTURER ?: "") + " " + (Build.BRAND ?: "")).lowercase()
        return when {
            raw.contains("xiaomi") || raw.contains("redmi") || raw.contains("poco") -> OemBrand.XIAOMI
            raw.contains("honor") -> OemBrand.HONOR
            raw.contains("huawei") -> OemBrand.HUAWEI
            raw.contains("oppo") || raw.contains("realme") || raw.contains("oneplus") -> OemBrand.OPPO
            raw.contains("vivo") || raw.contains("iqoo") -> OemBrand.VIVO
            raw.contains("samsung") -> OemBrand.SAMSUNG
            raw.contains("meizu") -> OemBrand.MEIZU
            else -> OemBrand.OTHER
        }
    }

    /**
     * 汇总自检项。可查项给真实状态；不可查厂商项按品牌决定显示哪些、统一 UNKNOWN + 文字路径。
     * 未知机型给通用指引。
     */
    fun checklist(ctx: Context): List<CheckItem> {
        val lctx = AppLocale.wrap(ctx)
        val brand = detectBrand()
        val items = mutableListOf<CheckItem>()

        // —— 可查项：真实状态 ——
        if (Permissions.isRelevant(ctx, Permissions.Perm.EXACT_ALARM)) {
            val ok = Permissions.isGranted(ctx, Permissions.Perm.EXACT_ALARM)
            items += CheckItem(
                key = "exact_alarm",
                title = lctx.getString(R.string.rag_title_exact_alarm),
                status = if (ok) Status.OK else Status.NEED_ACTION,
                desc = if (ok) lctx.getString(R.string.rag_desc_exact_alarm_ok) else lctx.getString(R.string.rag_desc_exact_alarm_no),
            )
        }

        val batteryOk = Permissions.isGranted(ctx, Permissions.Perm.BATTERY_OPT)
        items += CheckItem(
            key = "battery",
            title = lctx.getString(R.string.rag_title_battery),
            status = if (batteryOk) Status.OK else Status.NEED_ACTION,
            desc = if (batteryOk) lctx.getString(R.string.rag_desc_battery_ok) else lctx.getString(R.string.rag_desc_battery_no),
        )

        if (Permissions.isRelevant(ctx, Permissions.Perm.POST_NOTIF)) {
            val ok = Permissions.isGranted(ctx, Permissions.Perm.POST_NOTIF)
            items += CheckItem(
                key = "notif",
                title = lctx.getString(R.string.rag_title_notif),
                status = if (ok) Status.OK else Status.NEED_ACTION,
                desc = if (ok) lctx.getString(R.string.rag_desc_notif_ok) else lctx.getString(R.string.rag_desc_notif_no),
            )
        }

        notificationChannelState(lctx)?.let { (status, desc) ->
            items += CheckItem("notif_channel", lctx.getString(R.string.rag_title_notif_channel), status, desc)
        }

        val overlayOk = Permissions.isGranted(ctx, Permissions.Perm.OVERLAY)
        items += CheckItem(
            key = "overlay",
            title = lctx.getString(R.string.rag_title_overlay),
            status = if (overlayOk) Status.OK else Status.NEED_ACTION,
            desc = if (overlayOk) lctx.getString(R.string.rag_desc_overlay_ok) else lctx.getString(R.string.rag_desc_overlay_no),
        )

        // —— 厂商私有项：无法检测，统一 UNKNOWN + 引导 ——
        items += CheckItem("autostart", lctx.getString(R.string.rag_title_autostart), Status.UNKNOWN, autostartPath(lctx, brand))
        when (brand) {
            OemBrand.XIAOMI -> {
                items += CheckItem("background_popup", lctx.getString(R.string.rag_title_background_popup), Status.UNKNOWN, backgroundPopupPath(lctx))
                items += CheckItem("persistent_notif", lctx.getString(R.string.rag_title_persistent_notif), Status.UNKNOWN, persistentNotifPath(lctx))
                items += CheckItem("associate_start", lctx.getString(R.string.rag_title_associate_start), Status.UNKNOWN, associateStartPath(lctx, brand))
            }
            OemBrand.HUAWEI, OemBrand.HONOR, OemBrand.OPPO, OemBrand.VIVO ->
                items += CheckItem("associate_start", lctx.getString(R.string.rag_title_associate_start), Status.UNKNOWN, associateStartPath(lctx, brand))
            else -> Unit // 三星/魅族/未知机型：自启动 + 省电策略即可
        }
        items += CheckItem("power_saving", lctx.getString(R.string.rag_title_power_saving), Status.UNKNOWN, powerSavingPath(lctx, brand))

        return items
    }

    /**
     * 读取通知渠道状态：通知被系统关闭或「任务通知 / 任务执行」渠道 importance==NONE → NEED_ACTION。
     * 渠道尚未创建视为正常（首次发通知时才创建）。
     */
    private fun notificationChannelState(ctx: Context): Pair<Status, String>? {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return null
        if (!nm.areNotificationsEnabled())
            return Status.NEED_ACTION to ctx.getString(R.string.rag_desc_channel_disabled)
        val blocked = listOf("autopilot_task", "autopilot_run")
            .mapNotNull { nm.getNotificationChannel(it) }
            .any { it.importance == NotificationManager.IMPORTANCE_NONE }
        return if (blocked)
            Status.NEED_ACTION to ctx.getString(R.string.rag_desc_channel_blocked)
        else
            Status.OK to ctx.getString(R.string.rag_desc_channel_ok)
    }

    /**
     * 返回 best-effort 跳转 Intent。品牌专属优先；无法解析或未知项回退应用详情页，永不返回 null。
     */
    fun jumpIntent(ctx: Context, key: String): Intent? {
        val brand = detectBrand()
        val pkg = ctx.packageName
        val primary: Intent? = when (key) {
            "exact_alarm" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg")) else null
            "battery" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))
            "notif", "notif_channel" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            "autostart" -> autostartIntent(ctx, brand)
            "background_popup", "persistent_notif" -> if (brand == OemBrand.XIAOMI) miuiPermEditor(ctx, pkg) else null
            "associate_start" -> associateStartIntent(ctx, brand)
            "power_saving" -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            else -> null
        }
        return primary?.takeIf { it.resolveActivity(ctx.packageManager) != null } ?: appDetailsIntent(ctx)
    }

    /** 打开对应设置页；失败回退应用详情页，不崩溃。 */
    fun openSettings(ctx: Context, key: String): Boolean {
        val primary = (jumpIntent(ctx, key) ?: appDetailsIntent(ctx)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(primary)
            true
        } catch (e: Exception) {
            try {
                ctx.startActivity(appDetailsIntent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    // —— 品牌跳转构造 ——

    private fun autostartIntent(ctx: Context, brand: OemBrand): Intent? = when (brand) {
        OemBrand.XIAOMI -> firstResolvable(ctx,
            component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
        OemBrand.HUAWEI -> firstResolvable(ctx,
            component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"))
        OemBrand.HONOR -> firstResolvable(ctx,
            component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"))
        OemBrand.OPPO -> firstResolvable(ctx,
            component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            component("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"))
        OemBrand.VIVO -> firstResolvable(ctx,
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"))
        OemBrand.SAMSUNG -> firstResolvable(ctx,
            component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            component("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity"))
        OemBrand.MEIZU -> firstResolvable(ctx,
            component("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"))
        OemBrand.OTHER -> null
    }

    private fun associateStartIntent(ctx: Context, brand: OemBrand): Intent? = when (brand) {
        OemBrand.XIAOMI -> miuiPermEditor(ctx, ctx.packageName)
        OemBrand.HUAWEI, OemBrand.HONOR, OemBrand.OPPO, OemBrand.VIVO -> autostartIntent(ctx, brand)
        else -> null
    }

    /** MIUI / HyperOS「应用权限 → 其他权限」编辑页（含后台弹出界面 / 常驻通知 / 关联启动）。 */
    private fun miuiPermEditor(ctx: Context, pkg: String): Intent? {
        val base = Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", pkg)
        val candidates = listOf(
            Intent(base).setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")),
            Intent(base).setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")),
            base,
        )
        return firstResolvable(ctx, *candidates.toTypedArray())
    }

    private fun component(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls))

    private fun firstResolvable(ctx: Context, vararg intents: Intent): Intent? =
        intents.firstOrNull { it.resolveActivity(ctx.packageManager) != null }

    private fun appDetailsIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    // —— 文字引导路径 ——

    private fun autostartPath(ctx: Context, brand: OemBrand): String = when (brand) {
        OemBrand.XIAOMI -> ctx.getString(R.string.rag_autostart_xiaomi)
        OemBrand.HUAWEI -> ctx.getString(R.string.rag_autostart_huawei)
        OemBrand.HONOR -> ctx.getString(R.string.rag_autostart_honor)
        OemBrand.OPPO -> ctx.getString(R.string.rag_autostart_oppo)
        OemBrand.VIVO -> ctx.getString(R.string.rag_autostart_vivo)
        OemBrand.SAMSUNG -> ctx.getString(R.string.rag_autostart_samsung)
        OemBrand.MEIZU -> ctx.getString(R.string.rag_autostart_meizu)
        OemBrand.OTHER -> ctx.getString(R.string.rag_autostart_other)
    }

    private fun backgroundPopupPath(ctx: Context): String =
        ctx.getString(R.string.rag_background_popup_path)

    private fun persistentNotifPath(ctx: Context): String =
        ctx.getString(R.string.rag_persistent_notif_path)

    private fun associateStartPath(ctx: Context, brand: OemBrand): String = when (brand) {
        OemBrand.XIAOMI -> ctx.getString(R.string.rag_associate_start_xiaomi)
        OemBrand.HUAWEI -> ctx.getString(R.string.rag_associate_start_huawei)
        OemBrand.HONOR -> ctx.getString(R.string.rag_associate_start_honor)
        OemBrand.OPPO -> ctx.getString(R.string.rag_associate_start_oppo)
        OemBrand.VIVO -> ctx.getString(R.string.rag_associate_start_vivo)
        else -> ctx.getString(R.string.rag_associate_start_other)
    }

    private fun powerSavingPath(ctx: Context, brand: OemBrand): String = when (brand) {
        OemBrand.XIAOMI -> ctx.getString(R.string.rag_power_saving_xiaomi)
        OemBrand.HUAWEI -> ctx.getString(R.string.rag_power_saving_huawei)
        OemBrand.HONOR -> ctx.getString(R.string.rag_power_saving_honor)
        OemBrand.OPPO -> ctx.getString(R.string.rag_power_saving_oppo)
        OemBrand.VIVO -> ctx.getString(R.string.rag_power_saving_vivo)
        OemBrand.SAMSUNG -> ctx.getString(R.string.rag_power_saving_samsung)
        OemBrand.MEIZU -> ctx.getString(R.string.rag_power_saving_meizu)
        OemBrand.OTHER -> ctx.getString(R.string.rag_power_saving_other)
    }
}

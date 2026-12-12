package io.github.simon1uo.autopilot.engine

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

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
        val brand = detectBrand()
        val items = mutableListOf<CheckItem>()

        // —— 可查项：真实状态 ——
        if (Permissions.isRelevant(ctx, Permissions.Perm.EXACT_ALARM)) {
            val ok = Permissions.isGranted(ctx, Permissions.Perm.EXACT_ALARM)
            items += CheckItem(
                key = "exact_alarm",
                title = "精确闹钟",
                status = if (ok) Status.OK else Status.NEED_ACTION,
                desc = if (ok) "已授予，定时任务可准时触发" else "未授予，系统可能延迟触发；请在「闹钟和提醒」中允许",
            )
        }

        val batteryOk = Permissions.isGranted(ctx, Permissions.Perm.BATTERY_OPT)
        items += CheckItem(
            key = "battery",
            title = "电池优化白名单",
            status = if (batteryOk) Status.OK else Status.NEED_ACTION,
            desc = if (batteryOk) "已忽略电池优化，后台更稳定" else "未加入白名单，后台任务可能被清理；建议设为「不优化」",
        )

        if (Permissions.isRelevant(ctx, Permissions.Perm.POST_NOTIF)) {
            val ok = Permissions.isGranted(ctx, Permissions.Perm.POST_NOTIF)
            items += CheckItem(
                key = "notif",
                title = "通知权限",
                status = if (ok) Status.OK else Status.NEED_ACTION,
                desc = if (ok) "可正常发送任务提醒与常驻通知" else "通知被关闭，任务提醒与服务通知将不可见",
            )
        }

        notificationChannelState(ctx)?.let { (status, desc) ->
            items += CheckItem("notif_channel", "通知渠道", status, desc)
        }

        val overlayOk = Permissions.isGranted(ctx, Permissions.Perm.OVERLAY)
        items += CheckItem(
            key = "overlay",
            title = "悬浮窗权限",
            status = if (overlayOk) Status.OK else Status.NEED_ACTION,
            desc = if (overlayOk) "已授权，有助于后台唤醒并打开 App" else "未授权，Android 10+ 从后台打开 App 可能被拦截",
        )

        // —— 厂商私有项：无法检测，统一 UNKNOWN + 引导 ——
        items += CheckItem("autostart", "自启动", Status.UNKNOWN, autostartPath(brand))
        when (brand) {
            OemBrand.XIAOMI -> {
                items += CheckItem("background_popup", "后台弹出界面", Status.UNKNOWN, backgroundPopupPath())
                items += CheckItem("persistent_notif", "常驻通知", Status.UNKNOWN, persistentNotifPath())
                items += CheckItem("associate_start", "关联启动", Status.UNKNOWN, associateStartPath(brand))
            }
            OemBrand.HUAWEI, OemBrand.HONOR, OemBrand.OPPO, OemBrand.VIVO ->
                items += CheckItem("associate_start", "关联启动", Status.UNKNOWN, associateStartPath(brand))
            else -> Unit // 三星/魅族/未知机型：自启动 + 省电策略即可
        }
        items += CheckItem("power_saving", "省电策略 / 后台运行", Status.UNKNOWN, powerSavingPath(brand))

        return items
    }

    /**
     * 读取通知渠道状态：通知被系统关闭或「任务通知 / 任务执行」渠道 importance==NONE → NEED_ACTION。
     * 渠道尚未创建视为正常（首次发通知时才创建）。
     */
    private fun notificationChannelState(ctx: Context): Pair<Status, String>? {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return null
        if (!nm.areNotificationsEnabled())
            return Status.NEED_ACTION to "系统已关闭应用通知，任务提醒无法送达"
        val blocked = listOf("autopilot_task", "autopilot_run")
            .mapNotNull { nm.getNotificationChannel(it) }
            .any { it.importance == NotificationManager.IMPORTANCE_NONE }
        return if (blocked)
            Status.NEED_ACTION to "「任务通知 / 任务执行」渠道被关闭或静音，请在通知设置中恢复"
        else
            Status.OK to "通知渠道正常，未被静音或关闭"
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

    private fun autostartPath(brand: OemBrand): String = when (brand) {
        OemBrand.XIAOMI -> "MIUI/HyperOS：设置 → 应用设置 → 应用管理 → AutoPilot → 自启动 → 允许（无法检测，需手动确认）"
        OemBrand.HUAWEI, OemBrand.HONOR -> "EMUI/MagicOS：设置 → 应用 → 应用启动管理 → AutoPilot → 允许自启动与后台活动（无法检测，需手动确认）"
        OemBrand.OPPO -> "ColorOS/realme UI：设置 → 应用管理 → AutoPilot → 自启动 → 允许（无法检测，需手动确认）"
        OemBrand.VIVO -> "OriginOS/Funtouch：设置 → 应用与权限 → 权限管理 → 自启动 → 允许（无法检测，需手动确认）"
        OemBrand.SAMSUNG -> "One UI：设置 → 应用 → AutoPilot → 电池 → 允许后台活动（无法检测，需手动确认）"
        OemBrand.MEIZU -> "Flyme：设置 → 应用管理 → AutoPilot → 权限 → 自启动 → 允许（无法检测，需手动确认）"
        OemBrand.OTHER -> "在系统设置的「应用管理 / 电池」中允许 AutoPilot 自启动与后台运行（无法检测，需手动确认）"
    }

    private fun backgroundPopupPath(): String =
        "MIUI/HyperOS：设置 → 应用设置 → 应用管理 → AutoPilot → 权限 → 其他权限 → 后台弹出界面 → 允许（无公开接口，需手动确认）"

    private fun persistentNotifPath(): String =
        "MIUI/HyperOS：设置 → 应用设置 → 应用管理 → AutoPilot → 权限 → 其他权限 → 常驻通知 → 允许（无法检测，需手动确认）"

    private fun associateStartPath(brand: OemBrand): String = when (brand) {
        OemBrand.XIAOMI -> "MIUI/HyperOS：设置 → 应用设置 → 应用管理 → AutoPilot → 权限 → 其他权限 → 关联启动 → 允许（无法检测，需手动确认）"
        OemBrand.HUAWEI, OemBrand.HONOR -> "在「应用启动管理」中允许 AutoPilot 关联启动 / 后台活动（无法检测，需手动确认）"
        OemBrand.OPPO -> "ColorOS：允许 AutoPilot 关联启动 / 后台运行（无法检测，需手动确认）"
        OemBrand.VIVO -> "OriginOS：允许 AutoPilot 关联启动 / 后台运行（无法检测，需手动确认）"
        else -> "允许 AutoPilot 关联启动 / 后台拉起其他应用（无法检测，需手动确认）"
    }

    private fun powerSavingPath(brand: OemBrand): String = when (brand) {
        OemBrand.XIAOMI -> "MIUI/HyperOS：设置 → 应用设置 → 应用管理 → AutoPilot → 省电策略 → 无限制（无法检测，需手动确认）"
        OemBrand.HUAWEI, OemBrand.HONOR -> "设置 → 电池 → 应用耗电管理 → AutoPilot → 允许后台活动（无法检测，需手动确认）"
        OemBrand.OPPO -> "设置 → 电池 → 应用耗电管理 → AutoPilot → 允许后台运行（无法检测，需手动确认）"
        OemBrand.VIVO -> "设置 → 电池 → 后台高耗电 → AutoPilot → 允许（无法检测，需手动确认）"
        OemBrand.SAMSUNG -> "设置 → 电池 → 后台使用限制 → 从「休眠应用」中移除 AutoPilot（无法检测，需手动确认）"
        OemBrand.MEIZU -> "设置 → 电量管理 → 待机耗电管理 → AutoPilot → 允许后台运行（无法检测，需手动确认）"
        OemBrand.OTHER -> "将电池策略设为「无限制 / 允许后台活动」，避免 Doze 清理（无法检测，需手动确认）"
    }
}

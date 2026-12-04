package io.github.simon1uo.autopilot.engine

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.model.StepStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

internal data class ActionResult(
    val status: StepStatus = StepStatus.SUCCESS,
    val detail: String = "",
    val retryable: Boolean = status == StepStatus.FAILED,
)

class WakeTrampolineActivity : Activity() {
    private var token: String? = null
    private var dismissing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        prepare(intent)
        if (hasWindowFocus()) proceed()
    }

    @Suppress("DEPRECATION")
    private fun prepare(intent: Intent) {
        token = intent.getStringExtra(EXTRA_TOKEN)
        dismissing = false
        val request = token?.let(requests::get) ?: run { finish(); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        request.activity = this
        AppLogger(this).info(TAG, "Trampoline created, target=${request.target?.component ?: request.target?.`package`}")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) proceed()
    }

    private fun proceed() {
        val id = token ?: return
        val request = requests[id] ?: run { finish(); return }
        val keyguard = getSystemService(KeyguardManager::class.java)
        when {
            keyguard.isDeviceLocked -> complete(id, lockedResult)
            keyguard.isKeyguardLocked && !dismissing -> {
                dismissing = true
                keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = launchOrFinish(id, request)
                    override fun onDismissCancelled() = complete(id, ActionResult(StepStatus.RESTRICTED, "滑动锁屏解除已取消"))
                    override fun onDismissError() = complete(id, ActionResult(StepStatus.RESTRICTED, "系统未能解除滑动锁屏"))
                })
            }
            !keyguard.isKeyguardLocked -> launchOrFinish(id, request)
        }
    }

    private fun launchOrFinish(id: String, request: Request) {
        if (isFinishing || token != id || requests[id] !== request || request.result.isCompleted) return
        if (getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            complete(id, lockedResult)
            return
        }
        val target = request.target
        val result = if (target == null) {
            if (getSystemService(PowerManager::class.java).isInteractive) ActionResult(detail = "屏幕已点亮")
            else ActionResult(StepStatus.FAILED, "屏幕尚未进入交互状态")
        } else try {
            startActivity(target)
            ActionResult(detail = "启动请求已提交给系统")
        } catch (e: SecurityException) {
            ActionResult(StepStatus.RESTRICTED, "系统拒绝启动目标 App：${e.message}")
        } catch (e: RuntimeException) {
            ActionResult(StepStatus.FAILED, "目标 App 启动失败：${e.message}")
        }
        complete(id, result)
    }

    private fun complete(id: String, result: ActionResult) {
        if (token != id) return
        requests[id]?.result?.complete(result)
        val logger = AppLogger(this)
        if (result.status == StepStatus.SUCCESS) logger.info(TAG, result.detail) else logger.warn(TAG, result.detail)
        finish()
    }

    private class Request(val target: Intent?) {
        val result = CompletableDeferred<ActionResult>()
        var activity: WakeTrampolineActivity? = null
    }

    companion object {
        private const val TAG = "WakeTrampoline"
        private const val EXTRA_TOKEN = "token"
        private val requests = mutableMapOf<String, Request>()
        internal val lockedResult = ActionResult(StepStatus.RESTRICTED,
            "设备处于强锁屏状态，后台启动外部 App 可能受阻，请手动解锁")

        internal suspend fun run(ctx: Context, holdSeconds: Int, target: Intent? = null): ActionResult =
            withContext(Dispatchers.Main.immediate) {
                val id = UUID.randomUUID().toString()
                val request = Request(target)
                requests[id] = request
                try {
                    ctx.startActivity(Intent(ctx, WakeTrampolineActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(EXTRA_TOKEN, id))
                    withTimeoutOrNull(holdSeconds.coerceIn(1, 60) * 1000L) { request.result.await() }
                        ?: ActionResult(StepStatus.RESTRICTED,
                            if (Permissions.isGranted(ctx, Permissions.Perm.OVERLAY))
                                "唤醒跳板未进入前台，系统可能限制了后台启动"
                            else "唤醒跳板未进入前台，缺少悬浮窗权限或系统限制了后台启动",
                            retryable = true)
                } catch (e: SecurityException) {
                    ActionResult(StepStatus.RESTRICTED, "系统拒绝启动唤醒跳板：${e.message}")
                } finally {
                    requests.remove(id)
                    request.activity?.takeIf { it.token == id && !it.isFinishing }?.finish()
                }
            }
    }
}

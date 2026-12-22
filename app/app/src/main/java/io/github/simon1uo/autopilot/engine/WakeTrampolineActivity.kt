package io.github.simon1uo.autopilot.engine

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.historyTextOf
import io.github.simon1uo.autopilot.model.HistoryText
import io.github.simon1uo.autopilot.model.StepStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

internal data class ActionResult(
    val status: StepStatus = StepStatus.SUCCESS,
    val detail: String = "",
    val detailText: HistoryText? = null,
    val retryable: Boolean = status == StepStatus.FAILED,
)

class WakeTrampolineActivity : Activity() {
    private var token: String? = null
    private var dismissing = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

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
            keyguard.isDeviceLocked -> complete(id, lockedResult(this))
            keyguard.isKeyguardLocked && !dismissing -> {
                dismissing = true
                keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = launchOrFinish(id, request)
                    override fun onDismissCancelled() = complete(id, ActionResult(StepStatus.RESTRICTED, getString(R.string.core_wake_dismiss_cancelled), historyTextOf(this@WakeTrampolineActivity, R.string.core_wake_dismiss_cancelled)))
                    override fun onDismissError() = complete(id, ActionResult(StepStatus.RESTRICTED, getString(R.string.core_wake_dismiss_error), historyTextOf(this@WakeTrampolineActivity, R.string.core_wake_dismiss_error)))
                })
            }
            !keyguard.isKeyguardLocked -> launchOrFinish(id, request)
        }
    }

    private fun launchOrFinish(id: String, request: Request) {
        if (isFinishing || token != id || requests[id] !== request || request.result.isCompleted) return
        if (getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            complete(id, lockedResult(this))
            return
        }
        val target = request.target
        val result = if (target == null) {
            if (getSystemService(PowerManager::class.java).isInteractive) ActionResult(detail = getString(R.string.core_screen_already_on), detailText = historyTextOf(this, R.string.core_screen_already_on))
            else ActionResult(StepStatus.FAILED, getString(R.string.core_wake_screen_not_interactive), historyTextOf(this, R.string.core_wake_screen_not_interactive))
        } else try {
            startActivity(target)
            ActionResult(detail = getString(R.string.core_wake_launch_submitted), detailText = historyTextOf(this, R.string.core_wake_launch_submitted))
        } catch (e: SecurityException) {
            ActionResult(StepStatus.RESTRICTED, getString(R.string.core_wake_launch_denied, e.message), historyTextOf(this, R.string.core_wake_launch_denied, e.message))
        } catch (e: RuntimeException) {
            ActionResult(StepStatus.FAILED, getString(R.string.core_wake_launch_failed, e.message), historyTextOf(this, R.string.core_wake_launch_failed, e.message))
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
        internal fun lockedResult(ctx: Context) = ActionResult(
            StepStatus.RESTRICTED,
            ctx.getString(R.string.core_wake_locked),
            historyTextOf(ctx, R.string.core_wake_locked),
        )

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
                        ?: ActionResult(
                            StepStatus.RESTRICTED,
                            if (Permissions.isGranted(ctx, Permissions.Perm.OVERLAY))
                                ctx.getString(R.string.core_wake_not_foreground_overlay)
                            else ctx.getString(R.string.core_wake_not_foreground),
                            detailText = if (Permissions.isGranted(ctx, Permissions.Perm.OVERLAY))
                                historyTextOf(ctx, R.string.core_wake_not_foreground_overlay)
                            else historyTextOf(ctx, R.string.core_wake_not_foreground),
                            retryable = true,
                        )
                } catch (e: SecurityException) {
                    ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_wake_trampoline_denied, e.message), historyTextOf(ctx, R.string.core_wake_trampoline_denied, e.message))
                } finally {
                    requests.remove(id)
                    request.activity?.takeIf { it.token == id && !it.isFinishing }?.finish()
                }
            }
    }
}

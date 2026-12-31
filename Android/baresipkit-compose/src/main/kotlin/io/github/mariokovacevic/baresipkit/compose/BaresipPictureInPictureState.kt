package io.github.mariokovacevic.baresipkit.compose

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import android.util.Rational
import android.util.Size
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import io.github.mariokovacevic.baresipkit.video.BaresipVideoView
import kotlinx.coroutines.launch
import java.util.UUID

@Stable
public class BaresipPictureInPictureState internal constructor(
    private val activity: ComponentActivity?,
) {
    private var supported by mutableStateOf(
        activity?.packageManager?.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) == true,
    )
    private var enabled by mutableStateOf(false)

    public var isActive: Boolean by mutableStateOf(activity.isInWindow())
        private set

    public val isAvailable: Boolean
        get() = supported && enabled

    private val actionName = "io.github.mariokovacevic.baresipkit.compose.PIP.${UUID.randomUUID()}"
    private var startsAutomatically = true
    private var muted = false
    private var onToggleMute: () -> Unit = {}
    private var onHangUp: () -> Unit = {}
    private var view: BaresipVideoView? = null

    private val modeChanged =
        Consumer<PictureInPictureModeChangedInfo> { info -> isActive = info.isInPictureInPictureMode }

    private val focusChanged =
        ViewTreeObserver.OnWindowFocusChangeListener { isActive = activity.isInWindow() }

    private val leaveHint =
        Runnable { if (startsAutomatically && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) enter() }

    private val layoutChanged =
        View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
                isActive = activity.isInWindow()
                apply()
            }
        }

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.getIntExtra(EXTRA_CONTROL, 0)) {
                    CONTROL_MUTE -> onToggleMute()
                    CONTROL_HANG_UP -> onHangUp()
                }
            }
        }

    public fun attach(view: BaresipVideoView) {
        if (this.view === view) return
        releaseView()
        this.view = view
        view.onVideoSize = { apply() }
        view.addOnLayoutChangeListener(layoutChanged)
        apply()
    }

    public fun enter(): Boolean {
        val activity = activity ?: return false
        if (!isAvailable) return false
        return try {
            activity.enterPictureInPictureMode(params(activity))
        } catch (error: IllegalStateException) {
            unsupported(error)
            false
        }
    }

    internal fun update(
        enabled: Boolean,
        muted: Boolean,
        startsAutomatically: Boolean,
        onToggleMute: () -> Unit,
        onHangUp: () -> Unit,
    ) {
        this.onToggleMute = onToggleMute
        this.onHangUp = onHangUp
        if (this.enabled == enabled && this.muted == muted && this.startsAutomatically == startsAutomatically) return
        this.enabled = enabled
        this.muted = muted
        this.startsAutomatically = startsAutomatically
        apply()
    }

    internal fun open() {
        val activity = activity ?: return
        activity.addOnPictureInPictureModeChangedListener(modeChanged)
        activity.addOnUserLeaveHintListener(leaveHint)
        val observer = activity.window.decorView.viewTreeObserver
        observer.addOnWindowFocusChangeListener(focusChanged)
        ContextCompat.registerReceiver(activity, receiver, IntentFilter(actionName), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    internal fun close() {
        val activity = activity ?: return
        activity.removeOnPictureInPictureModeChangedListener(modeChanged)
        activity.removeOnUserLeaveHintListener(leaveHint)
        val observer = activity.window.decorView.viewTreeObserver
        observer.removeOnWindowFocusChangeListener(focusChanged)
        activity.unregisterReceiver(receiver)
        enabled = false
        apply()
        releaseView()
        val resumed = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (activity.isChangingConfigurations || (resumed && !activity.isInPictureInPictureMode)) return
        activity.leaveWindow(LEAVE_ATTEMPTS)
    }

    private fun releaseView() {
        view?.onVideoSize = null
        view?.removeOnLayoutChangeListener(layoutChanged)
        view = null
    }

    private fun apply() {
        val activity = activity ?: return
        if (!supported) return
        try {
            activity.setPictureInPictureParams(params(activity))
        } catch (error: IllegalStateException) {
            unsupported(error)
        }
    }

    private fun unsupported(error: IllegalStateException) {
        supported = false
        Log.e(TAG, "picture in picture is not available; does the activity set android:supportsPictureInPicture?", error)
    }

    private fun params(activity: ComponentActivity): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder().setActions(actions(activity))
        val size = view?.videoSize
        size?.let { PictureInPictureGeometry.ratio(it.width, it.height) }?.let {
            builder.setAspectRatio(Rational(it.width, it.height))
        }
        if (!isActive) sourceRect(size)?.let { builder.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(startsAutomatically && isAvailable)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun sourceRect(size: Size?): Rect? {
        val view = view ?: return null
        val visible = Rect()
        if (!view.getGlobalVisibleRect(visible)) return null
        if (size == null || view.scaleMode == BaresipVideoView.ScaleMode.FILL) return visible
        val bounds = PictureInPictureGeometry.Bounds(visible.left, visible.top, visible.right, visible.bottom)
        val fitted = PictureInPictureGeometry.fitted(bounds, size.width, size.height)
        return Rect(fitted.left, fitted.top, fitted.right, fitted.bottom)
    }

    private fun actions(activity: ComponentActivity): List<RemoteAction> {
        val mute =
            if (muted) {
                action(activity, CONTROL_MUTE, R.drawable.baresipkit_mic_off, R.string.baresipkit_pip_unmute)
            } else {
                action(activity, CONTROL_MUTE, R.drawable.baresipkit_mic, R.string.baresipkit_pip_mute)
            }
        val hangUp = action(activity, CONTROL_HANG_UP, R.drawable.baresipkit_hang_up, R.string.baresipkit_pip_hang_up)
        return listOf(mute, hangUp)
    }

    private fun action(
        activity: ComponentActivity,
        control: Int,
        icon: Int,
        label: Int,
    ): RemoteAction {
        val intent = Intent(actionName).setPackage(activity.packageName).putExtra(EXTRA_CONTROL, control)
        val pending =
            PendingIntent.getBroadcast(
                activity,
                control,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val text = activity.getString(label)
        return RemoteAction(Icon.createWithResource(activity, icon), text, text, pending)
    }

    private companion object {
        const val TAG = "BaresipPip"
        const val EXTRA_CONTROL = "control"
        const val CONTROL_MUTE = 1
        const val CONTROL_HANG_UP = 2
    }
}

@Composable
public fun rememberBaresipPictureInPicture(
    enabled: Boolean,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onHangUp: () -> Unit,
    startsAutomatically: Boolean = true,
): BaresipPictureInPictureState {
    val context = LocalContext.current
    val state = remember(context) { BaresipPictureInPictureState(context.componentActivity()) }
    DisposableEffect(state) {
        state.open()
        onDispose { state.close() }
    }
    SideEffect { state.update(enabled, muted, startsAutomatically, onToggleMute, onHangUp) }
    return state
}

@Composable
public fun rememberBaresipPictureInPicture(
    call: BaresipPhoneCall,
    startsAutomatically: Boolean = true,
): BaresipPictureInPictureState {
    val scope = rememberCoroutineScope()
    return rememberBaresipPictureInPicture(
        enabled = call.isReceivingVideo,
        muted = call.isMuted,
        onToggleMute = { scope.launch { runCatching { call.setMuted(!call.isMuted) } } },
        onHangUp = { scope.launch { runCatching { call.hangUp() } } },
        startsAutomatically = startsAutomatically,
    )
}

private const val LEAVE_ATTEMPTS = 30
private const val LEAVE_INTERVAL_MILLIS = 100L

private fun ComponentActivity.leaveWindow(attempts: Int) {
    if (isFinishing || isDestroyed) return
    if (isInWindow()) {
        moveTaskToBack(false)
    } else if (attempts > 0) {
        window.decorView.postDelayed({ leaveWindow(attempts - 1) }, LEAVE_INTERVAL_MILLIS)
    }
}

private fun ComponentActivity?.isInWindow(): Boolean = this != null && isInPictureInPictureMode && !hasWindowFocus() && !fillsTheScreen()

private fun ComponentActivity.fillsTheScreen(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    val window = window.decorView
    val screen = display?.mode ?: return false
    return PictureInPictureGeometry.fills(window.width, window.height, screen.physicalWidth, screen.physicalHeight)
}

private tailrec fun Context.componentActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.componentActivity()
        else -> null
    }

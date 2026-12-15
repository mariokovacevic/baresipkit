package io.github.mariokovacevic.baresipkit.sample.model

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import io.github.mariokovacevic.baresipkit.BaresipAccountConfiguration
import io.github.mariokovacevic.baresipkit.BaresipConfiguration
import io.github.mariokovacevic.baresipkit.telecom.BaresipTelecomConfiguration

interface AppProfile {
    fun configure(configuration: BaresipConfiguration): BaresipConfiguration = configuration

    fun configure(account: BaresipAccountConfiguration): BaresipAccountConfiguration = account

    fun configure(telecom: BaresipTelecomConfiguration): BaresipTelecomConfiguration = telecom

    fun pushAppId(context: Context): String = context.packageName

    /** The push platform sent as `pn-type`. */
    fun pushPlatform(): String = "firebase"

    /**
     * Whether a push message without a call in `BaresipPushCall`'s keys still wakes the engine, for
     * servers that send a silent push and then the INVITE.
     */
    fun wakesOnPush(data: Map<String, String>): Boolean = false

    /** Called once from `Application.onCreate`, for example to get a push token and hand it to [push]. */
    fun start(
        application: Application,
        push: PushReceiver,
    ) {}

    fun accountSection(): (@Composable (CallModel) -> Unit)? = null

    companion object {
        const val LOCAL_CLASS = "io.github.mariokovacevic.baresipkit.sample.local.LocalAppProfile"

        fun load(onError: (Throwable) -> Unit = {}): AppProfile {
            val type =
                try {
                    Class.forName(LOCAL_CLASS)
                } catch (_: ClassNotFoundException) {
                    return DefaultAppProfile
                }
            return try {
                type.getDeclaredConstructor().newInstance() as AppProfile
            } catch (error: Throwable) {
                onError(error)
                DefaultAppProfile
            }
        }
    }
}

object DefaultAppProfile : AppProfile

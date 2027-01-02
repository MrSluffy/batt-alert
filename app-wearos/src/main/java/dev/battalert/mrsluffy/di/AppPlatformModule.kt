package dev.battalert.mrsluffy.di

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.battalert.mrsluffy.MainActivity
import dev.battalert.mrsluffy.platform.notification.BatteryNotificationManager
import dev.battalert.mrsluffy.platform.notification.NotificationIntentFactory
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WearNotificationIntentFactory @Inject constructor(
    @param: ApplicationContext private val context: Context,
) : NotificationIntentFactory {

    override fun deviceDetailsIntent(deviceId: String): PendingIntent {
        val intent = Intent(
            Intent.ACTION_VIEW,
            "${BatteryNotificationManager.DEEP_LINK_DEVICE}$deviceId".toUri(),
            context,
            MainActivity::class.java,
        ).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            deviceId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
    override fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppPlatformModule {
    @Binds
    abstract fun bindNotificationIntentFactory(impl: WearNotificationIntentFactory): NotificationIntentFactory
}

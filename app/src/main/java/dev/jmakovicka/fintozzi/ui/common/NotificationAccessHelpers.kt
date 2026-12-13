package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.jmakovicka.fintozzi.data.notification.FintozziNotificationListenerService

/**
 * Tracks whether Android Notification Access is granted for Fintozzi, refreshing on `ON_RESUME`
 * and requesting a listener rebind if access is granted while the listener is disconnected.
 */
@Composable
fun rememberNotificationAccessGranted(): Boolean {
    val context = LocalContext.current
    var isAccessGranted by remember {
        mutableStateOf(FintozziNotificationListenerService.isAccessGranted(context))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = FintozziNotificationListenerService.isAccessGranted(context)
        isAccessGranted = granted
        if (granted) {
            FintozziNotificationListenerService.requestRebindIfGranted(context)
        }
    }

    return isAccessGranted
}

package ru.vox.assistant.data.mediacleanup

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import ru.vox.core.debug.VoxDebugLog

/**
 * Minimal notification listener so [android.media.session.MediaSessionManager]
 * can enumerate active media sessions for Explorer/Scenarios cleanup.
 * Does not post, alter, or cancel notifications.
 */
class VoxMediaNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        VoxDebugLog.i(TAG, "listener connected")
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        VoxDebugLog.i(TAG, "listener disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = Unit

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = Unit

    companion object {
        @Volatile
        var instance: VoxMediaNotificationListener? = null
            private set

        private const val TAG = "VoxMediaNL"
    }
}

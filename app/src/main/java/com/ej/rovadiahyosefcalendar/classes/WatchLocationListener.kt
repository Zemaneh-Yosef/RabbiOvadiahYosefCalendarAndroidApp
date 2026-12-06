package com.ej.rovadiahyosefcalendar.classes

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import java.nio.charset.StandardCharsets

/** A watch a few km from the phone's place asks for the times at its own place: [WatchZmanimSync.answerWatch]. */
class WatchLocationListener : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path.trimStart('/') == WatchZmanimSync.PATH_WATCH_LOCATION) {
            WatchZmanimSync.answerWatch(this, messageEvent.sourceNodeId, String(messageEvent.data, StandardCharsets.UTF_8))
        }
    }
}

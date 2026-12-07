package com.carunit.home;

import android.service.notification.NotificationListenerService;

/**
 * Present only so Android lets the home screen see which app is playing music
 * (MediaSessionManager.getActiveSessions needs an enabled listener). It reads nothing itself.
 */
public class MediaListener extends NotificationListenerService {
}

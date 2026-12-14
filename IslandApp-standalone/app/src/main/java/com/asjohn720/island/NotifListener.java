package com.asjohn720.island;

import android.service.notification.NotificationListenerService;

/**
 * Empty on purpose. Android only lets an app list the playing media sessions
 * when it holds "notification access", so this service exists to hold it.
 */
public class NotifListener extends NotificationListenerService {
}

package com.mt8163.launcher;

import android.service.notification.NotificationListenerService;

/** Android requires notification-listener access to discover other apps' media sessions.
 *  No notification contents are read, stored or transmitted. */
public final class MediaAccessService extends NotificationListenerService {}

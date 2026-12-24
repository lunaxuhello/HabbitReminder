package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.net.Uri;

/** System alarms wake the app for notifications only. SQLite is the authority for elapsed time. */
final class ChainTimer {
  static final String TICK = "chain.tick", BACKUP = "chain.backup";
  static final int RUNNING = -2, ALERT = -3;
  private static final String CHANNEL = "chain_timer";
  private final Reminders r;

  ChainTimer(Reminders reminders) {
    r = reminders;
  }

  private PendingIntent alarm(String action) {
    Intent i = new Intent(r.c, ReminderReceiver.class).setAction(action);
    return PendingIntent.getBroadcast(r.c, 0, i, PendingIntent.FLAG_IMMUTABLE);
  }

  void sync() {
    PendingIntent tick = alarm(TICK), backup = alarm(BACKUP);
    r.am.cancel(tick);
    r.am.cancel(backup);
    Chain.Session session = r.db.chains.session();
    if (session == null) {
      r.nm.cancel(RUNNING);
      r.nm.cancel(ALERT);
      return;
    }
    Chain.Moment now = Chain.Moment.now(r.c);
    long left = session.remaining(now);
    long warning = session.booking() ? Math.min(60000, session.budget() / 4) : 0;
    boolean warn = warning > 0 && left > 0 && left <= warning;
    if (!session.paused() && left > 0) {
      long when = now.elapsed() + left - (warn ? 0 : warning);
      schedule(when, tick, backup);
    }
    if (!r.nm.areNotificationsEnabled()) return;
    Chain c = r.db.chains.find(session.chainId());
    if (c == null) return;
    boolean alert = left == 0 || warn;
    boolean counting =
        left == 0 && !session.booking() && !session.paused() && !c.plan().stopAtEnd();
    r.nm.cancel(alert ? RUNNING : ALERT);
    String key = warn ? "chain.warned" : "chain.ended";
    if (alert && r.prefs.getLong(key, 0) == session.id()) return;

    NotificationChannel live =
        new NotificationChannel(CHANNEL, "链条计时", NotificationManager.IMPORTANCE_LOW);
    live.setSound(null, null);
    live.enableVibration(false);
    r.nm.createNotificationChannel(live);
    String channel = alert ? r.quiet(now.wall()) ? Reminders.SILENT : Reminders.NORMAL : CHANNEL;
    Intent open = ChainActivity.intent(r.c, c.id()).setData(Uri.parse("keepit://chain/" + c.id()));
    PendingIntent tap =
        PendingIntent.getActivity(
            r.c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    String body =
        session.paused()
            ? "计时已暂停，点此继续专注"
            : left == 0
                ? session.booking()
                    ? "预约已超时，点此处理"
                    : counting ? "时间到，计时仍在继续，点此确认接环" : "时间到，点此确认接环"
                : warn ? "预约快到时了，点此开始专注" : session.booking() ? "点此开始专注" : "专注中，点此返回";
    Notification.Builder note =
        new Notification.Builder(r.c, channel)
            .setSmallIcon(R.drawable.ic_link)
            .setContentIntent(tap)
            .setContentTitle(c.plan().name())
            .setContentText(body)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setOnlyAlertOnce(!alert)
            .setOngoing((left > 0 && !session.paused()) || counting)
            .setAutoCancel(!counting && (alert || session.paused()));
    if (left > 0 && !session.paused())
      note.setWhen(now.wall() + left)
          .setShowWhen(true)
          .setUsesChronometer(true)
          .setChronometerCountDown(true)
          .setTimeoutAfter(left + 1000);
    else if (counting)
      note.setWhen(now.wall() - session.overtime(now))
          .setShowWhen(true)
          .setUsesChronometer(true)
          .setChronometerCountDown(false);
    try {
      r.nm.notify(alert ? ALERT : RUNNING, note.build());
      if (alert) r.prefs.edit().putLong(key, session.id()).apply();
    } catch (SecurityException ignored) {
      // Notification access can be revoked mid-session. It never affects the timer.
    }
  }

  private void schedule(long when, PendingIntent tick, PendingIntent backup) {
    int type = AlarmManager.ELAPSED_REALTIME_WAKEUP;
    if (r.exact()) {
      try {
        r.am.setExactAndAllowWhileIdle(type, when, tick);
        r.am.setAndAllowWhileIdle(type, when + 60000, backup);
        return;
      } catch (SecurityException ignored) {
        // Use the existing inexact alarm fallback on Android 12+.
      }
    }
    r.am.setAndAllowWhileIdle(type, when, tick);
  }
}

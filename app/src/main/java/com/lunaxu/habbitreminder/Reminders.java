package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.Build;
import java.time.*;

final class Reminders {
  static final String NORMAL = "gentle",
      STRONG = "urgent",
      FINAL = "final",
      ALARM = "alarm",
      SILENT = "silent";
  final Context c;
  final Store db;
  final AlarmManager am;
  final NotificationManager nm;
  final SharedPreferences prefs;
  final ZoneId zone = ZoneId.systemDefault();

  Reminders(Context context) {
    c = context.getApplicationContext();
    db = Store.get(c);
    am = c.getSystemService(AlarmManager.class);
    nm = c.getSystemService(NotificationManager.class);
    prefs = c.getSharedPreferences("settings", 0);
    channels();
  }

  private void channels() {
    NotificationChannel first =
        new NotificationChannel(NORMAL, "日常提醒", NotificationManager.IMPORTANCE_DEFAULT);
    NotificationChannel strong =
        new NotificationChannel(STRONG, "加强提醒", NotificationManager.IMPORTANCE_HIGH);
    strong.setVibrationPattern(new long[] {0, 350, 180, 350, 180, 450});
    NotificationChannel last =
        new NotificationChannel(FINAL, "持续未回应", NotificationManager.IMPORTANCE_HIGH);
    last.setVibrationPattern(new long[] {0, 550, 150, 550, 150, 600, 150, 700});
    NotificationChannel alarm =
        new NotificationChannel(ALARM, "闹钟提醒", NotificationManager.IMPORTANCE_HIGH);
    alarm.setVibrationPattern(new long[] {0, 750, 250, 750, 250, 750});
    alarm.setSound(
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
        new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
    NotificationChannel silent =
        new NotificationChannel(SILENT, "安静时段", NotificationManager.IMPORTANCE_LOW);
    silent.setSound(null, null);
    silent.enableVibration(false);
    nm.createNotificationChannels(java.util.Arrays.asList(first, strong, last, alarm, silent));
  }

  boolean exact() {
    return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
  }

  boolean fullscreen() {
    return Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent();
  }

  boolean quiet(long at) {
    int m = Habit.minute(Instant.ofEpochMilli(at).atZone(zone).toLocalTime());
    return prefs.getBoolean("quiet", false)
        && Habit.quiet(m, prefs.getInt("start", 1320), prefs.getInt("end", 420));
  }

  private PendingIntent broadcast(Habit h, String action) {
    boolean tick = action.startsWith("tick");
    Intent i =
        new Intent(c, ReminderReceiver.class)
            .setAction(action)
            .setData(Uri.parse("habit://event/" + h.id + "/" + (tick ? 0 : h.slot)))
            .putExtra("id", h.id)
            .putExtra("slot", h.slot);
    return PendingIntent.getBroadcast(
        c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  void cancel(Habit h) {
    am.cancel(broadcast(h, "tick"));
    am.cancel(broadcast(h, "tickBackup"));
    nm.cancel((int) h.id);
  }

  private boolean loud(Habit h) {
    return h.alarm && h.stage == h.retries && h.trigger < h.expires(zone);
  }

  void schedule(Habit h) {
    if (!h.enabled) return;
    PendingIntent tick = broadcast(h, "tick");
    PendingIntent backup = broadcast(h, "tickBackup");
    am.cancel(backup);
    if (exact()) {
      try {
        if (loud(h) && !quiet(h.trigger)) {
          PendingIntent show =
              PendingIntent.getActivity(
                  c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
          am.setAlarmClock(new AlarmManager.AlarmClockInfo(h.trigger, show), tick);
        } else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, h.trigger, tick);
        // Revoking exact-alarm access removes exact alarms and kills the process.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, h.trigger + 60000, backup);
        return;
      } catch (SecurityException ignored) {
        /* permission can change during scheduling */
      }
    }
    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, h.trigger, tick);
  }

  private long next(Habit h, long from, long after) {
    return h.next(from, after, zone, k -> db.status(h.id, k) != 0);
  }

  void reset(Habit h) {
    if (h.id != 0) cancel(h);
    h.move(next(h, System.currentTimeMillis(), -1), zone);
    db.save(h);
    schedule(h);
  }

  void restore(boolean clockChanged) {
    new ChainTimer(this).sync();
    long now = System.currentTimeMillis();
    for (Habit h : db.all()) {
      if (!h.enabled) continue;
      if (clockChanged) {
        cancel(h);
        h.move(next(h, now, -1), zone);
        db.save(h);
      }
      tick(h, now);
    }
  }

  // All entry points run on the application's main thread. Re-read state for stale actions.
  void tick(Habit h, long now) {
    if (!h.enabled) return;
    if (h.trigger > now) {
      schedule(h);
      return;
    }
    if (now >= h.expires(zone) || db.status(h.id, h.slot) != 0) {
      cancel(h);
      if (db.status(h.id, h.slot) == 0) db.log(h, h.slot, Store.MISSED, "");
      h.move(next(h, now - 3 * 3600000L, h.slot), zone);
      while (now >= h.expires(zone)) {
        db.log(h, h.slot, Store.MISSED, "");
        h.move(next(h, now - 3 * 3600000L, h.slot), zone);
      }
    }
    if (h.trigger <= now && h.stage <= h.retries) {
      post(h, now);
      h.stage++;
      h.trigger =
          h.stage > h.retries
              ? h.expires(zone)
              : Math.min(h.expires(zone), now + h.interval * 60000L);
    }
    db.save(h);
    schedule(h);
  }

  boolean snooze(Habit h, long slot) {
    return snoozeAt(h, slot, System.currentTimeMillis());
  }

  boolean snoozeAt(Habit h, long slot, long now) {
    if (h == null || !h.enabled || h.slot != slot || h.snoozes >= 3) return false;
    long later = now + prefs.getInt("delay", 5) * 60000L;
    if (now < Habit.millis(slot, zone) || later >= h.expires(zone)) return false;
    h.snoozes++;
    h.stage = Math.max(0, h.stage - 1);
    h.trigger = later;
    cancel(h);
    db.save(h);
    schedule(h);
    return true;
  }

  boolean finish(long id, long slot, int status, String note) {
    Habit h = db.find(id);
    if (h == null
        || !h.enabled
        || !Habit.date(slot).equals(LocalDate.now())
        || !h.on(Habit.date(slot))
        || !h.times.contains((int) (slot % 1440))) return false;
    int existing = db.status(id, slot);
    if (existing == Store.DONE || existing == Store.SKIP) return false;
    db.log(h, slot, status, note);
    if (h.slot == slot) {
      cancel(h);
      h.move(next(h, System.currentTimeMillis(), slot), zone);
      db.save(h);
      schedule(h);
    }
    return true;
  }

  boolean canReopen(Store.Entry e) {
    if (e == null || e.status() == Store.MISSED || !Habit.date(e.slot()).equals(LocalDate.now()))
      return false;
    Habit h = db.find(e.id());
    return h != null
        && h.enabled
        && h.on(LocalDate.now())
        && h.times.contains((int) (e.slot() % 1440));
  }

  boolean reopen(Store.Entry e) {
    if (!canReopen(e) || !db.undo(e)) return false;
    Habit h = db.find(e.id());
    // Undoing an early check-in restores its alarm. Never displace an earlier pending reminder.
    if (h.slot > e.slot()) {
      long now = System.currentTimeMillis();
      h.move(e.slot(), zone);
      if (now >= h.expires(zone)) db.log(h, h.slot, Store.MISSED, "");
      else {
        cancel(h);
        if (h.trigger <= now) h.trigger = Math.min(h.expires(zone), now + 60000L);
        db.save(h);
        schedule(h);
      }
    }
    return true;
  }

  private void post(Habit h, long now) {
    if (!nm.areNotificationsEnabled()) return;
    boolean quiet = quiet(now);
    boolean alarm = loud(h) && !quiet;
    String channel =
        quiet ? SILENT : alarm ? ALARM : h.stage == 0 ? NORMAL : h.stage == 1 ? STRONG : FINAL;
    String detail = Habit.time(h.slot) + " · " + Habit.MODES[h.mode];
    if (h.stage > 0) detail += " · 尚未打卡，第 " + (h.stage + 1) + " 次提醒";
    Intent open = CheckInActivity.intent(c, h, h.slot).putExtra("alarm", alarm);
    PendingIntent content =
        PendingIntent.getActivity(
            c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    Notification.Builder b =
        new Notification.Builder(c, channel)
            .setSmallIcon(R.drawable.ic_circle_check)
            .setContentTitle(h.name)
            .setContentText(detail)
            .setContentIntent(content)
            .setShowWhen(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(h.expires(zone) - now)
            .setCategory(alarm ? Notification.CATEGORY_ALARM : Notification.CATEGORY_REMINDER)
            .addAction(
                new Notification.Action.Builder(
                        null,
                        h.mode == Habit.QUICK ? "完成" : "去打卡",
                        h.mode == Habit.QUICK ? broadcast(h, "done") : content)
                    .build());
    int delay = prefs.getInt("delay", 5);
    if (h.snoozes < 3 && now + delay * 60000L < h.expires(zone))
      b.addAction(
          new Notification.Action.Builder(null, delay + " 分钟后", broadcast(h, "later")).build());
    b.addAction(new Notification.Action.Builder(null, "跳过本次", broadcast(h, "skip")).build());
    if (alarm && fullscreen()) b.setFullScreenIntent(content, true);
    try {
      nm.cancel((int) h.id);
      nm.notify((int) h.id, b.build());
    } catch (SecurityException denied) {
      if (nm.areNotificationsEnabled())
        nm.notify((int) h.id, b.setFullScreenIntent(null, false).build());
    }
  }

  void test() {
    nm.notify(
        -1,
        new Notification.Builder(c, STRONG)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle("测试提醒")
            .setContentText("能看到这条消息，说明加强提醒已送达。")
            .setAutoCancel(true)
            .setTimeoutAfter(30000)
            .setContentIntent(
                PendingIntent.getActivity(
                    c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .build());
  }
}

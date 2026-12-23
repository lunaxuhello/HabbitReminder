package com.lunaxu.habbitreminder;

import android.content.*;

public final class ReminderReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context c, Intent intent) {
    Reminders r = new Reminders(c);
    String action = intent.getAction();
    if (action == null) return;
    if (ChainTimer.TICK.equals(action) || ChainTimer.BACKUP.equals(action)) {
      new ChainTimer(r).sync();
      return;
    }
    Habit h = r.db.find(intent.getLongExtra("id", -1));
    long slot = intent.getLongExtra("slot", -1);
    switch (action) {
      case "tick", "tickBackup" -> {
        if (h != null) r.tick(h, System.currentTimeMillis());
      }
      case "done", "skip" -> {
        if (h != null && h.slot == slot && (action.equals("skip") || h.mode == Habit.QUICK))
          r.finish(h.id, slot, action.equals("skip") ? Store.SKIP : Store.DONE, "");
      }
      case "later" -> r.snooze(h, slot);
      case Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> r.restore(true);
      default -> r.restore(false);
    }
  }
}

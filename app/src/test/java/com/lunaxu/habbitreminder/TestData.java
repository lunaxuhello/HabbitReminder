package com.lunaxu.habbitreminder;

import android.content.Context;

/** Each test starts from a new installation, even when Robolectric reuses a sandbox. */
final class TestData {
  static Reminders reset(Context app) {
    Reminders r = new Reminders(app);
    r.db.getWritableDatabase().delete("habits", null, null);
    r.db.getWritableDatabase().delete("log", null, null);
    for (String table : new String[] {"chain_session", "chain_events", "chain_rules", "chains"})
      r.db.getWritableDatabase().delete(table, null, null);
    r.prefs.edit().clear().commit();
    return r;
  }
}

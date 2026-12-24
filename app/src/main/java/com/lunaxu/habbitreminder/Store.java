package com.lunaxu.habbitreminder;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;

final class Store extends SQLiteOpenHelper {
  static final int DONE = 1, SKIP = 2, MISSED = 3;

  record Entry(long id, long slot, String name, int icon, int status, String note, long stamp) {}

  private static Store instance;
  final ChainStore chains = new ChainStore(this);
  long revision;

  static synchronized Store get(Context c) {
    if (instance == null) instance = new Store(c.getApplicationContext());
    return instance;
  }

  private Store(Context c) {
    super(c, "habits.db", null, 3);
  }

  @Override
  public void onCreate(SQLiteDatabase db) {
    db.execSQL(
        "CREATE TABLE habits(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT,icon INTEGER,mode"
            + " INTEGER,prompt TEXT,answer TEXT,options TEXT,photo TEXT,days INTEGER,times"
            + " TEXT,enabled INTEGER,alarm INTEGER,interval INTEGER,retries INTEGER,duration"
            + " INTEGER,slot INTEGER,triggerAt INTEGER,stage INTEGER,snoozes INTEGER)");
    db.execSQL(
        "CREATE TABLE log(id INTEGER,slot INTEGER,name TEXT,icon INTEGER,status INTEGER,"
            + "note TEXT,stamp INTEGER,PRIMARY KEY(id,slot))");
    db.execSQL("CREATE INDEX timeline ON log(slot)");
    ChainStore.create(db);
  }

  @Override
  public void onUpgrade(SQLiteDatabase db, int old, int current) {
    if (old < 2) ChainStore.create(db);
    // v3 adds the per-chain "时间截止即停" option. Existing chains default to continuing on time.
    if (old < 3 && old >= 2) ChainStore.addStopAtEnd(db);
  }

  void save(Habit h) {
    revision++;
    ContentValues v = new ContentValues();
    v.put("name", h.name);
    v.put("icon", h.icon);
    v.put("mode", h.mode);
    v.put("prompt", h.prompt);
    v.put("answer", h.answer);
    v.put("options", h.options);
    v.put("photo", h.photo);
    v.put("days", h.days);
    StringJoiner times = new StringJoiner(",");
    for (int m : h.times) times.add("" + m);
    v.put("times", times.toString());
    v.put("enabled", h.enabled);
    v.put("alarm", h.alarm);
    v.put("interval", h.interval);
    v.put("retries", h.retries);
    v.put("duration", h.duration);
    v.put("slot", h.slot);
    v.put("triggerAt", h.trigger);
    v.put("stage", h.stage);
    v.put("snoozes", h.snoozes);
    if (h.id == 0) h.id = getWritableDatabase().insertOrThrow("habits", null, v);
    else getWritableDatabase().update("habits", v, "id=?", new String[] {"" + h.id});
  }

  private Habit read(Cursor c) {
    Habit h = new Habit();
    h.id = c.getLong(0);
    h.name = c.getString(1);
    h.icon = c.getInt(2);
    h.mode = c.getInt(3);
    h.prompt = c.getString(4);
    h.answer = c.getString(5);
    h.options = c.getString(6);
    h.photo = c.getString(7);
    h.days = c.getInt(8);
    for (String t : c.getString(9).split(",")) h.times.add(Integer.parseInt(t));
    h.enabled = c.getInt(10) != 0;
    h.alarm = c.getInt(11) != 0;
    h.interval = c.getInt(12);
    h.retries = c.getInt(13);
    h.duration = c.getInt(14);
    h.slot = c.getLong(15);
    h.trigger = c.getLong(16);
    h.stage = c.getInt(17);
    h.snoozes = c.getInt(18);
    return h;
  }

  List<Habit> all() {
    ArrayList<Habit> list = new ArrayList<>();
    try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM habits ORDER BY id", null)) {
      while (c.moveToNext()) list.add(read(c));
    }
    return list;
  }

  Habit find(long id) {
    try (Cursor c =
        getReadableDatabase().rawQuery("SELECT * FROM habits WHERE id=?", new String[] {"" + id})) {
      return c.moveToFirst() ? read(c) : null;
    }
  }

  void delete(long id) {
    revision++;
    getWritableDatabase().delete("habits", "id=?", new String[] {"" + id});
  }

  // Only undo the particular record that was shown. A more recent event wins.
  boolean undo(Entry entry) {
    int rows =
        getWritableDatabase()
            .delete(
                "log",
                "id=? AND slot=? AND status=? AND stamp=?",
                new String[] {
                  "" + entry.id(), "" + entry.slot(), "" + entry.status(), "" + entry.stamp()
                });
    if (rows > 0) revision++;
    return rows > 0;
  }

  Entry entry(long id, long slot) {
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT * FROM log WHERE id=? AND slot=?", new String[] {"" + id, "" + slot})) {
      return c.moveToFirst() ? readEntry(c) : null;
    }
  }

  private Entry readEntry(Cursor c) {
    return new Entry(
        c.getLong(0),
        c.getLong(1),
        c.getString(2),
        c.getInt(3),
        c.getInt(4),
        c.getString(5),
        c.getLong(6));
  }

  int status(long id, long slot) {
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT status FROM log WHERE id=? AND slot=?",
                new String[] {"" + id, "" + slot})) {
      return c.moveToFirst() ? c.getInt(0) : 0;
    }
  }

  void log(Habit h, long slot, int status, String note) {
    revision++;
    getWritableDatabase()
        .execSQL(
            "INSERT OR REPLACE INTO log VALUES(?,?,?,?,?,?,?)",
            new Object[] {h.id, slot, h.name, h.icon, status, note, System.currentTimeMillis()});
  }

  // Read only counts for the graph. Diary text is loaded only for records the user can see.
  Map<Long, Integer> completedPerDay(long since, long until) {
    Map<Long, Integer> days = new HashMap<>();
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT slot/1440 AS day, COUNT(*) FROM log WHERE slot>=? AND slot<? AND status=?"
                    + " GROUP BY day",
                new String[] {"" + since, "" + until, "" + DONE})) {
      while (c.moveToNext()) days.put(c.getLong(0), c.getInt(1));
    }
    return days;
  }

  List<Entry> history(long since, long until) {
    return history(since, until, -1);
  }

  List<Entry> history(long since, long until, int limit) {
    ArrayList<Entry> entries = new ArrayList<>();
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT * FROM log WHERE slot>=? AND slot<? ORDER BY slot DESC, stamp DESC, id DESC"
                    + " LIMIT ?",
                new String[] {"" + since, "" + until, "" + limit})) {
      while (c.moveToNext()) entries.add(readEntry(c));
    }
    return entries;
  }
}

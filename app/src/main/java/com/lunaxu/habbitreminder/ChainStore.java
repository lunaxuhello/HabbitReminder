package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Chain.*;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** The journal is append-only. A break resets the current run, not the user's history. */
final class ChainStore {
  private final Store db;

  ChainStore(Store db) {
    this.db = db;
  }

  static void create(SQLiteDatabase sql) {
    // "camera" was the v2 start-mode choice. It stays in the table so existing installations
    // upgrade without a migration, but every chain now supports both tap and shutter starts.
    sql.execSQL(
        "CREATE TABLE chains(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT,icon INTEGER,"
            + "goal TEXT,minutes INTEGER,ritual TEXT,windowMinutes INTEGER,camera INTEGER,"
            + "archived INTEGER DEFAULT 0,cue TEXT DEFAULT '',stopAtEnd INTEGER DEFAULT 0)");
    sql.execSQL(
        "CREATE TABLE chain_events(id INTEGER PRIMARY KEY AUTOINCREMENT,chainId INTEGER,"
            + "kind INTEGER,name TEXT,icon INTEGER,started INTEGER,stamp INTEGER,number INTEGER,"
            + "minutes INTEGER,exceptions TEXT,note TEXT,photo TEXT)");
    sql.execSQL("CREATE INDEX chain_history ON chain_events(chainId,id)");
    sql.execSQL("CREATE INDEX chain_calendar ON chain_events(stamp)");
    sql.execSQL(
        "CREATE TABLE chain_rules(chainId INTEGER,booking INTEGER,reason TEXT COLLATE NOCASE,"
            + "UNIQUE(chainId,booking,reason))");
    // A singleton row prevents two commitments. Each new session has a fresh id so that a stale
    // screen or delayed camera result cannot settle or replace a different round.
    sql.execSQL(
        "CREATE TABLE chain_session(id INTEGER PRIMARY KEY AUTOINCREMENT,chainId INTEGER,booking"
            + " INTEGER,started INTEGER,wall INTEGER,elapsed INTEGER,boot INTEGER,budget"
            + " INTEGER,paused INTEGER DEFAULT 0,exceptions TEXT DEFAULT '',photo TEXT,singleton"
            + " INTEGER NOT NULL UNIQUE DEFAULT 1 CHECK(singleton=1))");
  }

  /** v3: existing chains keep counting after the deadline until the user turns the option on. */
  static void addStopAtEnd(SQLiteDatabase sql) {
    sql.execSQL("ALTER TABLE chains ADD COLUMN stopAtEnd INTEGER DEFAULT 0");
  }

  private SQLiteDatabase sql() {
    return db.getWritableDatabase();
  }

  private boolean change(BooleanSupplier mutation) {
    SQLiteDatabase sql = sql();
    sql.beginTransaction();
    try {
      if (!mutation.getAsBoolean()) return false;
      sql.setTransactionSuccessful();
    } finally {
      sql.endTransaction();
    }
    db.revision++;
    return true;
  }

  private static String[] args(long id) {
    return new String[] {"" + id};
  }

  // A run number is recorded on each earned link and a zero on a break. Excused reservations
  // don't change either run. Derive best and lifetime counts from the same journal.
  private static final String SUMMARY =
      "SELECT c.*,"
          + "IFNULL((SELECT number FROM chain_events WHERE chainId=c.id AND kind IN (1,2)"
          + " ORDER BY id DESC LIMIT 1),0),"
          + "MAX(CASE WHEN e.kind=1 THEN number ELSE 0 END),"
          + "COUNT(CASE WHEN e.kind=1 THEN 1 END),COUNT(CASE WHEN e.kind=2 THEN 1 END),"
          + "SUM(CASE WHEN e.kind=1 THEN e.minutes ELSE 0 END),"
          + "IFNULL((SELECT number FROM chain_events WHERE chainId=c.id AND kind IN (3,4)"
          + " ORDER BY id DESC LIMIT 1),0),"
          + "COUNT(CASE WHEN e.kind=3 THEN 1 END),COUNT(CASE WHEN e.kind=4 THEN 1 END)"
          + " FROM chains c LEFT JOIN chain_events e ON c.id=e.chainId";

  private Chain read(Cursor c) {
    return new Chain(
        c.getLong(0),
        new Plan(
            c.getString(1),
            c.getInt(2),
            c.getString(3),
            c.getInt(4),
            c.getString(5),
            c.getInt(6),
            c.getInt(10) != 0),
        c.getInt(8) != 0,
        c.getString(9),
        new Stats(
            c.getInt(11),
            c.getInt(12),
            c.getInt(13),
            c.getInt(14),
            c.getInt(15),
            c.getInt(16),
            c.getInt(17),
            c.getInt(18)));
  }

  Chain find(long id) {
    try (Cursor c = sql().rawQuery(SUMMARY + " WHERE c.id=? GROUP BY c.id", args(id))) {
      return c.moveToFirst() ? read(c) : null;
    }
  }

  List<Chain> all() {
    List<Chain> result = new ArrayList<>();
    try (Cursor c =
        sql().rawQuery(SUMMARY + " GROUP BY c.id ORDER BY MAX(e.id) DESC,c.id DESC", null)) {
      while (c.moveToNext()) result.add(read(c));
    }
    return result;
  }

  long save(long id, Plan plan) {
    if (!plan.valid()) return 0;
    ContentValues v = new ContentValues();
    v.put("name", plan.name());
    v.put("icon", plan.icon());
    v.put("goal", plan.goal());
    v.put("minutes", plan.minutes());
    v.put("ritual", plan.ritual());
    v.put("windowMinutes", plan.window());
    v.put("stopAtEnd", plan.stopAtEnd() ? 1 : 0);
    if (id == 0) {
      long created = sql().insertOrThrow("chains", null, v);
      db.revision++;
      return created;
    }
    return change(
            () -> !busy(id) && sql().update("chains", v, "id=? AND archived=0", args(id)) == 1)
        ? id
        : 0;
  }

  boolean archive(long id, boolean archived) {
    ContentValues v = new ContentValues();
    v.put("archived", archived);
    return change(() -> !busy(id) && sql().update("chains", v, "id=?", args(id)) == 1);
  }

  boolean deleteArchived(long id, List<String> photos) {
    return change(
        () -> {
          if (busy(id) || sql().delete("chains", "id=? AND archived=1", args(id)) != 1)
            return false;
          try (Cursor c =
              sql()
                  .rawQuery(
                      "SELECT photo FROM chain_events WHERE chainId=? AND photo<>''", args(id))) {
            while (c.moveToNext()) photos.add(c.getString(0));
          }
          sql().delete("chain_events", "chainId=?", args(id));
          sql().delete("chain_rules", "chainId=?", args(id));
          return true;
        });
  }

  boolean removePhoto(String file) {
    if (file.isEmpty()) return false;
    ContentValues empty = new ContentValues();
    empty.put("photo", "");
    return change(() -> sql().update("chain_events", empty, "photo=?", new String[] {file}) == 1);
  }

  boolean busy(long id) {
    Session s = session();
    return s != null && s.chainId() == id;
  }

  Session session() {
    try (Cursor c = sql().rawQuery("SELECT * FROM chain_session", null)) {
      return !c.moveToFirst()
          ? null
          : new Session(
              c.getLong(0),
              c.getLong(1),
              c.getInt(2) != 0,
              c.getLong(3),
              new Moment(c.getLong(4), c.getLong(5), c.getInt(6)),
              c.getLong(7),
              c.getInt(8) != 0,
              c.getString(9),
              c.getString(10));
    }
  }

  private ContentValues time(Moment now, long budget) {
    ContentValues v = new ContentValues();
    v.put("wall", now.wall());
    v.put("elapsed", now.elapsed());
    v.put("boot", now.boot());
    v.put("budget", budget);
    return v;
  }

  boolean start(Chain expected, boolean booking, long reservationId, Moment now, String photo) {
    return change(
        () -> {
          if (!expected.equals(find(expected.id())) || expected.archived()) return false;
          Plan plan = expected.plan();
          // A tap start has no photo and a shutter start carries one; both work for every chain.
          if (booking && (plan.window() == 0 || !photo.isEmpty())) return false;
          Session old = session();
          if (old == null) {
            if (reservationId != 0) return false;
          } else {
            if (booking
                || old.id() != reservationId
                || !old.booking()
                || old.chainId() != expected.id()
                || old.remaining(now) == 0) return false;
            record(expected, old, KEPT, now, "", "");
          }
          ContentValues v = time(now, (booking ? plan.window() : plan.minutes()) * 60000L);
          v.put("chainId", expected.id());
          v.put("booking", booking);
          v.put("started", now.wall());
          v.put("photo", photo);
          sql().insertOrThrow("chain_session", null, v);
          return true;
        });
  }

  private void record(
      Chain chain, Session s, int kind, Moment now, String exceptions, String note) {
    int number =
        switch (kind) {
          case LINK -> chain.stats().streak() + 1;
          case KEPT -> chain.stats().reserved() + 1;
          default -> 0;
        };
    ContentValues v = new ContentValues();
    v.put("chainId", chain.id());
    v.put("kind", kind);
    v.put("name", chain.plan().name());
    v.put("icon", chain.plan().icon());
    v.put("started", s.started());
    v.put("stamp", now.wall());
    v.put("number", number);
    v.put(
        "minutes",
        kind == LINK
            ? focusedMinutes(chain, s, now)
            : s.booking() ? chain.plan().window() : chain.plan().minutes());
    v.put("exceptions", exceptions);
    v.put("note", note);
    v.put("photo", s.photo());
    sql().insertOrThrow("chain_events", null, v);
    sql().delete("chain_session", "id=?", args(s.id()));
    if (kind == LINK) {
      ContentValues cue = new ContentValues();
      cue.put("cue", note);
      sql().update("chains", cue, "id=?", args(chain.id()));
    }
  }

  /** Whole focused minutes; overtime counts unless the chain stops at its deadline. */
  static int focusedMinutes(Chain chain, Session s, Moment now) {
    if (s.booking()) return chain.plan().window();
    int planned = chain.plan().minutes();
    if (chain.plan().stopAtEnd()) return planned;
    long focused = planned * 60000L + s.overtime(now);
    return Math.max(planned, (int) ((focused + 30000L) / 60000L));
  }

  boolean finish(Session s, boolean completed, Moment now, String note) {
    return change(
        () -> {
          if (!s.equals(session())) return false;
          if (completed && (s.booking() || s.paused() || s.remaining(now) > 0)) return false;
          record(
              find(s.chainId()),
              s,
              completed ? LINK : s.booking() ? MISSED : BREAK,
              now,
              s.exceptions(),
              note.trim());
          return true;
        });
  }

  List<String> rules(long id, boolean booking) {
    List<String> result = new ArrayList<>();
    try (Cursor c =
        sql()
            .rawQuery(
                "SELECT reason FROM chain_rules WHERE chainId=? AND booking=? ORDER BY rowid DESC",
                new String[] {"" + id, booking ? "1" : "0"})) {
      while (c.moveToNext()) result.add(c.getString(0));
    }
    return result;
  }

  // Exceptions are precedents for this particular chain and track, never a one-off free pass.
  boolean allow(Session s, String reason, Moment now) {
    String rule = reason.trim();
    if (rule.isEmpty() || rule.length() > 60 || rule.contains("\n") || s.paused()) return false;
    return change(
        () -> {
          if (!s.equals(session())) return false;
          sql()
              .execSQL(
                  "INSERT OR IGNORE INTO chain_rules VALUES(?,?,?)",
                  new Object[] {s.chainId(), s.booking() ? 1 : 0, rule});
          if (s.booking()) {
            record(find(s.chainId()), s, EXCUSED, now, rule, "");
          } else {
            long left = s.remaining(now);
            // Past the deadline there is nothing left to pause; keep the running clock untouched
            // so the overtime already counted is not reset.
            ContentValues v = new ContentValues();
            if (left > 0) {
              v = time(now, left);
              v.put("paused", true);
            }
            v.put("exceptions", (s.exceptions().isEmpty() ? "" : s.exceptions() + "\n") + rule);
            sql().update("chain_session", v, "id=?", args(s.id()));
          }
          return true;
        });
  }

  boolean resume(Session s, Moment now) {
    return change(
        () -> {
          if (!s.paused() || !s.equals(session())) return false;
          ContentValues v = time(now, s.budget());
          v.put("paused", false);
          return sql().update("chain_session", v, "id=?", args(s.id())) == 1;
        });
  }

  List<Event> history(long chainId, LocalDate day, int limit) {
    String where = "1=1";
    List<String> params = new ArrayList<>();
    if (chainId != 0) {
      where += " AND chainId=?";
      params.add("" + chainId);
    }
    if (day != null) {
      ZoneId zone = ZoneId.systemDefault();
      where += " AND stamp>=? AND stamp<?";
      params.add("" + day.atStartOfDay(zone).toInstant().toEpochMilli());
      params.add("" + day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
    }
    params.add("" + limit);
    List<Event> result = new ArrayList<>();
    try (Cursor c =
        sql()
            .rawQuery(
                "SELECT * FROM chain_events WHERE " + where + " ORDER BY id DESC LIMIT ?",
                params.toArray(new String[0]))) {
      while (c.moveToNext())
        result.add(
            new Event(
                c.getLong(0),
                c.getLong(1),
                c.getInt(2),
                c.getString(3),
                c.getInt(4),
                c.getLong(5),
                c.getLong(6),
                c.getInt(7),
                c.getInt(8),
                c.getString(9),
                c.getString(10),
                c.getString(11)));
    }
    return result;
  }

  Map<Long, Integer> minutesPerDay() {
    Map<Long, Integer> result = new HashMap<>();
    ZoneId zone = ZoneId.systemDefault();
    try (Cursor c =
        sql().rawQuery("SELECT stamp,minutes FROM chain_events WHERE kind=" + LINK, null)) {
      while (c.moveToNext()) {
        long day = Instant.ofEpochMilli(c.getLong(0)).atZone(zone).toLocalDate().toEpochDay();
        result.merge(day, c.getInt(1), Integer::sum);
      }
    }
    return result;
  }
}

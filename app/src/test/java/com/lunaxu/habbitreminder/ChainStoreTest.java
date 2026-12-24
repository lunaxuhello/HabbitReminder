package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Chain.*;
import static org.junit.Assert.*;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ChainStoreTest {
  ChainStore store;
  long id;
  final long time = System.currentTimeMillis();
  Plan plan = new Plan("写作", 5, "写两页", 25, "", 15);

  @Before
  public void init() {
    store = TestData.reset(RuntimeEnvironment.getApplication()).db.chains;
    id = store.save(0, plan);
  }

  private Moment at(long ms) {
    return new Moment(time + ms, 500000 + ms, 7);
  }

  private Chain chain() {
    return store.find(id);
  }

  private Session begin(boolean booking, long ms) {
    assertTrue(store.start(chain(), booking, 0, at(ms), ""));
    return store.session();
  }

  @Test
  public void upgradeLeavesOldTablesAndImagesAlone() {
    try (SQLiteDatabase sql = SQLiteDatabase.create(null)) {
      sql.execSQL("CREATE TABLE habits(id INTEGER, photo TEXT)");
      sql.execSQL("INSERT INTO habits VALUES(7, 'existing.jpg')");
      sql.execSQL("CREATE TABLE log(id INTEGER, note TEXT)");
      sql.execSQL("INSERT INTO log VALUES(7, '日记')");
      Store.get(RuntimeEnvironment.getApplication()).onUpgrade(sql, 1, 2);
      try (Cursor c =
          sql.rawQuery(
              "SELECT photo,note,(SELECT COUNT(*) FROM chains) FROM habits JOIN log USING(id)",
              null)) {
        assertTrue(c.moveToFirst());
        assertEquals("existing.jpg", c.getString(0));
        assertEquals("日记", c.getString(1));
        assertEquals(0, c.getInt(2));
      }
    }
  }

  @Test
  public void upgradingFromVersionTwoDefaultsLegacyChainsToKeepCounting() {
    try (SQLiteDatabase sql = SQLiteDatabase.create(null)) {
      sql.execSQL(
          "CREATE TABLE chains(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT,icon INTEGER,"
              + "goal TEXT,minutes INTEGER,ritual TEXT,windowMinutes INTEGER,camera INTEGER,"
              + "archived INTEGER DEFAULT 0,cue TEXT DEFAULT '')");
      sql.execSQL(
          "INSERT INTO chains(name,icon,goal,minutes,ritual,windowMinutes,camera,archived,cue)"
              + " VALUES('旧链',1,'',25,'',0,0,0,'')");
      Store.get(RuntimeEnvironment.getApplication()).onUpgrade(sql, 2, 3);
      try (Cursor c = sql.rawQuery("SELECT name,stopAtEnd FROM chains", null)) {
        assertTrue(c.moveToFirst());
        assertEquals("旧链", c.getString(0));
        assertEquals(0, c.getInt(1));
      }
    }
  }

  @Test
  public void reloadingRestoresTheOnlySessionAndRejectsStaleTransitions() {
    Session first = begin(false, 0);
    assertEquals(first, new ChainStore(Store.get(RuntimeEnvironment.getApplication())).session());
    assertEquals(1500000, first.remaining(new Moment(time + 9999999, 500000, 7)));
    assertEquals(1200000, first.remaining(new Moment(time + 300000, 100, 8)));
    assertEquals(0, store.save(id, example(1)));
    assertFalse(store.archive(id, true));
    assertFalse(store.start(chain(), false, 0, at(1), ""));
    assertFalse(store.finish(first, true, at(1499999), ""));
    assertTrue(store.finish(first, true, at(1500000), "从第二章继续"));
    assertEquals("从第二章继续", chain().next());
    assertFalse(store.finish(first, true, at(1550000), ""));
    Session second = begin(false, 1600000);
    assertFalse(store.finish(first, false, at(1600000), ""));
    assertTrue(store.finish(second, true, at(3100000), ""));
    assertEquals("", chain().next());
    assertTrue(store.finish(begin(false, 3200000), false, at(3210000), ""));
    assertEquals(new Stats(0, 2, 2, 1, 50, 0, 0, 0), chain().stats());
    assertTrue(store.finish(begin(false, 3400000), true, at(4900000), ""));
    assertEquals(1, chain().stats().streak());
    assertEquals(2, chain().stats().best());
    assertEquals(75, store.minutesPerDay().values().stream().mapToInt(Integer::intValue).sum());
    assertEquals(2, store.history(id, null, 2).size());
  }

  @Test
  public void noFreePauseAndOnePermanentRulePerTrack() {
    Session s = begin(false, 0);
    assertFalse(store.allow(s, "  ", at(300000)));
    assertTrue(store.allow(s, " 紧急电话 ", at(300000)));
    assertFalse(store.allow(s, "换个理由", at(310000)));
    Session paused = store.session();
    assertTrue(paused.paused());
    assertEquals(1200000, paused.remaining(at(3000000)));
    assertFalse(store.finish(paused, true, at(3000000), ""));
    assertTrue(store.resume(paused, at(3000000)));
    assertFalse(store.resume(paused, at(3001000)));
    assertTrue(store.allow(store.session(), "紧急电话", at(3050000)));
    assertEquals(Collections.singletonList("紧急电话"), store.rules(id, false));
    assertTrue(store.rules(id, true).isEmpty());
    assertTrue(store.resume(store.session(), at(3100000)));
    assertTrue(store.finish(store.session(), true, at(4250000), ""));
    assertEquals("紧急电话\n紧急电话", store.history(id, null, 1).get(0).exceptions());
  }

  @Test
  public void reservationNeverAwardsOrBreaksAMainLink() {
    Session offer = begin(true, 0);
    assertFalse(store.start(chain(), false, 0, at(1000), ""));
    assertTrue(store.start(chain(), false, offer.id(), at(899999), ""));
    assertEquals(1, chain().stats().reserved());
    assertEquals(0, chain().stats().streak());
    assertTrue(store.finish(store.session(), true, at(2400000), ""));
    Session late = begin(true, 2500000);
    assertFalse(store.start(chain(), false, late.id(), at(3400000), ""));
    assertFalse(store.finish(late, true, at(3400000), ""));
    assertTrue(store.allow(late, "临时会议", at(3400000)));
    assertEquals(1, chain().stats().reserved());
    assertTrue(store.rules(id, false).isEmpty());
    assertEquals("临时会议", store.rules(id, true).get(0));
    assertTrue(store.finish(begin(true, 3500000), false, at(4500000), ""));
    assertEquals(new Stats(1, 1, 1, 0, 25, 0, 1, 1), chain().stats());
  }

  @Test
  public void chainsKeepCountingPastTheDeadlineUntilStopAtEndIsEnabled() {
    assertFalse(chain().plan().stopAtEnd());
    Session s = begin(false, 0);
    assertFalse(store.finish(s, true, at(1499999), ""));
    Moment late = at(1590000);
    assertEquals(0, s.remaining(late));
    assertEquals(90000, s.overtime(late));
    assertTrue(store.finish(s, true, late, ""));
    assertEquals(27, store.history(id, null, 1).get(0).minutes());
    assertEquals(27, chain().stats().minutes());

    Plan stopped = new Plan("写作", 5, "写两页", 25, "", 15, true);
    assertEquals(id, store.save(id, stopped));
    assertTrue(chain().plan().stopAtEnd());
    Session second = begin(false, 2000000);
    Moment after = at(2000000 + 1500000 + 90000);
    assertEquals(0, second.remaining(after));
    assertTrue(store.finish(second, true, after, ""));
    assertEquals(25, store.history(id, null, 1).get(0).minutes());
    assertEquals(52, chain().stats().minutes());
  }

  @Test
  public void aPrecedentAfterTheDeadlineDoesNotResetTheOvertime() {
    Session s = begin(false, 0);
    Moment late = at(1600000);
    assertTrue(store.allow(s, "孩子醒了", late));
    Session after = store.session();
    assertFalse(after.paused());
    assertEquals(0, after.remaining(late));
    assertEquals(100000, after.overtime(late));
    assertEquals("孩子醒了", after.exceptions());
    assertTrue(store.finish(after, true, late, ""));
    assertEquals(27, store.history(id, null, 1).get(0).minutes());
  }

  @Test
  public void everyChainCanStartByTapOrByPhotoAndLegacyRowsKeepBoth() {
    Chain old = chain();
    assertEquals(id, store.save(id, new Plan("自习", 1, "", 1, "", 0)));
    assertFalse(store.start(old, false, 0, at(0), ""));
    assertFalse(store.start(chain(), true, 0, at(0), ""));
    assertFalse(store.start(chain(), true, 0, at(0), "test.jpg"));
    // A tap start needs no photo.
    assertTrue(store.start(chain(), false, 0, at(0), ""));
    assertEquals("", store.session().photo());
    assertTrue(store.finish(store.session(), false, at(900), ""));
    // Rows written when the start method still existed can use either gesture too.
    SQLiteDatabase sql =
        Store.get(RuntimeEnvironment.getApplication()).getWritableDatabase();
    sql.execSQL("UPDATE chains SET camera=1 WHERE id=" + id);
    assertEquals(new Plan("自习", 1, "", 1, "", 0), chain().plan());
    assertTrue(store.start(chain(), false, 0, at(1000), "test.jpg"));
    assertEquals("test.jpg", store.session().photo());
    assertEquals(55000, store.session().remaining(at(6000)));
    assertTrue(store.finish(store.session(), false, at(8000), ""));
    assertEquals("test.jpg", store.history(id, null, 1).get(0).photo());
    assertTrue(store.start(chain(), false, 0, at(9000), ""));
    assertEquals("", store.session().photo());
    assertTrue(store.finish(store.session(), false, at(96000), ""));
    assertFalse(store.deleteArchived(id, new ArrayList<>()));
    assertTrue(store.archive(id, true));
    assertFalse(store.start(chain(), false, 0, at(10000), "picture.jpg"));
    List<String> photos = new ArrayList<>();
    assertTrue(store.deleteArchived(id, photos));
    assertNull(chain());
    assertEquals(Collections.singletonList("test.jpg"), photos);
    assertTrue(store.history(0, null, 5).isEmpty());
  }
}

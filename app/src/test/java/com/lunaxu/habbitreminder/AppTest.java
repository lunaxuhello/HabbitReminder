package com.lunaxu.habbitreminder;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
public class AppTest {
  Application app;
  Reminders r;

  @Before
  public void setup() {
    app = RuntimeEnvironment.getApplication();
    r = TestData.reset(app);
  }

  @Test
  public void mainScreensAndSearch() {
    MainActivity main = Robolectric.buildActivity(MainActivity.class).setup().get();
    for (int i = 0; i < 4; i++) {
      main.go(i);
      assertTrue(main.body.getChildCount() > 0);
    }
    main.go(0);
    main.toggleSearch(true);
    main.search.setText("喝");
    main.search.setText("");
    main.toggleSearch(false);
    main.selected = main.today.minusDays(1);
    main.render();
  }

  @Test
  public void editorCreatesChoiceAndValidatesAnswer() {
    Intent intent = new Intent(app, EditorActivity.class).putExtra("template", 3);
    EditorActivity editor = Robolectric.buildActivity(EditorActivity.class, intent).setup().get();
    editor.save();
    Habit h = r.db.find(editor.h.id);
    assertEquals("0", h.answer);
    assertEquals(1, h.times.size());
    long slot = Habit.key(LocalDate.now(), h.times.first());
    CheckInActivity check =
        Robolectric.buildActivity(CheckInActivity.class, CheckInActivity.intent(app, h, slot))
            .setup()
            .get();
    check.chosen = 1;
    check.complete();
    assertEquals(0, r.db.status(h.id, slot));
    check.chosen = 0;
    check.complete();
    assertEquals(Store.DONE, r.db.status(h.id, slot));
  }

  @Test
  public void allCheckInScreens() {
    for (int mode = 0; mode <= Habit.JOURNAL; mode++) {
      Habit h = Habit.template(0);
      h.mode = mode;
      h.answer = mode == Habit.TYPE ? "test" : "0";
      h.options = "ok\nno";
      r.reset(h);
      long slot = Habit.key(LocalDate.now(), 540);
      CheckInActivity check =
          Robolectric.buildActivity(CheckInActivity.class, CheckInActivity.intent(app, h, slot))
              .setup()
              .get();
      if (mode != Habit.QUICK) {
        check.complete();
        assertEquals(0, r.db.status(h.id, slot));
      }
      if (mode == Habit.TYPE || mode == Habit.JOURNAL || mode == Habit.MATH) {
        check.field.setText(mode == Habit.MATH ? "" + check.expected : "test");
        check.complete();
        assertEquals(Store.DONE, r.db.status(h.id, slot));
      }
      if (mode == Habit.QUICK) {
        check.complete();
        assertEquals(Store.DONE, r.db.status(h.id, slot));
      }
    }
  }

  @Test
  public void escalatesOnlyOncePerTriggerAndExpires() {
    Habit h = Habit.template(0);
    h.alarm = true;
    h.move(Habit.key(LocalDate.now(), 540), r.zone);
    r.db.save(h);
    long start = h.trigger, slot = h.slot;
    r.tick(h, start);
    assertEquals(1, h.stage);
    assertEquals(
        Reminders.NORMAL, Shadows.shadowOf(r.nm).getNotification((int) h.id).getChannelId());
    r.tick(h, start + 1000);
    assertEquals(1, h.stage);
    r.tick(h, h.trigger);
    assertEquals(2, h.stage);
    assertEquals(
        Reminders.STRONG, Shadows.shadowOf(r.nm).getNotification((int) h.id).getChannelId());
    r.tick(h, h.trigger);
    assertEquals(3, h.stage);
    assertEquals(
        Reminders.ALARM, Shadows.shadowOf(r.nm).getNotification((int) h.id).getChannelId());
    r.tick(h, h.trigger);
    assertEquals(Store.MISSED, r.db.status(h.id, slot));
    assertEquals(slot + 300, h.slot);
    assertNull(Shadows.shadowOf(r.nm).getNotification((int) h.id));
  }

  @Test
  public void snoozeReplaysSameLevelAndIsBounded() {
    Habit h = Habit.template(0);
    h.move(Habit.key(LocalDate.now(), 540), r.zone);
    r.db.save(h);
    for (int i = 0; i < 3; i++) {
      long start = h.trigger;
      r.tick(h, start);
      assertEquals(1, h.stage);
      assertTrue(r.snoozeAt(h, h.slot, start));
      assertEquals(0, h.stage);
      assertEquals(start + 300000L, h.trigger);
      assertNull(Shadows.shadowOf(r.nm).getNotification((int) h.id));
    }
    assertFalse(r.snoozeAt(h, h.slot, h.trigger));
  }

  @Test
  public void quietHoursPreventAlarmAndFullscreen() {
    Habit h = Habit.template(3);
    h.alarm = true;
    h.retries = 0;
    h.move(Habit.key(LocalDate.now(), 1380), r.zone);
    r.db.save(h);
    r.prefs.edit().putBoolean("quiet", true).apply();
    r.tick(h, h.trigger);
    Notification n = Shadows.shadowOf(r.nm).getNotification((int) h.id);
    assertEquals(Reminders.SILENT, n.getChannelId());
    assertNull(n.fullScreenIntent);
  }

  @Test
  public void completedAndSkippedSlotsAreIndependent() {
    Habit h = Habit.template(0);
    r.reset(h);
    long morning = Habit.key(LocalDate.now(), 540);
    assertTrue(r.finish(h.id, morning, Store.DONE, ""));
    assertFalse(r.finish(h.id, morning, Store.SKIP, ""));
    assertTrue(r.finish(h.id, morning + 300, Store.SKIP, ""));
    assertEquals(Store.DONE, r.db.status(h.id, morning));
    assertEquals(Store.SKIP, r.db.status(h.id, morning + 300));
    assertEquals(0, r.db.status(h.id, morning + 480));
    assertFalse(r.snooze(r.db.find(h.id), morning));
  }
}

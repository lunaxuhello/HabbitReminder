package com.lunaxu.habbitreminder;

import static org.junit.Assert.*;

import android.app.*;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;

/** Exercise the same control entry points users tap rather than bypassing the form. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
public class InteractionTest {
  private Application app;
  private Reminders r;

  @Before
  public void start() {
    app = RuntimeEnvironment.getApplication();
    r = TestData.reset(app);
  }

  private static View named(View v, String label) {
    if (label.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()))
      return v;
    if (v instanceof TextView t && t.getText().toString().equals(label)) return v;
    if (v instanceof ViewGroup g) {
      for (int i = 0; i < g.getChildCount(); i++) {
        View found = named(g.getChildAt(i), label);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static void click(View root, String label) {
    View v = named(root, label);
    assertNotNull(label, v);
    while (!v.isClickable() && v.getParent() instanceof View p) v = p;
    assertTrue("Could not click " + label, v.isClickable() && v.isEnabled() && v.performClick());
  }

  private View dialog() {
    Dialog d = ShadowDialog.getLatestDialog();
    assertNotNull(d);
    assertTrue(d.isShowing());
    return d.getWindow().getDecorView();
  }

  private EditorActivity editor(int index) {
    return Robolectric.buildActivity(
            EditorActivity.class, new Intent(app, EditorActivity.class).putExtra("template", index))
        .setup()
        .get();
  }

  @Test
  public void createWithWorkingDaysAndTryBeforeSaving() {
    EditorActivity e = editor(3);
    click(e.root, "重复");
    click(dialog(), "周一至五");
    click(dialog(), "完成");
    assertEquals(31, e.h.days);
    click(e.root, "将选项 2 设为正确答案");
    assertEquals(1, e.choice);
    click(e.root, "预览");
    Intent preview = Shadows.shadowOf(e).getNextStartedActivity();
    assertNotNull(preview);
    CheckInActivity trial = Robolectric.buildActivity(CheckInActivity.class, preview).setup().get();
    assertTrue(trial.preview);
    click(trial.root, "还要再刷一会儿");
    click(trial.root, "试一试");
    assertTrue(r.db.all().isEmpty());
    assertTrue(r.db.history(0, Long.MAX_VALUE).isEmpty());
    click(dialog(), "返回编辑");
    click(e.root, "创建习惯");
    Habit saved = r.db.find(e.h.id);
    assertNotNull(saved);
    assertEquals(31, saved.days);
    assertEquals("1", saved.answer);
  }

  @Test
  public void quickCheckInAndUndoRestoreFutureSlot() {
    Habit h = Habit.template(0);
    r.reset(h);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    long slot = Habit.key(m.today, 540);
    click(m.root, "完成 喝一杯水 09:00");
    assertEquals(Store.DONE, r.db.status(h.id, slot));
    assertNotNull(named(m.root, "撤销"));
    click(m.root, "撤销");
    assertNotEquals(Store.DONE, r.db.status(h.id, slot));
    assertNotNull(named(m.root, "完成 喝一杯水 09:00"));
    if (Habit.millis(slot, r.zone) > System.currentTimeMillis())
      assertEquals(slot, r.db.find(h.id).slot);
  }

  @Test
  public void draftPersistsAndLeavingIsDeliberate() {
    var screen = Robolectric.buildActivity(EditorActivity.class).setup();
    EditorActivity editor = screen.get();
    editor.name.setText("读一篇文章");
    click(editor.root, "打卡方式");
    click(dialog(), "打字复述");
    editor.answer.setText("One more page");
    screen.recreate();
    EditorActivity next = screen.get();
    assertEquals("读一篇文章", next.name.getText().toString());
    assertEquals("One more page", next.answer.getText().toString());
    click(next.root, "返回");
    click(dialog(), "取消");
    assertFalse(next.isFinishing());
    assertTrue(r.db.all().isEmpty());
    click(next.root, "返回");
    click(dialog(), "放弃修改");
    assertTrue(next.isFinishing());
  }

  @Test
  public void emptyNameAndEmptyAnswersShowInlineErrors() {
    EditorActivity e = editor(-1);
    click(e.root, "创建习惯");
    assertEquals(View.VISIBLE, e.problem.getVisibility());
    e.name.setText("睡前计划");
    assertEquals(View.GONE, e.problem.getVisibility());
    click(e.root, "打卡方式");
    click(dialog(), "选择题");
    e.prompt.setText("做完了吗？");
    click(e.root, "创建习惯");
    assertEquals(View.VISIBLE, e.problem.getVisibility());
    assertTrue(r.db.all().isEmpty());
  }

  @Test
  public void navigateSearchFilterAndReturn() {
    r.reset(Habit.template(1));
    r.reset(Habit.template(3));
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    click(m.root, "习惯");
    click(m.root, "搜索习惯");
    m.search.setText("睡前阅读");
    assertNotNull(named(m.root, "睡前阅读"));
    assertNull(named(m.root, "早点睡觉"));
    click(m.root, "退出搜索");
    click(m.root, "已暂停");
    assertEquals(1, m.filter);
    click(m.root, "回顾");
    click(m.root, "习惯");
    assertEquals(1, m.filter);
    click(m.root, "全部");
    click(m.root, "睡前阅读，更多操作");
    click(dialog(), "暂停提醒");
    assertFalse(r.db.all().get(0).enabled);
    click(m.root, "撤销");
    assertTrue(r.db.all().get(0).enabled);
  }

  @Test
  public void filterSummarySurvivesRotationAndClearsOnBack() {
    Habit h = Habit.template(0);
    r.reset(h);
    long morning = Habit.key(LocalDate.now(), 540);
    assertTrue(r.finish(h.id, morning, Store.DONE, ""));
    assertTrue(r.finish(h.id, morning + 300, Store.SKIP, ""));
    var controller = Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity m = controller.get();
    click(m.root, "已完成，1");
    assertEquals(2, m.statusFilter);
    assertNotNull(named(m.root, "09:00  ·  已完成"));
    assertNull(named(m.root, "完成 喝一杯水 17:00"));
    controller.recreate();
    m = controller.get();
    assertEquals(2, m.statusFilter);
    click(m.root, "已跳过，1");
    assertNotNull(named(m.root, "14:00  ·  已跳过"));
    m.onBackPressed();
    assertEquals(0, m.statusFilter);
    assertNotNull(named(m.root, "完成 喝一杯水 17:00"));
    click(m.root, "待打卡，1");
    click(m.root, "完成 喝一杯水 17:00");
    assertNotNull(named(m.root, "今天的安排都处理好了"));
    click(m.root, "撤销");
    assertNotNull(named(m.root, "完成 喝一杯水 17:00"));
  }

  @Test
  public void journalUndoRequiresConfirmationAndChecksTimestamp() {
    Habit h = Habit.template(6);
    r.reset(h);
    long slot = Habit.key(LocalDate.now(), h.times.first());
    assertTrue(r.finish(h.id, slot, Store.DONE, "今天学会了划船"));
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.Entry entry = m.db.entry(h.id, slot);
    m.report(entry);
    click(m.root, "撤销");
    click(dialog(), "取消");
    assertEquals("今天学会了划船", m.db.entry(h.id, slot).note());
    Store.Entry stale =
        new Store.Entry(h.id, slot, h.name, h.icon, Store.DONE, entry.note(), entry.stamp() - 1);
    assertFalse(m.r.reopen(stale));
    m.showEntry(entry);
    click(dialog(), "撤销这次打卡");
    click(dialog(), "撤销打卡");
    assertNotEquals(Store.DONE, m.db.status(h.id, slot));
  }

  @Test
  public void dayCountsAndPagingExcludeSkippedRecordsFromTotals() {
    Habit h = Habit.template(0);
    r.reset(h);
    LocalDate date = LocalDate.now().minusDays(15);
    for (int i = 0; i < 40; i++) r.db.log(h, Habit.key(date.minusDays(i), 540), Store.DONE, "");
    r.db.log(h, Habit.key(date, 840), Store.SKIP, "");
    r.db.log(h, Habit.key(date, 1020), Store.DONE, "");
    Map<Long, Integer> totals = r.db.completedPerDay(0, Long.MAX_VALUE);
    assertEquals(40, totals.size());
    assertEquals(Integer.valueOf(2), totals.get(date.toEpochDay()));
    assertEquals(25, r.db.history(0, Long.MAX_VALUE, 25).size());
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    click(m.root, "回顾");
    click(m.root, "显示更多");
    assertNull(named(m.body, "显示更多"));
    m.review.choose(date);
    m.review.choose(date.minusDays(4));
    assertEquals(date, m.review.weekEnd);
    assertEquals(date.minusDays(4), m.review.date);
  }

  @Test
  public void answerSelectionAndDisabledStateAreRestored() {
    Habit h = Habit.template(3);
    r.reset(h);
    long key = Habit.key(LocalDate.now(), h.times.first());
    var screen =
        Robolectric.buildActivity(CheckInActivity.class, CheckInActivity.intent(app, h, key))
            .setup();
    CheckInActivity c = screen.get();
    assertFalse(c.submit.isEnabled());
    click(c.root, "还要再刷一会儿");
    click(c.root, "完成打卡");
    assertEquals(View.VISIBLE, c.problem.getVisibility());
    screen.recreate();
    c = screen.get();
    assertEquals(1, c.chosen);
    assertTrue(c.submit.isEnabled());
    click(c.root, "已放下手机，准备入睡");
    assertEquals(View.GONE, c.problem.getVisibility());
    click(c.root, "完成打卡");
    assertEquals(Store.DONE, r.db.status(h.id, key));
  }

  @Test
  @Config(sdk = 35)
  public void focusDurationShortcutAndPreviewOnAndroid15() {
    EditorActivity e = editor(1);
    click(e.root, "专注时长");
    click(dialog(), "25");
    click(dialog(), "完成");
    assertEquals(25, e.h.duration);
    click(e.root, "预览");
    Intent intent = Shadows.shadowOf(e).getNextStartedActivity();
    CheckInActivity preview = Robolectric.buildActivity(CheckInActivity.class, intent).setup().get();
    assertEquals("25:00", preview.countdown.getText().toString());
    click(preview.root, "返回编辑");
    assertTrue(preview.isFinishing());
    assertTrue(r.db.all().isEmpty());
  }
}

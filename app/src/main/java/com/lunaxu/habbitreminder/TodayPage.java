package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Ui.*;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.List;

/** The agenda is derived from real time slots. A search never changes the day's progress. */
final class TodayPage {
  private final MainActivity m;
  private final LocalDate day;
  private final boolean today;

  private record Task(Habit h, long key, int status) {}

  private final ArrayList<Task> pending = new ArrayList<>(),
      finished = new ArrayList<>(),
      skipped = new ArrayList<>();

  TodayPage(MainActivity m) {
    this.m = m;
    day = m.selected;
    today = day.equals(m.today);
  }

  void draw() {
    boolean before = day.isBefore(m.today);
    if (!m.searching && (!m.habits.isEmpty() || !today)) week();
    long start = Habit.key(day, 0);
    List<Store.Entry> entries = m.db.history(start, start + 1440);
    if (before) {
      if (m.searching) entries.removeIf(e -> !m.matches(e.name() + " " + e.note()));
      if (entries.isEmpty())
        m.empty(
            R.drawable.empty_cat,
            m.searching ? "没找到相关记录" : "这一天没有记录",
            m.searching ? "换个词试试" : "可以切换日期，或回到今天。",
            "回到今天",
            () -> m.select(m.today));
      else {
        m.section(m.body, "当天记录");
        m.review.list(entries);
      }
      return;
    }
    if (m.habits.isEmpty() && today) {
      if (!m.searching) {
        m.empty(R.drawable.empty_cat, "今天还没有安排", "新建一个习惯，或试试下方的模板。", "新建习惯", () -> m.edit(0, -1));
        LinearLayout header = m.section(m.body, "推荐习惯");
        TextView all = m.add(header, m.action("全部模板", m::templates), W, W, 0);
        all.setMinHeight(m.dp(32));
        m.pad(all, 5, 3);
      }
      new Library(m).templates(m.searching ? 8 : 5);
      return;
    }

    Map<Long, Map<Long, Integer>> states = new HashMap<>();
    for (Store.Entry e : entries)
      states.computeIfAbsent(e.id(), id -> new HashMap<>()).put(e.slot(), e.status());
    for (Habit h : m.habits) {
      if (!h.enabled || !h.on(day) || !m.matches(h)) continue;
      Map<Long, Integer> record = states.getOrDefault(h.id, Collections.emptyMap());
      for (int t : h.times) {
        long key = start + t;
        int s = record.getOrDefault(key, 0);
        Task task = new Task(h, key, s);
        (s == Store.DONE ? finished : s == Store.SKIP ? skipped : pending).add(task);
      }
    }
    boolean any = !(pending.isEmpty() && finished.isEmpty() && skipped.isEmpty());
    boolean hasCards = !m.searching && today;
    if (hasCards)
      SummaryCards.draw(
          m,
          new String[] {"全部", "待打卡", "已完成", "已跳过"},
          new int[] {
            pending.size() + finished.size() + skipped.size(),
            pending.size(),
            finished.size(),
            skipped.size()
          },
          m.statusFilter,
          m::filterToday);
    if (today && !m.habits.isEmpty() && !m.r.nm.areNotificationsEnabled() && !m.searching)
      permissionHint();
    if (!any) {
      if (m.searching)
        m.empty(
            R.drawable.empty_cat,
            "没找到对应的习惯",
            "可以换个名称或打卡方式试试。",
            "退出搜索",
            () -> m.toggleSearch(false));
      else
        m.empty(
            R.drawable.empty_cat,
            today ? "今天没有安排" : "这一天没有安排",
            today ? "可以休息一下，或给自己安排一件小事。" : "试试其他日期，或调整习惯的重复时间。",
            "查看我的习惯",
            () -> m.go(1));
      return;
    }
    if (hasCards && m.statusFilter != 0) {
      int filter = m.statusFilter;
      ArrayList<Task> matches = filter == 1 ? pending : filter == 2 ? finished : skipped;
      if (matches.isEmpty()) {
        String title = filter == 1 ? "今天的安排都处理好了" : filter == 2 ? "还没有完成记录" : "今天没有跳过的习惯";
        m.empty(
            filter == 1 ? R.drawable.companion : R.drawable.empty_cat,
            title,
            "",
            "查看全部",
            () -> m.filterToday(0));
      } else block(matches, filter == 1 ? "待打卡" : filter == 2 ? "已完成" : "已跳过", true, null);
      return;
    }
    if (hasCards && pending.isEmpty() && skipped.isEmpty())
      m.empty(R.drawable.companion, "今天全部完成了", "好好休息，明天见。", null, null);
    block(pending, today ? "待打卡" : "计划提醒", true, null);
    block(
        finished,
        "已完成",
        m.showDone,
        () -> {
          m.showDone = !m.showDone;
          m.agenda.refresh();
        });
    block(
        skipped,
        "已跳过",
        m.showSkipped,
        () -> {
          m.showSkipped = !m.showSkipped;
          m.agenda.refresh();
        });
  }

  private void permissionHint() {
    m.space(m.body, 12);
    LinearLayout notice = m.put(m.body, m.row());
    m.pad(notice, 14, 12);
    notice.setBackground(m.shape(m.HONEY, 16, 0));
    m.add(notice, m.icon(R.drawable.ic_bell_off, m.AMBER, 0), 18, 18, 0);
    m.space(notice, 9);
    m.add(notice, m.text("通知已关闭，无法按时提醒", 13, m.AMBER), 0, W, 1);
    m.space(notice, 6);
    m.add(notice, m.bold(m.text("去开启", 13, m.AMBER)), W, W, 0);
    notice.setMinimumHeight(m.dp(50));
    m.tap(notice, m::permission);
  }

  private void week() {
    LinearLayout strip = m.put(m.body, new WeekStrip(m));
    strip.setHorizontalGravity(Gravity.CENTER);
    LocalDate monday = day.minusDays(day.getDayOfWeek().getValue() - 1);
    Set<Long> done =
        m.db.completedPerDay(Habit.key(monday, 0), Habit.key(monday.plusDays(7), 0)).keySet();
    for (int i = 0; i < 7; i++) {
      LocalDate d = monday.plusDays(i);
      boolean active = day.equals(d), current = d.equals(m.today);
      LinearLayout col = m.add(strip, m.column(), 0, W, 1);
      col.setGravity(Gravity.CENTER);
      m.pad(col, 0, 3);
      m.put(
          col,
          m.weight(m.center(Habit.DAYS[i], 13, active ? m.ACCENT : m.MUTED), active ? 650 : 450));
      m.space(col, 5);
      int size = Math.min(m.largeText() ? 44 : 36, (m.widthDp() - 2 * m.gutter()) / 7 - 2);
      TextView num =
          m.add(
              col,
              m.weight(
                  m.center(
                      "" + d.getDayOfMonth(),
                      16,
                      active ? m.ON_ACCENT : current ? m.ACCENT : m.INK),
                  active ? 650 : 500),
              size,
              size,
              0);
      num.setMaxLines(1);
      num.setAutoSizeTextTypeUniformWithConfiguration(
          12, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      if (active) num.setBackground(m.shape(m.ACCENT, 30, 0));
      else if (current) num.setBackground(m.shape(m.WASH, 30, 0));
      m.space(col, 3);
      View dot = m.add(col, new View(m), 4, 4, 0);
      if (done.contains(d.toEpochDay())) dot.setBackground(m.shape(m.ACCENT, 3, 0));
      col.setContentDescription(
          d.getMonthValue()
              + "月"
              + d.getDayOfMonth()
              + "日 周"
              + Habit.DAYS[i]
              + (current ? " 今天" : "")
              + (done.contains(d.toEpochDay()) ? " 有打卡" : ""));
      col.setSelected(active);
      m.tap(col, 22, () -> m.select(d));
    }
    m.space(m.body, 10);
  }

  private void block(ArrayList<Task> list, String title, boolean open, Runnable toggle) {
    if (list.isEmpty()) return;
    list.sort(Comparator.comparingLong(Task::key));
    m.space(m.body, 14);
    LinearLayout heading = m.put(m.body, m.row());
    m.pad(heading, 1, 0);
    heading.setMinimumHeight(m.dp(toggle == null ? 39 : 46));
    m.agenda.track(
        heading, -1, 0, list == pending ? 0 : list == finished ? Store.DONE : Store.SKIP);
    TextView name = m.add(heading, m.bold(m.text(title, 18, m.INK)), W, W, 0);
    m.heading(name);
    if (m.searching || !today) {
      m.space(heading, 8);
      m.add(heading, m.weight(m.text("" + list.size(), 14, m.MUTED), 500), W, W, 0);
    }
    if (toggle != null) {
      m.flex(heading);
      m.add(
          heading,
          m.icon(open ? R.drawable.ic_chevron_up : R.drawable.ic_chevron_down, m.MUTED, 1),
          22,
          22,
          0);
      heading.setContentDescription((open ? "收起" : "展开") + title + "，" + list.size() + "项");
      m.tap(heading, toggle);
    }
    if (!open) return;
    m.space(m.body, 4);
    LinearLayout box = m.list(m.body);
    for (int i = 0; i < list.size(); i++) {
      if (i != 0) m.divider(box, 58);
      task(box, list.get(i));
    }
  }

  private void task(LinearLayout parent, Task t) {
    Habit h = t.h();
    long key = t.key();
    int s = t.status();
    boolean closed = s == Store.DONE || s == Store.SKIP;
    boolean quick = today && !closed && h.mode == Habit.QUICK;
    String detail = h.method();
    long now = System.currentTimeMillis();
    boolean active = today && !closed && h.slot == key && h.stage > 0;
    if (s == Store.MISSED) detail = "可补打卡";
    else if (closed) detail = m.statusText(s);
    else if (h.mode == Habit.TIMER && m.r.prefs.getLong("timer." + h.id + "." + key, 0) > 0) {
      long end = m.r.prefs.getLong("timer." + h.id + "." + key, 0);
      if (end > now) m.nextTimer = Math.min(m.nextTimer, end);
      detail = end > now ? "专注中" : "计时结束";
    } else if (h.slot == key && h.snoozes > 0 && h.trigger > now && h.stage <= h.retries) {
      detail =
          Habit.clock(Habit.minute(Instant.ofEpochMilli(h.trigger).atZone(m.r.zone).toLocalTime()))
              + " 再提醒";
    } else if (active) detail = "提醒中 · " + h.method();
    LinearLayout l = m.put(parent, m.row());
    m.inset(l, 1, 10, 0, 10);
    l.setMinimumHeight(m.dp(74));
    m.agenda.track(l, h.id, key, s);
    ImageView badge = m.add(l, m.badge(h.icon), 44, 44, 0);
    if (closed) badge.setAlpha(.76f);
    m.space(l, 12);
    LinearLayout words = m.add(l, m.column(), 0, W, 1);
    TextView title = m.put(words, m.weight(m.text(h.name, 17, closed ? m.MUTED : m.INK), 550));
    title.setMaxLines(2);
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    m.space(words, 4);
    m.put(
        words,
        m.text(
            Habit.time(key) + (m.largeText() ? " · " : "  ·  ") + detail,
            13,
            active ? m.ACCENT : m.MUTED));

    if (quick) {
      ImageView complete =
          m.add(
              l,
              m.button(
                  R.drawable.ic_circle,
                  "完成 " + h.name + " " + Habit.time(key),
                  () -> m.quick(h, key)),
              48,
              48,
              0);
      m.pad(complete, 10, 10);
      complete.setColorFilter(mix(m.MUTED, m.PAPER, .24f));
    } else if (closed) {
      ImageView mark =
          m.add(
              l,
              m.icon(
                  s == Store.DONE ? R.drawable.ic_circle_check : R.drawable.ic_minus,
                  s == Store.DONE ? m.ACCENT : m.MUTED,
                  11),
              48,
              48,
              0);
      mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    } else {
      m.add(l, m.icon(R.drawable.ic_chevron_right, m.MUTED, 13), 46, 46, 0);
    }
    m.tap(
        l,
        12,
        () -> {
          if (!today) m.edit(h.id, -1);
          else if (closed) m.showEntry(m.db.entry(h.id, key));
          else m.check(h, key);
        });
    l.setOnLongClickListener(
        v -> {
          m.edit(h.id, -1);
          return true;
        });
  }

  private static final class WeekStrip extends LinearLayout {
    final MainActivity m;
    float x, y;
    boolean dragging;

    WeekStrip(MainActivity ui) {
      super(ui);
      m = ui;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
      int a = e.getActionMasked();
      if (a == MotionEvent.ACTION_DOWN) {
        x = e.getX();
        y = e.getY();
        dragging = false;
      }
      float dx = e.getX() - x;
      if (!dragging
          && a == MotionEvent.ACTION_MOVE
          && Math.abs(dx) > m.dp(14)
          && Math.abs(dx) > 1.6f * Math.abs(e.getY() - y)) {
        dragging = true;
        getParent().requestDisallowInterceptTouchEvent(true);
        MotionEvent cancel = MotionEvent.obtain(e);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
      }
      if (!dragging) return super.dispatchTouchEvent(e);
      if (a == MotionEvent.ACTION_MOVE && m.motion()) setTranslationX(dx * .2f);
      if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
        dragging = false;
        getParent().requestDisallowInterceptTouchEvent(false);
        if (a == MotionEvent.ACTION_UP && Math.abs(dx) > m.dp(42)) {
          m.select(m.selected.plusWeeks(dx > 0 ? -1 : 1));
        } else animate().translationX(0).setInterpolator(EASE).setDuration(160).start();
      }
      return true;
    }
  }
}

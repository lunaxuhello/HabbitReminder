package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Ui.*;

import android.os.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class Review {
  private final MainActivity m;
  LocalDate date, weekEnd;
  boolean chains;
  private int limit = 24;

  Review(MainActivity m) {
    this.m = m;
  }

  void choose(LocalDate d) {
    date = d;
    limit = 24;
    // Keep the week still when comparing adjacent days from a previous month.
    if (d == null || !d.isBefore(m.today.minusDays(6))) weekEnd = null;
    else if (weekEnd == null || d.isAfter(weekEnd) || d.isBefore(weekEnd.minusDays(6))) weekEnd = d;
  }

  void save(Bundle out) {
    out.putBoolean("reviewChains", chains);
    if (date != null) out.putLong("review", date.toEpochDay());
    if (weekEnd != null) out.putLong("weekEnd", weekEnd.toEpochDay());
    out.putInt("limit", limit);
  }

  void restore(Bundle in) {
    chains = in.getBoolean("reviewChains");
    if (in.containsKey("review")) date = LocalDate.ofEpochDay(in.getLong("review"));
    if (in.containsKey("weekEnd")) weekEnd = LocalDate.ofEpochDay(in.getLong("weekEnd"));
    limit = in.getInt("limit", 24);
  }

  void reset() {
    choose(null);
  }

  private String dateText(LocalDate d) {
    if (d.equals(m.today)) return "今天";
    if (d.equals(m.today.minusDays(1))) return "昨天";
    return d.format(
        DateTimeFormatter.ofPattern(d.getYear() == m.today.getYear() ? "M月d日" : "yyyy年M月d日"));
  }

  void draw() {
    m.filters(
        m.body,
        new String[] {"习惯打卡", "链条专注"},
        chains ? 1 : 0,
        index -> {
          if (chains == (index == 1)) return;
          chains = index == 1;
          limit = 24;
          m.positions[2] = 0;
          m.render();
          m.reveal(m.body, 4);
        });
    m.space(m.body, 17);
    LocalDate end = weekEnd != null ? weekEnd : m.today;
    long todayEnd = Habit.key(m.today.plusDays(1), 0);
    Map<Long, Integer> dates =
        chains ? m.db.chains.minutesPerDay() : m.db.completedPerDay(0, todayEnd);
    int total = 0;
    for (int n : dates.values()) total += n;
    int[] counts = new int[7];
    for (int i = 0; i < 7; i++)
      counts[i] = dates.getOrDefault(end.minusDays(6 - i).toEpochDay(), 0);
    if (chains) {
      int best = 0, links = 0;
      for (Chain c : m.db.chains.all()) {
        best = Math.max(best, c.stats().best());
        links += c.stats().links();
      }
      SummaryCards.draw(
          m, new String[] {"累计接环", "专注分钟", "最长连胜"}, new int[] {links, total, best}, -1, null);
      chart(end, counts);
      heading("链条记录");
      List<Chain.Event> events = m.db.chains.history(0, date, limit + 1);
      if (events.isEmpty())
        m.empty(
            R.drawable.empty_cat,
            date == null ? "还没有链条记录" : "这天没有链条记录",
            date == null ? "完成一次专注，就能在这里看到第一环。" : "点上方其他日期查看。",
            date == null ? "去链条" : null,
            date == null ? () -> m.go(1) : null);
      else
        ChainHistory.list(
            m,
            events,
            limit,
            () -> {
              limit += 30;
              m.refresh(false);
            });
      return;
    }
    long first = date == null ? 0 : Habit.key(date, 0);
    List<Store.Entry> history =
        m.db.history(first, date == null ? todayEnd : first + 1440, limit + 1);
    int streak = 0;
    long d = m.today.toEpochDay();
    if (!dates.containsKey(d)) d--;
    while (dates.containsKey(d)) {
      streak++;
      d--;
    }
    SummaryCards.draw(
        m,
        new String[] {"累计完成", "打卡天数", "连续天数"},
        new int[] {total, dates.size(), streak},
        -1,
        null);
    chart(end, counts);
    heading("打卡记录");
    if (history.isEmpty()) {
      m.empty(
          R.drawable.empty_cat,
          date == null ? "还没有打卡记录" : "这天没有记录",
          date == null ? "完成第一次打卡后，就能在这里看到变化。" : "点上方其他日期查看。",
          date == null ? "去习惯" : null,
          date == null ? () -> m.go(0) : null);
    } else list(history);
  }

  private void chart(LocalDate end, int[] counts) {
    m.space(m.body, 14);
    LinearLayout chart = m.list(m.body);
    m.inset(chart, 0, 18, 0, 4);
    LinearLayout head = m.put(chart, m.row());
    m.pad(head, 1, 0);
    m.add(head, m.bold(m.text(chains ? "专注分钟" : "打卡次数", 16, m.INK)), 0, W, 1);
    DateTimeFormatter fmt = DateTimeFormatter.ofPattern("M.d");
    m.add(
        head, m.text(end.minusDays(6).format(fmt) + " – " + end.format(fmt), 13, m.MUTED), W, W, 0);
    m.space(chart, 13);
    LinearLayout bars = m.put(chart, m.row());
    int max = Math.max(Arrays.stream(counts).max().orElse(0), 1);
    for (int i = 0; i < 7; i++) {
      LocalDate day = end.minusDays(6 - i);
      boolean selected = day.equals(date);
      LinearLayout cell = m.add(bars, m.column(), 0, W, 1);
      cell.setGravity(Gravity.CENTER_HORIZONTAL);
      if (selected) cell.setBackground(m.shape(m.WASH, 15, 0));
      m.pad(cell, 0, 8);
      int height = counts[i] == 0 ? 4 : Math.max(counts[i] * 84 / max, 10);
      m.space(cell, 84 - height);
      TextView count =
          m.put(cell, m.weight(m.center("" + counts[i], 13, selected ? m.ACCENT : m.MUTED), 500));
      count.setMinHeight(m.dp(20));
      count.setMaxLines(1);
      count.setAutoSizeTextTypeUniformWithConfiguration(
          9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      m.space(cell, 6);
      int fill =
          counts[i] == 0
              ? m.LINE
              : selected || date == null && day.equals(m.today)
                  ? m.ACCENT
                  : mix(m.ACCENT, m.PANEL, .5f);
      m.add(cell, new View(m), 18, height, 0).setBackground(m.shape(fill, 9, 0));
      m.space(cell, 9);
      m.put(
          cell,
          m.center(
              day.equals(m.today) ? "今" : Habit.DAYS[day.getDayOfWeek().getValue() - 1],
              13,
              selected ? m.ACCENT : m.MUTED));
      cell.setSelected(selected);
      cell.setContentDescription(
          dateText(day) + (chains ? "，专注 " + counts[i] + " 分钟" : "，完成 " + counts[i] + " 次"));
      m.tap(
          cell,
          () -> {
            choose(selected ? null : day);
            m.refresh(false);
          });
    }
  }

  private void heading(String name) {
    LinearLayout title = m.section(m.body, date == null ? name : dateText(date) + "的记录");
    if (date != null)
      m.add(
          title,
          m.action(
              "查看全部",
              () -> {
                reset();
                m.refresh(false);
              }),
          W,
          W,
          0);
  }

  void list(List<Store.Entry> entries) {
    boolean past = m.tab == 0;
    LinearLayout box = m.list(m.body);
    int visible = Math.min(past ? entries.size() : limit, entries.size());
    for (int i = 0; i < visible; i++) {
      Store.Entry e = entries.get(i);

      LinearLayout l = m.put(box, m.row());
      m.pad(l, 1, 13);
      l.setMinimumHeight(m.dp(72));
      m.add(l, m.badge(e.icon()), 42, 42, 0);
      m.space(l, 12);
      LinearLayout lines = m.add(l, m.column(), 0, W, 1);
      m.put(lines, m.weight(m.line(e.name(), 16, m.INK), 550));
      m.space(lines, 4);
      String when =
          (past || date != null ? "" : dateText(Habit.date(e.slot())) + "  ")
              + Habit.time(e.slot());
      m.put(lines, m.text(when, 13, m.MUTED));
      if (!e.note().isEmpty()) {
        m.space(lines, 4);
        m.put(lines, m.line(e.note(), 14, m.MUTED));
      }
      m.space(l, 6);
      m.add(
          l,
          m.text(m.statusText(e.status()), 13, e.status() == Store.DONE ? m.ACCENT : m.MUTED),
          W,
          W,
          0);
      m.space(l, 4);
      m.add(l, m.chevron(), 17, 17, 0);
      m.tap(l, 10, () -> m.showEntry(e));
    }
    if (visible < entries.size())
      m.put(
          m.body,
          m.action(
              "显示更多",
              () -> {
                limit += 30;
                m.refresh(false);
              }));
  }
}

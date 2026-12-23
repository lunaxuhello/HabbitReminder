package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Ui.*;

import android.view.*;
import android.widget.*;
import java.util.*;

final class Library {
  private final MainActivity m;

  Library(MainActivity m) {
    this.m = m;
  }

  void draw() {
    if (!m.searching) {
      String[] labels = {"全部", "已暂停", "模板"};
      LinearLayout bar = m.put(m.body, m.row());
      m.pad(bar, 4, 4);
      bar.setBackground(m.shape(m.SOFT, 28, 0));
      for (int i = 0; i < labels.length; i++) {
        int index = i;
        boolean active = m.filter == i;
        TextView t =
            m.add(
                bar,
                m.weight(m.center(labels[i], 14, active ? m.ACCENT : m.MUTED), active ? 600 : 450),
                0,
                W,
                1);
        m.pad(t, 4, 9);
        t.setMinHeight(m.dp(41));
        if (active) {
          t.setBackground(m.shape(m.ACCENT, 25, 0));
          t.setTextColor(m.ON_ACCENT);
        }
        t.setSelected(active);
        m.tap(t, 15, () -> m.selectFilter(index));
      }
      m.space(m.body, 17);
    }
    if (!m.searching && m.filter == 2) {
      templates(8);
      return;
    }
    int visible = 0;
    for (Habit h : m.habits) {
      if ((m.filter == 1 && h.enabled && !m.searching) || !m.matches(h)) continue;
      if (visible++ > 0) m.space(m.body, 12);
      card(h);
    }
    if (m.searching) {
      if (visible > 0) m.section(m.body, "相关模板");
      templates(8);
    } else if (visible == 0) {
      if (m.filter == 0)
        m.empty(R.drawable.empty_cat, "还没有习惯", "从模板挑选，或点下方加号自己创建。", "看看模板", m::templates);
      else
        m.empty(
            R.drawable.empty_cat, "没有暂停的习惯", "暂停后，历史打卡记录仍会保留。", "查看全部", () -> m.selectFilter(0));
    }
  }

  private void card(Habit h) {
    LinearLayout box = m.group(m.body);
    m.inset(box, 16, 14, 10, 15);
    LinearLayout top = m.put(box, m.row());
    ImageView badge = m.add(top, m.badge(h.icon), 44, 44, 0);
    if (!h.enabled) badge.setAlpha(.58f);
    m.space(top, 12);
    LinearLayout words = m.add(top, m.column(), 0, W, 1);
    TextView name = m.put(words, m.bold(m.text(h.name, 17, h.enabled ? m.INK : m.MUTED)));
    name.setMaxLines(2);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    m.space(words, 4);
    m.put(
        words,
        m.text((h.enabled ? "" : "已暂停 · ") + h.repeat() + "  ·  " + h.method(), 13, m.MUTED));
    ImageView more =
        m.add(top, m.button(R.drawable.ic_ellipsis, h.name + "，更多操作", () -> actions(h)), 48, 48, 0);
    more.setColorFilter(m.MUTED);
    m.space(box, 11);
    LinearLayout times = m.put(box, m.row());
    m.add(
        times,
        m.icon(h.enabled ? R.drawable.ic_clock_3 : R.drawable.ic_bell_off, m.MUTED, 3),
        23,
        23,
        0);
    m.space(times, 6);
    StringJoiner time = new StringJoiner("    ");
    for (int t : h.times) time.add(Habit.clock(t));
    TextView hours =
        m.add(
            times,
            m.weight(m.text(time.toString(), 14, h.enabled ? m.ACCENT : m.MUTED), 500),
            0,
            W,
            1);
    hours.setLineSpacing(m.dp(5), 1);
    m.tap(box, 22, () -> m.edit(h.id, -1));
  }

  private void actions(Habit h) {
    m.sheet(
        h.name,
        l -> {
          m.option(
              l,
              R.drawable.ic_square_pen,
              "编辑习惯",
              "",
              m.chevron(),
              () -> {
                m.closeSheet();
                m.edit(h.id, -1);
              });
          m.divider(l, 49);
          m.option(
              l,
              h.enabled ? R.drawable.ic_pause : R.drawable.ic_play,
              h.enabled ? "暂停提醒" : "恢复提醒",
              h.enabled ? "从今天的计划移除，保留已有记录" : "从下个提醒时间开始",
              null,
              () -> {
                m.closeSheet();
                h.enabled = !h.enabled;
                m.r.reset(h);
                m.refresh(false);
                boolean active = h.enabled;
                m.message(
                    active ? "已恢复提醒" : "已暂停提醒",
                    "撤销",
                    () -> {
                      Habit current = m.db.find(h.id);
                      if (current != null && current.enabled == active) {
                        current.enabled = !active;
                        m.r.reset(current);
                        m.refresh(false);
                      }
                    });
              });
          m.divider(l, 49);
          m.option(
              l,
              R.drawable.ic_trash_2,
              "删除习惯",
              "",
              null,
              () -> {
                m.closeSheet();
                m.confirm(
                    "删除「" + h.name + "」？",
                    "将取消所有后续提醒并删除题图，保留打卡记录。",
                    "删除",
                    true,
                    () -> {
                      m.r.cancel(h);
                      m.db.delete(h.id);
                      if (!h.photo.isEmpty()) m.deleteFile(h.photo);
                      m.refresh(false);
                      m.message("习惯已删除", null, null);
                    });
              });
        });
  }

  void templates(int limit) {
    int count = 0;
    LinearLayout box = null;
    for (int i = 0; i < 8 && count < limit; i++) {
      int pos = i;
      Habit h = Habit.template(i);
      if (!m.matches(h)) continue;
      if (box == null) box = m.list(m.body);
      if (count++ > 0) m.divider(box, 58);
      LinearLayout item = m.put(box, m.row());
      item.setMinimumHeight(m.dp(72));
      m.pad(item, 1, 12);
      m.add(item, m.badge(h.icon), 44, 44, 0);
      m.space(item, 12);
      LinearLayout label = m.add(item, m.column(), 0, W, 1);
      m.put(label, m.weight(m.text(h.name, 16, m.INK), 550));
      m.space(label, 4);
      String time = h.times.size() > 1 ? h.schedule() : Habit.clock(h.times.first());
      m.put(label, m.text(time + "  ·  " + h.method(), 13, m.MUTED));
      m.space(item, 6);
      ImageView plus = m.add(item, m.icon(R.drawable.ic_plus, m.ACCENT, 6), 32, 32, 0);
      plus.setBackground(m.shape(m.SOFT, 28, 0));
      m.tap(item, 12, () -> m.edit(0, pos));
      item.setContentDescription("使用" + h.name + "模板，" + time + "，" + h.method());
    }
    if (count == 0) {
      if (m.tab == 0 || m.habits.stream().noneMatch(m::matches))
        m.empty(R.drawable.empty_cat, "没有找到匹配项", "换个名称试试，或直接创建。", "新建习惯", () -> m.edit(0, -1));
      else m.hint(m.body, "没有匹配的模板");
    }
  }
}

package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Ui.*;

import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class ChainHistory {
  static String stamp(long ms, String pattern) {
    return Instant.ofEpochMilli(ms)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern));
  }

  static void list(Ui ui, List<Chain.Event> events, int limit, Runnable more) {
    boolean review = ui instanceof MainActivity;
    int visible = Math.min(events.size(), limit);
    for (int i = 0; i < visible; i++) {
      Chain.Event event = events.get(i);
      LinearLayout row = ui.put(ui.body, ui.row());
      ui.inset(row, 1, 12, 0, 12);
      if (review) ui.add(row, ui.badge(event.icon()), 42, 42, 0);
      else {
        boolean broken = event.kind() == Chain.BREAK || event.kind() == Chain.MISSED;
        int glyph =
            broken
                ? R.drawable.ic_link_break
                : event.kind() == Chain.LINK ? R.drawable.ic_link : R.drawable.ic_alarm_clock;
        ImageView sign =
            ui.add(
                row, ui.icon(glyph, broken ? ui.MUTED : ui.pigment(event.icon()), 10), 42, 42, 0);
        sign.setBackground(ui.shape(ui.SOFT, 14, 0));
      }
      ui.space(row, 12);
      LinearLayout lines = ui.add(row, ui.column(), 0, W, 1);
      ui.put(lines, ui.weight(ui.line(review ? event.name() : event.title(), 16, ui.INK), 550));
      ui.space(lines, 4);
      String when = stamp(event.stamp(), "M月d日 HH:mm");
      String sub =
          review
              ? "  ·  " + event.title()
              : event.kind() == Chain.LINK ? "  ·  " + event.minutes() + " 分钟" : "";
      ui.put(lines, ui.text(when + sub, 13, ui.MUTED));
      if (!event.note().isEmpty()) {
        ui.space(lines, 4);
        ui.put(lines, ui.line(event.note(), 14, ui.MUTED));
      }
      if (!event.photo().isEmpty()) {
        ui.add(
            row,
            ui.button(
                R.drawable.ic_camera,
                "查看打卡照片 " + when,
                () -> PhotoActivity.open(ui, event.photo())),
            48,
            48,
            0);
      }
      ui.add(row, ui.chevron(), 18, 18, 0);
      ui.tap(row, () -> detail(ui, event, review));
    }
    if (events.size() > limit) ui.put(ui.body, ui.action("显示更多", more));
  }

  private static void detail(Ui ui, Chain.Event e, boolean review) {
    ui.sheet(
        e.name(),
        box -> {
          ui.valueRow(box, R.drawable.ic_link, "本次结果", e.title(), null);
          ui.valueRow(
              box, R.drawable.ic_clock_3, "开始时间", stamp(e.started(), "yyyy年M月d日 HH:mm:ss"), null);
          ui.valueRow(
              box, R.drawable.ic_timer, "结束时间", stamp(e.stamp(), "yyyy年M月d日 HH:mm:ss"), null);
          if (e.kind() == Chain.LINK)
            ui.valueRow(box, 0, "专注时长", Chain.duration(e.minutes()), null);
          if (!e.exceptions().isEmpty())
            ui.option(box, R.drawable.ic_shield_check, "使用的判例", e.exceptions(), null, null);
          if (!e.note().isEmpty())
            ui.option(
                box,
                R.drawable.ic_notebook_pen,
                e.kind() == Chain.LINK ? "留给下一环" : "中断原因",
                e.note(),
                null,
                null);
          if (!e.photo().isEmpty())
            ui.option(
                box,
                R.drawable.ic_camera,
                "打卡照片",
                "查看或分享时间水印照片",
                ui.chevron(),
                () -> {
                  ui.closeSheet();
                  PhotoActivity.open(ui, e.photo());
                });
          if (review) {
            ui.space(box, 14);
            ui.put(
                box,
                ui.primary(
                    "查看链条",
                    () -> {
                      ui.closeSheet();
                      ChainActivity.open(ui, e.chainId());
                    }));
          }
        });
  }
}

package com.lunaxu.habbitreminder;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.Serializable;
import java.util.Locale;

/** A link is a completed commitment, not a calendar day. The two streaks are independent. */
record Chain(long id, Plan plan, boolean archived, String next, Stats stats) {
  static final int LINK = 1, BREAK = 2, KEPT = 3, MISSED = 4, EXCUSED = 5;

  /**
   * Every chain can be started by a tap or by the camera shutter. By default the clock keeps
   * running past the chosen duration until the user confirms; stopAtEnd restores a hard deadline.
   */
  record Plan(
      String name,
      int icon,
      String goal,
      int minutes,
      String ritual,
      int window,
      boolean stopAtEnd)
      implements Serializable {
    Plan(String name, int icon, String goal, int minutes, String ritual, int window) {
      this(name, icon, goal, minutes, ritual, window, false);
    }

    boolean valid() {
      return !name.trim().isEmpty()
          && name.length() <= 48
          && icon >= 0
          && icon < Habit.ICONS.length
          && minutes >= 1
          && minutes <= 180
          && window >= 0
          && window <= 60;
    }
  }

  record Stats(
      int streak,
      int best,
      int links,
      int breaks,
      int minutes,
      int reserved,
      int kept,
      int missed) {}

  record Event(
      long id,
      long chainId,
      int kind,
      String name,
      int icon,
      long started,
      long stamp,
      int number,
      int minutes,
      String exceptions,
      String note,
      String photo) {
    String title() {
      return switch (kind) {
        case LINK -> "接上 #" + number;
        case BREAK -> "主链断开";
        case KEPT -> "如约开始 #" + number;
        case MISSED -> "预约链断开";
        default -> "预约获准例外";
      };
    }
  }

  record Moment(long wall, long elapsed, int boot) {
    static Moment now(Context c) {
      return new Moment(
          System.currentTimeMillis(),
          SystemClock.elapsedRealtime(),
          Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1));
    }

    // elapsedRealtime includes deep sleep and is unaffected by time-zone or wall-clock edits.
    long since(Moment start) {
      return boot >= 0 && boot == start.boot && elapsed >= start.elapsed
          ? elapsed - start.elapsed
          : Math.max(0, wall - start.wall);
    }
  }

  record Session(
      long id,
      long chainId,
      boolean booking,
      long started,
      Moment anchor,
      long budget,
      boolean paused,
      String exceptions,
      String photo) {
    long remaining(Moment now) {
      return paused ? budget : Math.max(0, budget - now.since(anchor));
    }

    /** Time focused after the planned budget. Paused and booking sessions never overrun. */
    long overtime(Moment now) {
      return paused ? 0 : Math.max(0, now.since(anchor) - budget);
    }

    String status(Moment now, boolean stopAtEnd) {
      if (paused) return "判例暂停";
      if (remaining(now) > 0) return booking ? "预约中" : "专注中";
      if (booking) return "预约已超时";
      return stopAtEnd ? "待确认完成" : "继续计时中";
    }
  }

  static String clock(long ms) {
    long seconds = (ms + 999) / 1000;
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
  }

  static String duration(int minutes) {
    return minutes < 60
        ? minutes + " 分钟"
        : minutes / 60 + " 小时" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " 分钟");
  }

  static Plan example(int i) {
    return switch (i) {
      case 0 -> new Plan("深度工作", 13, "关掉消息，只做一件事。", 45, "", 0);
      case 1 -> new Plan("沉浸阅读", 1, "从上次折角的那一页开始。", 25, "", 0);
      case 2 -> new Plan("动笔写作", 5, "先写一段，暂时不修改。", 15, "", 0);
      default -> new Plan("", 6, "", 25, "", 0);
    };
  }
}

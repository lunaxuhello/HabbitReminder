package com.lunaxu.habbitreminder;

import java.time.*;
import java.util.*;

final class Habit {
  static final int QUICK = 0, CHOICE = 1, TYPE = 2, DRAW = 3, TIMER = 4, MATH = 5, JOURNAL = 6;
  static final String[] MODES = {"一键打卡", "选择题", "打字复述", "手写打卡", "专注计时", "心算挑战", "一句日记"};
  static final int[] ICONS = {
    R.drawable.ic_droplet,
    R.drawable.ic_book_open,
    R.drawable.ic_dumbbell,
    R.drawable.ic_moon,
    R.drawable.ic_languages,
    R.drawable.ic_pen_line,
    R.drawable.ic_sprout,
    R.drawable.ic_sun,
    R.drawable.ic_footprints,
    R.drawable.ic_apple,
    R.drawable.ic_pill,
    R.drawable.ic_heart,
    R.drawable.ic_music,
    R.drawable.ic_brain,
    R.drawable.ic_coffee,
    R.drawable.ic_wind
  };
  // Small category glyphs distinguish similar tasks. App chrome stays neutral.
  static final int[] COLORS = {
    0xff347dd6, 0xff8056c5, 0xffd27032, 0xff5e65bc,
    0xff26816c, 0xffc45478, 0xff388455, 0xffbc7b12,
    0xff4c7da2, 0xffc75b54, 0xff268587, 0xffbd4f66,
    0xff9561b5, 0xffb06f30, 0xff94624b, 0xff397f9f
  };
  static final int[] MODE_ICONS = {
    R.drawable.ic_circle_check,
    R.drawable.ic_list_checks,
    R.drawable.ic_type,
    R.drawable.ic_pen_line,
    R.drawable.ic_timer,
    R.drawable.ic_calculator,
    R.drawable.ic_notebook_pen
  };
  static final String[] EXAMPLES = {
    "轻点一次，记录完成", "为问题选出正确答案", "照着指定的文字输入", "在画板上写字或画画", "专心做一件事，结束后确认", "算出一道加法题", "写下感受，收进回顾"
  };
  static final String[] NAMES = {
    "喝一杯水", "睡前阅读", "起身拉伸", "早点睡觉", "学习英语", "手写练习", "记录心情", "早起动脑", "散步", "健康饮食", "按时用药", "关心家人",
    "练习乐器", "复习", "休息", "深呼吸"
  };
  static final String[] DAYS = {"一", "二", "三", "四", "五", "六", "日"};
  long id;
  String name = "", prompt = "", answer = "", options = "", photo = "";
  boolean enabled = true, alarm = false;
  int icon, mode, days = 127, interval = 10, retries = 2, duration = 5;
  TreeSet<Integer> times = new TreeSet<>();
  // Local date and minute identify an occurrence across snoozes and clock changes.
  long slot = -1, trigger;
  int stage, snoozes;

  static Habit template(int i) {
    Habit h = new Habit();
    if (i < 0) {
      h.times.add((minute(LocalTime.now()) + 10) % 1440);
      return h;
    }
    h.icon = i;
    h.name = NAMES[i];
    h.times.add(new int[] {540, 1290, 900, 1380, 480, 1200, 1260, 420}[i]);
    switch (i) {
      case 0 -> {
        h.times.add(840);
        h.times.add(1020);
      }
      case 1 -> {
        h.mode = TIMER;
        h.prompt = "放下手机，安静读几页书。";
        h.duration = 15;
      }
      case 2 -> {
        h.mode = TIMER;
        h.duration = 2;
        h.prompt = "站起来，放松肩颈，活动一下。";
      }
      case 3 -> {
        h.mode = CHOICE;
        h.prompt = "准备睡觉了吗？";
        h.options = "已放下手机，准备入睡\n还要再刷一会儿";
        h.answer = "0";
      }
      case 4 -> {
        h.mode = TYPE;
        h.prompt = "跟读并输入今天的句子";
        h.answer = "Small steps make a difference.";
      }
      case 5 -> {
        h.mode = DRAW;
        h.prompt = "请写下「坚持」。";
      }
      case 6 -> {
        h.mode = JOURNAL;
        h.prompt = "今天最值得记住的一件小事是什么？";
      }
      case 7 -> h.mode = MATH;
    }
    return h;
  }

  static int minute(LocalTime time) {
    return time.getHour() * 60 + time.getMinute();
  }

  static String clock(int m) {
    return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60);
  }

  static long key(LocalDate d, int m) {
    return d.toEpochDay() * 1440 + m;
  }

  static LocalDate date(long key) {
    return LocalDate.ofEpochDay(key / 1440);
  }

  static String time(long key) {
    return clock((int) (key % 1440));
  }

  static long millis(long key, ZoneId zone) {
    return date(key).atStartOfDay().plusMinutes(key % 1440).atZone(zone).toInstant().toEpochMilli();
  }

  boolean on(LocalDate day) {
    return (days & (1 << (day.getDayOfWeek().getValue() - 1))) != 0;
  }

  String repeat() {
    if (days == 127) return "每天";
    if (days == 31) return "周一至周五";
    if (days == 96) return "周末";
    StringJoiner b = new StringJoiner("、", "周", "");
    for (int i = 0; i < 7; i++) if ((days & (1 << i)) != 0) b.add(DAYS[i]);
    return b.toString();
  }

  String method() {
    return mode == TIMER ? "专注 " + duration + " 分钟" : MODES[mode];
  }

  String schedule() {
    if (times.size() > 1) return repeat() + " · " + times.size() + " 次";
    return clock(times.first()) + " · " + repeat();
  }

  long next(long from, long afterSlot, ZoneId zone, java.util.function.LongPredicate resolved) {
    LocalDate day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate();
    for (int i = 0; i < 15; i++, day = day.plusDays(1)) {
      if (!on(day)) continue;
      for (int t : times) {
        long k = key(day, t);
        if (k > afterSlot && millis(k, zone) >= from && !resolved.test(k)) return k;
      }
    }
    throw new IllegalStateException("No available occurrence");
  }

  void move(long target, ZoneId zone) {
    slot = target;
    trigger = millis(slot, zone);
    stage = snoozes = 0;
  }

  long expires(ZoneId zone) {
    long boundary = millis(key(date(slot).plusDays(1), 0), zone);
    for (int t : times)
      if (t > slot % 1440) boundary = Math.min(boundary, millis(key(date(slot), t), zone));
    return Math.min(boundary, millis(slot, zone) + 3 * 3600000L);
  }

  static boolean quiet(int now, int start, int end) {
    return start < end ? now >= start && now < end : now >= start || now < end;
  }
}

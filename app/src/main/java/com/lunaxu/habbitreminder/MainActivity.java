package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.List;

public final class MainActivity extends Ui {
  static final String[] TABS = {"今天", "习惯库", "统计", "设置"};
  static final int[] NAV = {
    R.drawable.ic_house,
    R.drawable.ic_layout_grid,
    R.drawable.ic_chart_column,
    R.drawable.ic_settings
  };
  int tab, filter;
  LocalDate selected = LocalDate.now(), today = selected;
  List<Habit> habits;
  EditText search;
  String query = "";
  final Handler handler = new Handler(Looper.getMainLooper());
  final Runnable update =
      new Runnable() {
        @Override
        public void run() {
          int y = scroll.getScrollY();
          if (!today.equals(LocalDate.now())) selected = today = LocalDate.now();
          if (tab == 0 && !search.hasFocus()) {
            render();
            scroll.post(() -> scroll.scrollTo(0, y));
          }
          handler.postDelayed(this, 30000);
        }
      };

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (state != null) {
      tab = state.getInt("tab");
      filter = state.getInt("filter");
      selected = LocalDate.ofEpochDay(state.getLong("day"));
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putInt("tab", tab);
    out.putInt("filter", filter);
    out.putLong("day", selected.toEpochDay());
  }

  @Override
  protected void onResume() {
    super.onResume();
    r = new Reminders(this);
    r.restore(false);
    if (!today.equals(LocalDate.now())) selected = today = LocalDate.now();
    render();
    handler.postDelayed(update, 30000);
  }

  @Override
  protected void onPause() {
    handler.removeCallbacks(update);
    super.onPause();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    super.onRequestPermissionsResult(code, p, result);
    render();
  }

  void go(int i) {
    tab = i;
    query = "";
    selected = today;
    filter = 0;
    render();
  }

  void edit(long id, int template) {
    startActivity(
        new Intent(this, EditorActivity.class).putExtra("id", id).putExtra("template", template));
  }

  void render() {
    habits = db.all();
    LinearLayout top = header(TABS[tab], this::drawer, true);
    if (tab < 2) {
      add(top, button(R.drawable.ic_plus, "新建习惯", () -> edit(0, -1)), 48, 48, 0);
      add(top, button(R.drawable.ic_ellipsis, "更多", this::more), 48, 48, 0);
      searchBar();
    }
    switch (tab) {
      case 0 -> home();
      case 1 -> library();
      case 2 -> statistics();
      case 3 -> settings();
    }
    LinearLayout nav = put(base, row());
    pad(nav, 19, 8);
    for (int i = 0; i < 4; i++) {
      int pos = i;
      FrameLayout cell = add(nav, new FrameLayout(this), 0, 48, 1);
      ImageView v = icon(NAV[i], tab == i ? INK : 0xff969696, 8);
      if (tab == i) v.setBackground(shape(SOFT, 32, 0));
      cell.addView(v, new FrameLayout.LayoutParams(dp(62), dp(40), Gravity.CENTER));
      cell.setContentDescription(TABS[i]);
      cell.setSelected(i == tab);
      tap(cell, () -> go(pos));
    }
  }

  void more() {
    new AlertDialog.Builder(this)
        .setItems(
            new String[] {"从模板新建", "提醒权限", "发送测试通知", "查看打卡记录"},
            (d, i) -> {
              switch (i) {
                case 0 -> {
                  tab = 1;
                  filter = 2;
                  query = "";
                  render();
                }
                case 1 -> go(3);
                case 2 -> test();
                case 3 -> go(2);
              }
            })
        .show();
  }

  void drawer() {
    Dialog d = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    LinearLayout panel = column();
    panel.setBackgroundColor(PAPER);
    panel.setPadding(dp(24), dp(40), dp(20), dp(15));
    d.setContentView(panel);
    Window w = d.getWindow();
    w.setGravity(Gravity.START);
    w.setLayout(Math.min(dp(350), (int) (getResources().getDisplayMetrics().widthPixels * .88)), F);
    w.setWindowAnimations(android.R.style.Animation_Dialog);
    for (int i = 0; i < 4; i++) {
      int pos = i;
      LinearLayout l = add(panel, row(), F, 56, 0);
      add(l, icon(NAV[i], INK, 2), 30, 30, 0);
      space(l, 18);
      put(l, text(TABS[i], 22, INK));
      tap(
          l,
          () -> {
            d.dismiss();
            go(pos);
          });
    }
    section(panel, "我的习惯");
    ScrollView list = add(panel, new ScrollView(this), F, 0, 1);
    LinearLayout saved = column();
    list.addView(saved);
    for (Habit h : habits) {
      TextView t = add(saved, line(h.name, 16, INK), F, 48, 0);
      tap(
          t,
          () -> {
            d.dismiss();
            edit(h.id, -1);
          });
    }
    if (habits.isEmpty()) hint(saved, "还没有习惯");
    LinearLayout bottom = put(panel, row());
    LinearLayout create = add(bottom, row(), W, 50, 0);
    pad(create, 17, 0);
    create.setBackground(shape(BLUE, 30, 0));
    add(create, icon(R.drawable.ic_square_pen, WHITE, 0), 22, 22, 0);
    space(create, 9);
    add(create, text("新建", 16, WHITE), W, W, 0);
    tap(
        create,
        () -> {
          d.dismiss();
          edit(0, -1);
        });
    flex(bottom);
    LinearLayout right = add(bottom, row(), W, 48, 0);
    surface(right, 25);
    add(
        right,
        button(
            R.drawable.ic_search,
            "搜索",
            () -> {
              d.dismiss();
              go(1);
              search.requestFocus();
              search.post(
                  () ->
                      getSystemService(android.view.inputmethod.InputMethodManager.class)
                          .showSoftInput(search, 0));
            }),
        48,
        48,
        0);
    add(
        right,
        button(
            R.drawable.ic_settings,
            "设置",
            () -> {
              d.dismiss();
              go(3);
            }),
        48,
        48,
        0);
    d.show();
  }

  void searchBar() {
    LinearLayout holder = put(base, row());
    pad(holder, 20, 2);
    LinearLayout l = add(holder, row(), F, 52, 0);
    surface(l, 28);
    add(l, icon(R.drawable.ic_search, INK, 12), 48, 48, 0);
    search = add(l, field(query, tab == 0 ? "搜索习惯" : "在习惯库中搜索", 60, true), 0, F, 1);
    search.setGravity(Gravity.CENTER);
    search.setBackground(null);
    pad(search, 0, 0);
    ImageView mic = add(l, button(R.drawable.ic_mic, "语音搜索", () -> {}), 48, 48, 0);
    Runnable iconUpdate =
        () -> {
          mic.setImageResource(query.isEmpty() ? R.drawable.ic_mic : R.drawable.ic_x);
          mic.setContentDescription(query.isEmpty() ? "语音搜索" : "清空");
        };
    iconUpdate.run();
    tap(
        mic,
        () -> {
          if (query.isEmpty()) {
            try {
              startActivityForResult(
                  new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                      .putExtra(
                          RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                          RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
                  32);
            } catch (ActivityNotFoundException ex) {
              toast("设备未安装语音输入服务");
            }
          } else search.setText("");
        });
    search.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

          public void onTextChanged(CharSequence s, int a, int b, int c) {}

          public void afterTextChanged(android.text.Editable e) {
            query = e.toString().trim();
            iconUpdate.run();
            body.removeAllViews();
            if (tab == 0) home();
            else library();
            scroll.scrollTo(0, 0);
          }
        });
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == 32 && result == RESULT_OK && data != null) {
      List<String> a = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
      if (a != null && !a.isEmpty()) query = a.get(0);
    }
  }

  boolean matches(Habit h) {
    return (h.name + Habit.MODES[h.mode] + h.prompt)
        .toLowerCase(Locale.ROOT)
        .contains(query.toLowerCase(Locale.ROOT));
  }

  record Task(Habit h, long key, int status) {}

  void home() {
    LinearLayout month = put(body, row());
    add(
        month,
        bold(text(selected.getMonthValue() + " 月 " + selected.getDayOfMonth() + " 日", 21, INK)),
        0,
        W,
        1);
    if (!selected.equals(today)) add(month, pill("回到今天", false, () -> go(0)), W, W, 0);
    add(
        month,
        button(
            R.drawable.ic_calendar_days,
            "选择日期",
            () ->
                new DatePickerDialog(
                        this,
                        (p, y, m, d) -> {
                          selected = LocalDate.of(y, m + 1, d);
                          render();
                        },
                        selected.getYear(),
                        selected.getMonthValue() - 1,
                        selected.getDayOfMonth())
                    .show()),
        44,
        44,
        0);
    space(body, 8);
    LinearLayout week = put(body, row());
    for (int i = 0; i < 7; i++) {
      LocalDate date = selected.plusDays(1 - selected.getDayOfWeek().getValue() + i);
      boolean active = selected.equals(date);
      LinearLayout day = add(week, column(), 0, 68, 1);
      day.setGravity(Gravity.CENTER);
      if (active) day.setBackground(shape(INK, 25, 0));
      put(day, center(Habit.DAYS[i], 12, active ? WHITE : GRAY));
      space(day, 6);
      put(
          day,
          bold(
              center(
                  "" + date.getDayOfMonth(),
                  17,
                  active ? WHITE : date.equals(today) ? BLUE : INK)));
      tap(
          day,
          () -> {
            selected = date;
            render();
          });
    }
    if (!habits.isEmpty() && !r.nm.areNotificationsEnabled()) {
      space(body, 14);
      TextView t = put(body, pill("通知未开启，点此允许提醒", true, this::permission));
      t.setTextColor(BLUE);
    }
    if (selected.isBefore(today)) {
      section(body, "打卡记录");
      history(db.history(Habit.key(selected, 0), Habit.key(selected.plusDays(1), 0)), 100);
      return;
    }
    ArrayList<Task> tasks = new ArrayList<>();
    int done = 0;
    for (Habit h : habits)
      if (h.enabled && h.on(selected) && matches(h)) {
        for (int m : h.times) {
          long k = Habit.key(selected, m);
          int status = db.status(h.id, k);
          if (status == Store.DONE) done++;
          tasks.add(new Task(h, k, status));
        }
      }
    tasks.sort(Comparator.comparingLong(Task::key));
    if (!tasks.isEmpty()) {
      section(
          body,
          selected.equals(today)
              ? "今日进度   " + done + " / " + tasks.size()
              : "计划提醒   " + tasks.size() + " 次");
      for (Task task : tasks) {
        Habit h = task.h();
        int s = task.status();
        String status =
            s == Store.DONE
                ? "已完成"
                : s == Store.SKIP ? "已跳过" : s == Store.MISSED ? "可补打卡" : Habit.MODES[h.mode];
        if (s == 0 && h.slot == task.key() && h.stage > 0) status = "待回应 · " + status;
        if (s == 0
            && h.slot == task.key()
            && h.snoozes > 0
            && h.trigger > System.currentTimeMillis()
            && h.stage <= h.retries)
          status =
              "再次提醒 "
                  + Habit.clock(
                      Habit.minute(Instant.ofEpochMilli(h.trigger).atZone(r.zone).toLocalTime()));
        int symbol =
            s == Store.DONE
                ? R.drawable.ic_circle_check
                : s == Store.SKIP ? R.drawable.ic_minus : R.drawable.ic_circle;
        ImageView mark = icon(symbol, s == Store.DONE ? GREEN : 0xffababab, 10);
        Runnable click =
            () -> {
              if (!selected.equals(today)) {
                edit(h.id, -1);
                return;
              }
              if (s == Store.DONE || s == Store.SKIP) {
                toast(statusText(s));
                return;
              }
              startActivity(CheckInActivity.intent(this, h, task.key()));
            };
        LinearLayout row =
            item(body, badge(h.icon), h.name, Habit.time(task.key()) + "   " + status, mark, click);
        row.setOnLongClickListener(
            v -> {
              edit(h.id, -1);
              return true;
            });
      }
    } else if (!habits.isEmpty()) {
      section(body, query.isEmpty() ? "这一天没有安排" : "没有匹配的安排");
    }
    if (tasks.isEmpty()) {
      TextView heading = section(body, "推荐习惯  ›");
      tap(
          heading,
          () -> {
            tab = 1;
            filter = 2;
            render();
          });
      templateList();
    }
  }

  void templateList() {
    int count = 0;
    for (int i = 0; i < 8; i++) {
      int pos = i;
      Habit h = Habit.template(i);
      if (!matches(h)) continue;
      count++;
      item(
          body,
          badge(h.icon),
          h.name,
          Habit.MODES[h.mode]
              + " · "
              + (h.times.size() > 1 ? "每天 " + h.times.size() + " 次" : Habit.clock(h.times.first())),
          icon(R.drawable.ic_plus, GRAY, 10),
          () -> edit(0, pos));
    }
    if (count == 0) hint(body, "没有匹配的模板，可点右上角新建");
  }

  void library() {
    LinearLayout tabs = put(body, row());
    String[] labels = {"全部", "已暂停", "模板"};
    for (int i = 0; i < 3; i++) {
      int pos = i;
      add(
          tabs,
          pill(
              labels[i],
              filter == i,
              () -> {
                filter = pos;
                render();
              }),
          W,
          W,
          0);
      space(tabs, 5);
    }
    space(body, 16);
    if (filter == 2) {
      templateList();
      return;
    }
    int n = 0;
    LinearLayout line = null;
    for (Habit h : habits) {
      if ((filter == 1 && h.enabled) || !matches(h)) continue;
      if (n++ % 2 == 0) {
        line = put(body, row());
        space(body, 16);
      } else space(line, 16);
      LinearLayout card = add(line, column(), 0, 168, 1);
      surface(card, 24);
      pad(card, 13, 14);
      FrameLayout top = add(card, new FrameLayout(this), F, 0, 1);
      top.addView(
          icon(Habit.ICONS[h.icon], Habit.COLORS[h.icon], 2),
          new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
      ImageView toggle =
          button(
              h.enabled ? R.drawable.ic_pause : R.drawable.ic_play,
              h.enabled ? "暂停" : "恢复",
              () -> {
                h.enabled = !h.enabled;
                r.reset(h);
                render();
              });
      toggle.setColorFilter(GRAY);
      top.addView(toggle, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END));
      put(card, line(h.name, 16, INK));
      space(card, 4);
      put(card, line(h.enabled ? h.schedule() : "已暂停", 13, GRAY));
      tap(card, () -> edit(h.id, -1));
    }
    if (n % 2 == 1) {
      space(line, 16);
      flex(line);
    }
    if (n == 0) {
      hint(body, filter == 1 ? "没有暂停的习惯" : "还没有匹配的习惯");
      if (filter == 0) {
        section(body, "从模板开始");
        templateList();
      }
    }
  }

  String statusText(int s) {
    return s == Store.DONE ? "已完成" : s == Store.MISSED ? "未回应" : "已跳过";
  }

  void history(List<Store.Entry> entries, int limit) {
    if (entries.isEmpty()) hint(body, "暂时没有记录");
    for (Store.Entry e : entries.subList(0, Math.min(limit, entries.size()))) {
      LocalDate d = Habit.date(e.slot());
      String date = d.getMonthValue() + " 月 " + d.getDayOfMonth() + " 日  " + Habit.time(e.slot());
      item(
          body,
          badge(e.icon()),
          e.name(),
          date + " · " + statusText(e.status()),
          icon(R.drawable.ic_chevron_right, GRAY, 12),
          () -> {
            String stamp =
                Instant.ofEpochMilli(e.stamp())
                    .atZone(ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"));
            new AlertDialog.Builder(this)
                .setTitle(e.name())
                .setMessage(
                    "计划  "
                        + date
                        + "\n"
                        + statusText(e.status())
                        + "  "
                        + stamp
                        + (e.note().isEmpty() ? "" : "\n\n" + e.note()))
                .setPositiveButton("知道了", null)
                .show();
          });
    }
    if (entries.size() > limit)
      put(
          body,
          pill(
              "显示更多",
              true,
              () -> {
                body.removeAllViews();
                history(entries, limit + 50);
              }));
  }

  void statistics() {
    List<Store.Entry> entries = db.history(0, Habit.key(today.plusDays(1), 0));
    Set<LocalDate> dates = new HashSet<>();
    int total = 0;
    int[] counts = new int[7];
    for (Store.Entry e : entries)
      if (e.status() == Store.DONE) {
        LocalDate day = Habit.date(e.slot());
        dates.add(day);
        total++;
        int diff = (int) (today.toEpochDay() - day.toEpochDay());
        if (diff < 7) counts[6 - diff]++;
      }
    int streak = 0;
    LocalDate d = dates.contains(today) ? today : today.minusDays(1);
    while (dates.contains(d)) {
      streak++;
      d = d.minusDays(1);
    }
    LinearLayout summary = put(body, row());
    surface(summary, 24);
    pad(summary, 10, 22);
    String[] labels = {"累计完成", "打卡天数", "连续天数"};
    int[] values = {total, dates.size(), streak};
    for (int i = 0; i < 3; i++) {
      LinearLayout cell = add(summary, column(), 0, W, 1);
      put(cell, bold(center("" + values[i], 26, INK)));
      space(cell, 6);
      put(cell, center(labels[i], 13, GRAY));
    }
    section(body, "近 7 天 · 完成次数");
    LinearLayout chart = add(body, row(), F, 170, 0);
    surface(chart, 24);
    pad(chart, 10, 16);
    int max = 1;
    for (int n : counts) max = Math.max(max, n);
    for (int i = 0; i < 7; i++) {
      LinearLayout col = add(chart, column(), 0, F, 1);
      col.setGravity(Gravity.CENTER_HORIZONTAL);
      flex(col);
      put(col, center("" + counts[i], 13, GRAY));
      space(col, 6);
      View bar = add(col, new View(this), 16, 4 + counts[i] * 77 / max, 0);
      bar.setBackground(shape(counts[i] == 0 ? SOFT : i == 6 ? BLUE : INK, 8, 0));
      space(col, 8);
      put(
          col,
          center(
              i == 6 ? "今" : Habit.DAYS[today.minusDays(6 - i).getDayOfWeek().getValue() - 1],
              13,
              GRAY));
    }
    section(body, "打卡记录");
    history(entries, 30);
  }

  void test() {
    if (!r.nm.areNotificationsEnabled()) {
      permission();
      return;
    }
    if (r.nm.getNotificationChannel(Reminders.STRONG).getImportance()
        == NotificationManager.IMPORTANCE_NONE) {
      toast("加强提醒已关闭，请在通知设置中开启");
      permission();
      return;
    }
    r.test();
  }

  void option(int icon, String name, String description, Runnable action) {
    item(
        body,
        icon(icon, INK, 10),
        name,
        description,
        icon(R.drawable.ic_chevron_right, GRAY, 12),
        action);
  }

  void timeSetting(String key, String title, int defaultValue) {
    int m = r.prefs.getInt(key, defaultValue);
    option(
        R.drawable.ic_clock_3,
        title,
        Habit.clock(m),
        () ->
            new TimePickerDialog(
                    this,
                    (v, h, min) -> {
                      r.prefs.edit().putInt(key, h * 60 + min).apply();
                      r.restore(false);
                      render();
                    },
                    m / 60,
                    m % 60,
                    true)
                .show());
  }

  void settings() {
    section(body, "提醒权限");
    option(
        R.drawable.ic_bell,
        "通知与声音",
        r.nm.areNotificationsEnabled() ? "已允许 · 管理各级铃声和振动" : "未开启 · 点此授权",
        this::permission);
    if (Build.VERSION.SDK_INT >= 31)
      option(
          R.drawable.ic_alarm_clock,
          "闹钟和提醒",
          r.exact() ? "已允许精确定时" : "未开启 · 省电时可能延迟",
          () -> system(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri())));
    if (Build.VERSION.SDK_INT >= 34)
      option(
          R.drawable.ic_lock,
          "全屏闹钟",
          r.fullscreen() ? "已允许 · 仅对开启闹钟的习惯生效" : "未允许 · 将使用通知",
          () ->
              system(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri())));
    boolean unrestricted =
        getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    option(
        R.drawable.ic_shield_check,
        "后台运行",
        unrestricted ? "电池优化已豁免" : "若经常延迟，可检查电池和自启动设置",
        () -> system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())));
    option(R.drawable.ic_bell_ring, "发送测试通知", "立即检查加强提醒", this::test);
    section(body, "提醒偏好");
    int delay = r.prefs.getInt("delay", 5);
    option(
        R.drawable.ic_timer,
        "稍后提醒",
        delay + " 分钟 · 每次最多延后 3 次",
        () -> {
          int[] times = {5, 10, 15, 30};
          new AlertDialog.Builder(this)
              .setTitle("稍后提醒")
              .setItems(
                  new String[] {"5 分钟", "10 分钟", "15 分钟", "30 分钟"},
                  (d, i) -> {
                    r.prefs.edit().putInt("delay", times[i]).apply();
                    render();
                  })
              .show();
        });
    Switch quiet = new Switch(this);
    quiet.setChecked(r.prefs.getBoolean("quiet", false));
    quiet.setContentDescription("安静时段");
    item(body, icon(R.drawable.ic_moon, INK, 10), "安静时段", "只发静默通知，暂停全屏和闹铃", quiet, quiet::toggle);
    quiet.setOnCheckedChangeListener(
        (v, on) -> {
          r.prefs.edit().putBoolean("quiet", on).apply();
          r.restore(false);
          render();
        });
    if (quiet.isChecked()) {
      timeSetting("start", "开始时间", 1320);
      timeSetting("end", "结束时间", 420);
      hint(body, "开始和结束相同时，全天保持安静。");
    }
    section(body, "关于 habbitReminder");
    hint(
        body,
        "习惯、题图和日记仅存储在本机，卸载后清除。语音搜索由手机的语音服务处理。\n\n锁屏弹出、铃声和到达时间受系统权限、勿扰模式和厂商省电策略影响。强行停止后请重新打开应用。");
  }
}

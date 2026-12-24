package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.os.*;
import android.speech.RecognizerIntent;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class MainActivity extends Ui {
  static final String[] TABS = {"习惯", "链条", "回顾", "设置"};
  static final int[] NAV = {
    R.drawable.ic_layout_grid,
    R.drawable.ic_link,
    R.drawable.ic_chart_column,
    R.drawable.ic_settings
  };
  static final int EDIT = 101, CHECK = 102, VOICE = 103, CHAIN = 104;
  int tab, filter;
  boolean library, archived;
  private LinearLayout timerBar;
  private TextView timerValue;
  private Chain.Session active;
  private Chain activeChain;
  LocalDate selected = LocalDate.now(), today = selected;
  final int[] positions = new int[5];
  List<Habit> habits;
  LinearLayout page, top, nav;
  final Review review = new Review(this);
  final AgendaMotion agenda = new AgendaMotion(this);
  long nextTimer = Long.MAX_VALUE;
  EditText search;
  boolean searching, restored, showDone = true, showSkipped = false;
  String query = "";
  long revision;
  int statusFilter;
  String confirmation;
  long resultId, resultSlot;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable update =
      new Runnable() {
        @Override
        public void run() {
          boolean newDay = !today.equals(LocalDate.now());
          if (newDay) {
            dayChanged();
            render();
          }
          // Notifications can be answered outside this activity. Avoid replacing the page on every
          // tick.
          if (revision != db.revision || System.currentTimeMillis() >= nextTimer) refresh(false);
          tickSession();
          handler.postDelayed(this, active == null ? 5000 : 1000);
        }
      };

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (state == null && getIntent().getBooleanExtra("chains", false)) tab = 1;
    if (state != null) {
      statusFilter = state.getInt("statusFilter");
      tab = state.getInt("tab");
      library = state.getBoolean("library");
      archived = state.getBoolean("archived");
      filter = state.getInt("filter");
      selected = LocalDate.ofEpochDay(state.getLong("day", today.toEpochDay()));
      searching = state.getBoolean("searching");
      query = state.getString("query", "");
      showDone = state.getBoolean("showDone", true);
      showSkipped = state.getBoolean("showSkipped");
      int[] saved = state.getIntArray("positions");
      if (saved != null)
        System.arraycopy(saved, 0, positions, 0, Math.min(saved.length, positions.length));
      review.restore(state);
    }
    page = add(base, column(), F, 0, 1);
    timerBar = put(base, row());
    nav = put(base, row());
    nav.setBackgroundColor(PAPER);
    pad(nav, 8, 7);
    nav.setMinimumHeight(dp(72));
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    if (!searching && scroll != null) positions[positionIndex()] = scroll.getScrollY();
    out.putIntArray("positions", positions);
    out.putInt("statusFilter", statusFilter);
    out.putInt("tab", tab);
    out.putBoolean("library", library);
    out.putBoolean("archived", archived);
    out.putInt("filter", filter);
    out.putLong("day", selected.toEpochDay());
    out.putBoolean("searching", searching);
    out.putString("query", query);
    out.putBoolean("showDone", showDone);
    out.putBoolean("showSkipped", showSkipped);
    review.save(out);
  }

  private void dayChanged() {
    selected = today = LocalDate.now();
    positions[0] = positions[2] = 0;
    statusFilter = 0;
    review.reset();
  }

  @Override
  protected void onResume() {
    super.onResume();
    boolean first = !restored;
    boolean newDay = !today.equals(LocalDate.now());
    if (newDay) dayChanged();
    // Re-arm on first launch and on return from system settings, not after each check-in.
    if (first || newDay || tab == 3 || !r.zone.equals(ZoneId.systemDefault())) {
      r = new Reminders(this);
      r.restore(false);
    }
    if (first
        || newDay
        || tab == 3
        || (searching && search != null && !query.equals(search.getText().toString().trim()))) {
      render();
    } else if (resultId > 0 && tab == 0) {
      agenda.refresh();
    } else if (revision != db.revision || confirmation != null || tab < 2) {
      refresh(false);
    }
    restored = true;
    if (confirmation != null) {
      if (resultId > 0) {
        Store.Entry e = db.entry(resultId, resultSlot);
        if (e != null) report(e);
      } else message(confirmation, null, null);
      confirmation = null;
      resultId = 0;
    }
    handler.removeCallbacks(update);
    handler.postDelayed(update, active == null ? 5000 : 1000);
  }

  @Override
  protected void onPause() {
    handler.removeCallbacks(update);
    if (!searching && scroll != null) positions[positionIndex()] = scroll.getScrollY();
    super.onPause();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    super.onRequestPermissionsResult(code, p, result);
    if (body != null) refresh(false);
  }

  void go(int i) {
    if (tab == i && !searching && scroll != null) {
      if (tab == 0 && library) showLibrary(false);
      else if (tab == 0 && statusFilter != 0) filterToday(0);
      else if (tab == 0 && !selected.equals(today)) select(today);
      else scroll.smoothScrollTo(0, 0);
      return;
    }
    if (!searching && scroll != null) positions[positionIndex()] = scroll.getScrollY();
    searching = false;
    query = "";
    hideInput();
    dismissSnack(false);
    tab = i;
    render();
    reveal(page, 6);
  }

  private int positionIndex() {
    return tab == 0 && library ? 4 : tab;
  }

  void manageHabits() {
    filter = 0;
    positions[4] = 0;
    showLibrary(true);
  }

  private void showLibrary(boolean show) {
    if (scroll != null && !searching) positions[positionIndex()] = scroll.getScrollY();
    searching = false;
    query = "";
    hideInput();
    dismissSnack(false);
    library = show;
    render();
    reveal(page, 6);
  }

  void newChain(int template) {
    startActivityForResult(ChainEditorActivity.intent(this, 0, template), CHAIN);
  }

  void edit(long id, int template) {
    startActivityForResult(
        new Intent(this, EditorActivity.class).putExtra("id", id).putExtra("template", template),
        EDIT);
  }

  void check(Habit h, long slot) {
    startActivityForResult(CheckInActivity.intent(this, h, slot), CHECK);
  }

  void pickDate() {
    LocalDate from = tab == 2 ? (review.date == null ? today : review.date) : selected;
    DatePickerDialog picker =
        new DatePickerDialog(
            this,
            (p, y, m, d) -> {
              LocalDate date = LocalDate.of(y, m + 1, d);
              if (tab == 2) {
                if (date.isAfter(today)) {
                  message("回顾只能查看今天和过去的记录", null, null);
                  return;
                }
                review.choose(date);
                refresh(true);
              } else select(date);
            },
            from.getYear(),
            from.getMonthValue() - 1,
            from.getDayOfMonth());
    picker.getDatePicker().setFirstDayOfWeek(Calendar.MONDAY);
    if (tab == 2) picker.getDatePicker().setMaxDate(System.currentTimeMillis());
    picker.show();
  }

  void select(LocalDate day) {
    if (selected.equals(day)) return;
    if (searching) {
      hideInput();
      searching = false;
      query = "";
    }
    LocalDate previous = selected;
    selected = day;
    statusFilter = 0;
    showDone = true;
    showSkipped = false;
    dismissSnack(false);
    positions[0] = 0;
    render();
    if (!motion() || !body.isAttachedToWindow()) return;
    boolean changedWeek =
        !previous
            .minusDays(previous.getDayOfWeek().getValue() - 1)
            .equals(day.minusDays(day.getDayOfWeek().getValue() - 1));
    int offset = dp(previous.isBefore(day) ? 22 : -22);
    // Within the same week the day strip stays anchored to the finger.
    for (int i = changedWeek ? 0 : 1; i < body.getChildCount(); i++) {
      View child = body.getChildAt(i);
      if (child instanceof Space) continue;
      child.setAlpha(.35f);
      child.setTranslationX(offset);
      child.animate().translationX(0).alpha(1).setDuration(225).setInterpolator(EASE).start();
    }
  }

  void filterToday(int index) {
    statusFilter = statusFilter == index ? 0 : index;
    handleBack(statusFilter == 0 ? null : () -> filterToday(0));
    agenda.refresh();
    scroll.smoothScrollTo(0, 0);
  }

  void selectFilter(int index) {
    if (index == filter) return;
    filter = index;
    refresh(true);
    reveal(body, 4);
  }

  void templates() {
    filter = 2;
    positions[4] = 0;
    if (library) refresh(true);
    else showLibrary(true);
  }

  void render() {
    page.removeAllViews();
    search = null;
    top = put(page, row());
    pad(top, gutter(), 6);
    top.setMinimumHeight(dp(68));
    if (searching) searchBar();
    else toolbar();
    content(page);
    if (!searching && tab == 0 && library) handleBack(() -> showLibrary(false));
    else if (!searching && tab == 0 && statusFilter != 0) handleBack(() -> filterToday(0));
    else if (!searching && tab == 0 && !selected.equals(today)) handleBack(() -> select(today));
    else if (searching) handleBack(() -> toggleSearch(false));
    else if (tab != 0) handleBack(() -> go(0));
    else handleBack(null);
    renderPage();
    if (!searching) restorePosition(positions[positionIndex()]);
    navigation();
  }

  private void restorePosition(int y) {
    ScrollView view = scroll;
    if (y > 0)
      view.post(
          () -> {
            if (view == scroll) view.scrollTo(0, y);
          });
  }

  void refresh(boolean reset) {
    int y = reset ? 0 : scroll.getScrollY();
    if (!searching) positions[positionIndex()] = y;
    body.removeAllViews();
    renderPage();
    if (reset) scroll.scrollTo(0, 0);
    else if (y > 0) restorePosition(y);
  }

  private void renderPage() {
    agenda.clear();
    nextTimer = Long.MAX_VALUE;
    habits = db.all();
    revision = db.revision;
    sessionBar();
    scroll.setFillViewport(false);
    switch (tab) {
      case 0 -> {
        if (library) new Library(this).draw();
        else new Agenda(this).draw();
      }
      case 1 -> new ChainPage(this).draw();
      case 2 -> review.draw();
      case 3 -> new Preferences(this).draw();
    }
  }

  private void sessionBar() {
    active = db.chains.session();
    activeChain = active == null ? null : db.chains.find(active.chainId());
    timerBar.removeAllViews();
    timerBar.setVisibility(active == null ? View.GONE : View.VISIBLE);
    if (active == null) return;
    Chain chain = activeChain;
    pad(timerBar, gutter(), 3);
    LinearLayout bar = add(timerBar, row(), F, W, 0);
    surface(bar, 18);
    bar.setMinimumHeight(dp(54));
    pad(bar, 13, 8);
    add(bar, icon(R.drawable.ic_timer, INK, 0), 21, 21, 0);
    space(bar, 10);
    add(bar, bold(line(chain.plan().name(), 15, INK)), 0, W, 1);
    space(bar, 8);
    timerValue = add(bar, weight(text("", 14, INK), 550), W, W, 0);
    space(bar, 5);
    add(bar, chevron(), 18, 18, 0);
    tap(bar, () -> ChainActivity.open(this, chain.id()));
    tickSession();
  }

  private void tickSession() {
    if (active == null || activeChain == null) return;
    Chain.Moment now = Chain.Moment.now(this);
    long left = active.remaining(now);
    boolean stopAtEnd = activeChain.plan().stopAtEnd();
    String status = active.status(now, stopAtEnd);
    boolean compact = largeText() || widthDp() < 360;
    String value;
    if (left > 0 && !active.paused()) {
      value = (compact ? "" : status + "  ") + Chain.clock(left);
    } else if (left == 0 && !active.booking() && !active.paused() && !stopAtEnd) {
      value = (compact ? "" : status + "  ") + "+" + Chain.clock(active.overtime(now));
    } else {
      value = status;
    }
    timerValue.setText(value);
  }

  private void toolbar() {
    boolean manage = tab == 0 && library;
    if (manage) {
      inset(top, gutter() - 9, 6, gutter(), 6);
      add(top, button(R.drawable.ic_arrow_left, "返回习惯", () -> showLibrary(false)), 48, 48, 0);
      space(top, 5);
    }
    String title = manage ? "管理习惯" : TABS[tab];
    TextView name = add(top, weight(text(title, manage ? 21 : 27, INK), 700), W, W, 0);
    heading(name);
    if (tab == 0 && !library) {
      space(top, 6);
      LinearLayout date = add(top, row(), 0, W, 1);
      date.setMinimumHeight(dp(48));
      pad(date, 4, 0);
      String s =
          selected.format(
              DateTimeFormatter.ofPattern(
                  selected.getYear() == today.getYear() ? "M月d日" : "yyyy年M月d日"));
      TextView dateLabel = add(date, weight(text(s, 14, MUTED), 500), W, W, 0);
      dateLabel.setMaxWidth(dp(Math.max(78, Math.min(widthDp(), 640) - 220)));
      dateLabel.setMaxLines(1);
      dateLabel.setMinHeight(dp(27));
      dateLabel.setAutoSizeTextTypeUniformWithConfiguration(
          9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      if ((largeText() || widthDp() < 380) && selected.getYear() != today.getYear())
        dateLabel.setText(selected.format(DateTimeFormatter.ofPattern("yy/M/d")));
      add(date, icon(R.drawable.ic_chevron_down, MUTED, 1), 19, 19, 0);
      tap(date, this::pickDate);
      date.setContentDescription(s + "，选择日期");
      if (!selected.equals(today)) {
        add(top, action("今天", () -> select(today)), W, W, 0);
      } else add(top, action("管理", this::manageHabits), W, W, 0);
    } else flex(top);
    if (tab <= 1) {
      if (tab == 1)
        add(top, button(R.drawable.ic_circle_help, "链条玩法", () -> ChainPage.help(this)), 46, 46, 0);
      ImageView icon =
          add(
              top,
              button(R.drawable.ic_search, tab == 1 ? "搜索链条" : "搜索习惯", () -> toggleSearch(true)),
              46,
              46,
              0);
      icon.setColorFilter(INK);
    } else if (tab == 2) {
      add(top, button(R.drawable.ic_calendar_days, "按日期查看", this::pickDate), 48, 48, 0);
    }
  }

  private void navigation() {
    nav.removeAllViews();
    for (int i = 0; i < 4; i++) {
      if (i == 2) {
        FrameLayout center = add(nav, new FrameLayout(this), 0, 58, 1);
        boolean chain = tab == 1 || tab == 2 && review.chains;
        ImageView create =
            button(
                R.drawable.ic_plus,
                chain ? "新建链条" : "新建习惯",
                () -> {
                  if (chain) newChain(-1);
                  else edit(0, -1);
                });
        create.setBackground(shape(ACCENT, 30, 0));
        create.setColorFilter(ON_ACCENT);
        pad(create, 12, 12);
        center.addView(create, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));
      }
      int pos = i;
      boolean active = tab == i;
      LinearLayout cell = add(nav, column(), 0, W, 1);
      cell.setMinimumHeight(dp(56));
      cell.setGravity(Gravity.CENTER);
      ImageView symbol = add(cell, icon(NAV[i], active ? ACCENT : MUTED, 4), 46, 30, 0);
      if (active) symbol.setBackground(shape(WASH, 18, 0));
      space(cell, 3);
      TextView label = weight(center(TABS[i], 12, active ? ACCENT : MUTED), active ? 650 : 450);
      put(cell, label);
      cell.setContentDescription(TABS[i]);
      cell.setSelected(active);
      tap(cell, () -> go(pos));
    }
  }

  void toggleSearch(boolean show) {
    if (show) positions[positionIndex()] = scroll.getScrollY();
    else hideInput();
    searching = show;
    query = "";
    dismissSnack(false);
    render();
    reveal(top, 3);
    if (show) focusInput(search);
  }

  private void searchBar() {
    int x = gutter();
    inset(top, x - 9, 6, x, 6);
    add(top, button(R.drawable.ic_arrow_left, "退出搜索", () -> toggleSearch(false)), 48, 48, 0);
    LinearLayout bar = add(top, row(), 0, W, 1);
    bar.setBackground(shape(SOFT, 26, 0));
    search =
        add(
            bar,
            field(
                query,
                tab == 1 ? "搜索链条或目标" : !library && !habitsEmpty() ? "搜索当天的习惯" : "搜索习惯和模板",
                60,
                true),
            0,
            W,
            1);
    search.setBackground(null);
    pad(search, 13, 10);
    search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    search.setOnEditorActionListener(
        (v, action, event) -> {
          hideInput();
          return true;
        });
    ImageView mic = add(bar, button(R.drawable.ic_mic, "语音搜索", () -> {}), 48, 48, 0);
    Runnable updateIcon =
        () -> {
          mic.setImageResource(query.isEmpty() ? R.drawable.ic_mic : R.drawable.ic_x);
          mic.setContentDescription(query.isEmpty() ? "语音搜索" : "清空");
        };
    updateIcon.run();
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
                  VOICE);
            } catch (ActivityNotFoundException | SecurityException e) {
              toast("设备未提供语音搜索，可使用键盘输入");
            }
          } else {
            search.setText("");
            focusInput(search);
          }
        });
    search.addTextChangedListener(
        watch(
            () -> {
              query = search.getText().toString().trim();
              updateIcon.run();
              refresh(true);
            }));
  }

  private boolean habitsEmpty() {
    return habits == null ? db.all().isEmpty() : habits.isEmpty();
  }

  boolean matches(String s) {
    return s.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
  }

  boolean matches(Habit h) {
    return matches(h.name + " " + h.method() + " " + h.prompt + " " + h.schedule());
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (result != RESULT_OK || data == null) return;
    if (code == VOICE) {
      List<String> list = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
      if (list != null && !list.isEmpty()) query = list.get(0);
      return;
    }
    confirmation = data.getStringExtra("message");
    if (code == CHECK) {
      resultId = data.getLongExtra("id", 0);
      resultSlot = data.getLongExtra("slot", 0);
    }
    if (code == CHAIN) {
      searching = false;
      archived = false;
      tab = 1;
      query = "";
      positions[1] = 0;
      restored = false;
      return;
    }
    if (data.getBooleanExtra("created", false)) {
      searching = false;
      query = "";
      selected = today;
      statusFilter = 0;
      positions[0] = positions[4] = 0;
      library = false;
      filter = 0;
      tab = 0;
      restored = false;
    }
  }

  void quick(Habit h, long slot) {
    if (r.finish(h.id, slot, Store.DONE, "")) {
      Store.Entry e = db.entry(h.id, slot);
      feedback();
      agenda.refresh();
      report(e);
    } else refresh(false);
  }

  void report(Store.Entry e) {
    if (e == null) return;
    String s = e.status() == Store.SKIP ? "已跳过本次" : "已打卡";
    message(e.name() + " · " + s, "撤销", () -> askUndo(e));
  }

  private void askUndo(Store.Entry e) {
    if (e.note().isEmpty()) undo(e);
    else confirm("撤销这次打卡？", "这条日记也会一起删除。", "撤销打卡", true, () -> undo(e));
  }

  void undo(Store.Entry e) {
    if (r.reopen(e)) {
      feedback();
      agenda.refresh();
      message("已恢复到待打卡", null, null);
    } else {
      refresh(false);
      message("这条记录已更新，无法撤销", null, null);
    }
  }

  void showEntry(Store.Entry e) {
    if (e == null) return;
    sheet(
        e.name(),
        box -> {
          String planned =
              Habit.date(e.slot()).format(DateTimeFormatter.ofPattern("M月d日"))
                  + " "
                  + Habit.time(e.slot());
          String stamp =
              Instant.ofEpochMilli(e.stamp())
                  .atZone(r.zone)
                  .format(DateTimeFormatter.ofPattern("M月d日 HH:mm"));
          valueRow(box, R.drawable.ic_clock_3, "原定时间", planned, null);
          if (e.status() != Store.MISSED)
            valueRow(box, R.drawable.ic_circle_check, statusText(e.status()), stamp, null);
          else hint(box, "在提醒结束前没有收到打卡。");
          if (!e.note().isEmpty()) {
            label(box, "一句日记");
            TextView note = put(box, text(e.note(), 17, INK));
            note.setTextIsSelectable(true);
            note.setLineSpacing(dp(6), 1);
            note.setBackground(shape(SOFT, 16, 0));
            pad(note, 15, 16);
          }
          if (r.canReopen(e)) {
            space(box, 16);
            put(
                box,
                chip(
                    e.status() == Store.DONE ? "撤销这次打卡" : "恢复本次提醒",
                    true,
                    () -> {
                      closeSheet();
                      askUndo(e);
                    }));
          } else if (e.status() == Store.MISSED && Habit.date(e.slot()).equals(today)) {
            Habit h = db.find(e.id());
            if (h != null && h.enabled && h.on(today) && h.times.contains((int) (e.slot() % 1440)))
              put(
                  box,
                  primary(
                      "补打卡",
                      () -> {
                        closeSheet();
                        check(h, e.slot());
                      }));
          }
        });
  }

  String statusText(int status) {
    return status == Store.DONE ? "已完成" : status == Store.SKIP ? "已跳过" : "未打卡";
  }

  private final android.util.SparseArray<android.graphics.Bitmap> mascots =
      new android.util.SparseArray<>();

  void empty(int image, String title, String description, String action, Runnable click) {
    // Keep the first-use templates and completed rows in reach. A standalone empty state
    // can use the free space above and below it, including after the keyboard opens.
    boolean standalone =
        searching
            || tab == 1
            || tab == 2
            || library
            || tab == 0
                && (!habits.isEmpty() || !selected.equals(today))
                && (image != R.drawable.companion || statusFilter != 0);
    scroll.setFillViewport(standalone);
    if (standalone) add(body, new Space(this), 0, 0, .82f);
    space(body, 8);
    LinearLayout box = put(body, column());
    box.setGravity(Gravity.CENTER_HORIZONTAL);
    pad(box, 12, 10);

    int height =
        getResources().getConfiguration().screenHeightDp < 680 ? 104 : standalone ? 152 : 134;
    ImageView cat = add(box, new ImageView(this), height * 4 / 3, height, 0);
    if (mascots.get(image) == null) {
      android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
      options.inSampleSize = 2;
      mascots.put(
          image, android.graphics.BitmapFactory.decodeResource(getResources(), image, options));
    }
    cat.setImageBitmap(mascots.get(image));
    cat.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    space(box, 10);
    put(box, bold(center(title, 19, INK)));
    if (!description.isEmpty()) {
      space(box, 7);
      put(box, center(description, 14, MUTED));
    }
    if (click != null) {
      space(box, 17);
      TextView button = add(box, primary(action, click), W, W, 0);
      button.setMinHeight(dp(46));
      button.setTextSize(15);
      pad(button, 23, 11);
    }
    if (standalone) flex(body);
  }
}

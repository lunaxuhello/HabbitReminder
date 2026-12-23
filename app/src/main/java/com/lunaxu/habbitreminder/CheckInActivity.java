package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.time.*;
import java.util.*;

public final class CheckInActivity extends Ui {
  Habit h;
  long slot, end;
  int chosen = -1, expected;
  EditText field;
  TextView submit, countdown, problem, timerHint;
  ProgressMeter meter;
  InkPad ink;
  CountDownTimer timer;
  boolean preview, finished;
  LinearLayout secondary;

  static Intent intent(Context c, Habit h, long slot) {
    return new Intent(c, CheckInActivity.class)
        .putExtra("id", h.id)
        .putExtra("slot", slot)
        .setData(Uri.parse("habit://respond/" + h.id + "/" + slot));
  }

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (!Objects.equals(i.getData(), getIntent().getData())) {
      finish();
      startActivity(i);
    }
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    Bundle draft = getIntent().getBundleExtra("preview");
    preview = draft != null;
    if (preview) {
      h = new Habit();
      Draft.read(h, draft);
      if (h.name.isEmpty()) h.name = "新习惯";
      slot = Habit.key(LocalDate.now(), h.times.first());
      show(state);
      return;
    }
    h = db.find(getIntent().getLongExtra("id", -1));
    slot = getIntent().getLongExtra("slot", -1);
    if (!valid()) {
      toast("这次提醒已结束");
      finish();
      return;
    }
    if (getIntent().getBooleanExtra("alarm", false) && h.alarm && h.slot == slot) {
      if (Build.VERSION.SDK_INT >= 27) {
        setTurnScreenOn(true);
        setShowWhenLocked(true);
      } else
        getWindow()
            .addFlags(
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
      KeyguardManager km = getSystemService(KeyguardManager.class);
      if (km.isKeyguardLocked()) {
        locked(km);
        return;
      }
    }
    show(state);
  }

  private boolean valid() {
    if (h == null
        || !h.enabled
        || slot < 0
        || !Habit.date(slot).equals(LocalDate.now())
        || !h.on(LocalDate.now())
        || !h.times.contains((int) (slot % 1440))) return false;
    int s = db.status(h.id, slot);
    return s != Store.DONE && s != Store.SKIP;
  }

  private void locked(KeyguardManager km) {
    header("习惯提醒", this::finish);
    space(body, 60);
    add(body, icon(R.drawable.ic_alarm_clock, ACCENT, 12), F, 83, 0);
    space(body, 16);
    put(body, weight(center(Habit.time(slot), 38, INK), 650));
    space(body, 12);
    put(body, center("有一个习惯等你打卡", 17, MUTED));
    LinearLayout foot = footer();
    put(
        foot,
        primary(
            "解锁后打卡",
            () -> {
              if (!km.isKeyguardLocked()) {
                show(null);
                return;
              }
              km.requestDismissKeyguard(
                  this,
                  new KeyguardManager.KeyguardDismissCallback() {
                    @Override
                    public void onDismissSucceeded() {
                      if (!isFinishing() && !isDestroyed()) show(null);
                    }
                  });
            }));
    actions(foot);
  }

  private void show(Bundle state) {
    if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(false);
    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
    handleBack(this::leave);
    LinearLayout top = header(preview ? "打卡预览" : "打卡", this::leave);
    if (!preview) add(top, button(R.drawable.ic_square_pen, "编辑习惯", this::editHabit), 48, 48, 0);
    boolean simple = h.mode == Habit.QUICK && h.photo.isEmpty() && h.prompt.isEmpty();
    space(body, simple ? 10 : 13);
    if (simple) {
      scroll.setFillViewport(true);
      body.setGravity(Gravity.CENTER_VERTICAL);
    }
    LinearLayout intro = put(body, column());
    intro.setGravity(Gravity.CENTER_HORIZONTAL);
    ImageView badge = badge(h.icon);
    int size = simple ? 80 : 68;
    badge.setBackground(shape(mix(PANEL, pigment(h.icon), dark ? .15f : .085f), size / 2, 0));
    pad(badge, size / 4, size / 4);
    add(intro, badge, size, size, 0);
    space(intro, 15);
    TextView name = put(intro, weight(center(h.name, 24, INK), 650));
    heading(name);
    space(intro, 7);
    put(
        intro,
        center(Habit.time(slot) + "   ·   " + (simple ? h.repeat() : h.method()), 14, MUTED));
    space(body, 24);
    if (!h.photo.isEmpty()) picture(body, h.photo);
    if (!h.prompt.isEmpty()) {
      TextView prompt = put(body, weight(text(h.prompt, 18, INK), 550));
      prompt.setLineSpacing(dp(6), 1);
      pad(prompt, 3, 0);
      space(body, 15);
    }
    if (simple) timeLine();

    LinearLayout foot = footer();
    problem = put(foot, center("", 14, RED));
    problem.setVisibility(View.GONE);
    inset(problem, 0, 0, 0, 10);
    problem.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    submit = put(foot, primary(preview ? "试一试" : "完成打卡", this::complete));
    if (preview) put(foot, center("预览不会保存记录或发送提醒", 13, MUTED)).setMinHeight(dp(37));
    else actions(foot);
    switch (h.mode) {
      case Habit.CHOICE -> {
        if (state != null) chosen = state.getInt("choice", -1);
        choices(put(body, column()));
      }
      case Habit.TYPE -> {
        target(h.answer);
        field = put(body, field("", "在这里复述上面的文字", 150, true));
        field.setMinHeight(dp(58));
      }
      case Habit.JOURNAL -> {
        field = put(body, field("", "写下今天的感受…", 1000, false));
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setMinLines(5);
        if (!preview) submit.setText("保存并打卡");
      }
      case Habit.DRAW -> handwriting();
      case Habit.TIMER -> focusTimer();
      case Habit.MATH -> {
        Random random = new Random(slot * 37 + h.id);
        int a = 10 + random.nextInt(90), b = 10 + random.nextInt(90);
        expected = a + b;
        target(a + " + " + b + " = ?");
        field = put(body, field("", "输入计算结果", 3, true));
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
      }
    }
    if (field != null) {
      EditText e = field;
      inputSurface(e);
      if (state != null) e.setText(state.getString("text", ""));
      e.setGravity(h.mode == Habit.MATH ? Gravity.CENTER : e.getGravity());
      e.addTextChangedListener(
          watch(
              () -> {
                clearError();
                ready(!e.getText().toString().trim().isEmpty());
              }));
      if (h.mode != Habit.JOURNAL)
        e.setOnEditorActionListener(
            (v, a, key) -> {
              if (a == EditorInfo.IME_ACTION_DONE) {
                complete();
                return true;
              }
              return false;
            });
      ready(!e.getText().toString().trim().isEmpty());
      e.requestLayout();
    }
    if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("y")));
  }

  private void target(String s) {
    TextView t = put(body, weight(center(s, h.mode == Habit.MATH ? 30 : 20, INK), 550));
    surface(t, 19);
    pad(t, 17, 23);
    space(body, 12);
  }

  private void leave() {
    if (field != null
        && h.mode == Habit.JOURNAL
        && !field.getText().toString().trim().isEmpty()
        && !finished
        && !preview) confirm("放弃这条日记？", "返回后，刚才写下的内容不会保存。", "放弃", true, this::finish);
    else finish();
  }

  private void editHabit() {
    Runnable go =
        () -> {
          startActivity(new Intent(this, EditorActivity.class).putExtra("id", h.id));
          finish();
        };
    if (field != null && field.length() > 0 || ink != null && ink.hasInk() || chosen != -1)
      confirm("继续编辑习惯？", "本次未提交的回答会被清空。", "继续", go);
    else go.run();
  }

  private void timeLine() {
    if (h.times.size() == 1) {
      long next =
          h.next(
              System.currentTimeMillis(), slot, r.zone, k -> !preview && db.status(h.id, k) != 0);
      LocalDate d = Habit.date(next);
      String day =
          d.equals(LocalDate.now().plusDays(1))
              ? "明天"
              : d.getMonthValue() + "月" + d.getDayOfMonth() + "日";
      valueRow(group(body), R.drawable.ic_clock_3, "下次提醒", day + "  " + Habit.time(next), null);
      return;
    }
    LinearLayout card = group(body);
    inset(card, 13, 16, 13, 15);
    LinearLayout head = put(card, row());
    pad(head, 5, 0);
    add(head, bold(text("当天安排", 16, INK)), 0, W, 1);
    int index = h.times.headSet((int) (slot % 1440)).size() + 1;
    add(head, text("第 " + index + " 次，共 " + h.times.size() + " 次", 13, MUTED), W, W, 0);
    LinearLayout line = null;
    int columns = Math.min(largeText() ? 2 : widthDp() >= 390 ? 4 : 3, h.times.size());
    int n = 0;
    for (int minute : h.times) {
      if (n % columns == 0) {
        space(card, 12);
        line = put(card, row());
      }
      long key = Habit.key(Habit.date(slot), minute);
      int status = preview ? 0 : db.status(h.id, key);
      boolean current = slot == key;
      LinearLayout cell = add(line, column(), 0, W, 1);
      cell.setGravity(Gravity.CENTER);
      pad(cell, 2, 8);
      if (current) cell.setBackground(shape(WASH, 16, 0));
      TextView time =
          put(
              cell,
              weight(center(Habit.clock(minute), 15, current ? ACCENT : INK), current ? 600 : 500));
      time.setMaxLines(1);
      space(cell, 4);
      String label =
          current
              ? "本次"
              : status == Store.DONE
                  ? "已完成"
                  : status == Store.SKIP ? "已跳过" : status == Store.MISSED ? "未打卡" : "待打卡";
      put(cell, center(label, 12, current || status == Store.DONE ? ACCENT : MUTED));
      n++;
    }
    while (n++ % columns != 0) flex(line);
  }

  private void actions(LinearLayout box) {
    secondary = put(box, row());
    inset(secondary, 0, 6, 0, 0);
    int delay = r.prefs.getInt("delay", 5);
    long now = System.currentTimeMillis();
    if (h.slot == slot
        && now >= Habit.millis(slot, r.zone)
        && now + delay * 60000L < h.expires(r.zone)
        && h.snoozes < 3) {
      add(
          secondary,
          action(
              delay + " 分钟后提醒",
              () -> {
                if (r.snooze(db.find(h.id), slot)) {
                  String result = "已延后 " + delay + " 分钟";
                  setResult(RESULT_OK, new Intent().putExtra("message", result));
                  if (getCallingActivity() == null) toast(result);
                  finish();
                } else toast("已经接近下个时间，不能继续延后");
              }),
          0,
          W,
          1);
    }
    add(secondary, action("跳过本次", this::skip), 0, W, 1).setTextColor(MUTED);
  }

  private void skip() {
    confirm("跳过本次？", "本次会记为跳过，后续提醒照常。", "跳过", () -> resolve(Store.SKIP, ""));
  }

  private void choices(LinearLayout box) {
    String[] options = h.options.split("\n");
    LinearLayout[] rows = new LinearLayout[options.length];
    ImageView[] symbols = new ImageView[rows.length];
    TextView[] texts = new TextView[rows.length];
    Runnable select =
        () -> {
          for (int i = 0; i < rows.length; i++) {
            boolean active = i == chosen;
            rows[i].setSelected(active);
            rows[i].setBackground(shape(active ? WASH : PANEL, 18, active ? ACCENT : LINE));
            symbols[i].setImageResource(active ? R.drawable.ic_circle_check : R.drawable.ic_circle);
            symbols[i].setColorFilter(active ? ACCENT : mix(PANEL, MUTED, .65f));
            texts[i].setTextColor(active ? ACCENT : INK);
          }
          ready(chosen != -1);
        };
    for (int i = 0; i < rows.length; i++) {
      int index = i;
      if (i != 0) space(box, 10);
      rows[i] = put(box, row());
      pad(rows[i], 16, 15);
      rows[i].setMinimumHeight(dp(62));
      symbols[i] = add(rows[i], icon(R.drawable.ic_circle, MUTED, 0), 23, 23, 0);
      space(rows[i], 12);
      texts[i] = add(rows[i], text(options[i], 16, INK), 0, W, 1);
      tap(
          rows[i],
          () -> {
            clearError();
            chosen = index;
            select.run();
          });
    }
    select.run();
  }

  private void handwriting() {
    ink = add(body, new InkPad(this), F, 245, 0);
    surface(ink, 22);
    ink.setClipToOutline(true);
    if (getLastNonConfigurationInstance() instanceof InkPad.Drawing previous) ink.restore(previous);
    LinearLayout tools = put(body, row());
    add(tools, action("撤销", ink::undo), W, W, 0);
    add(tools, action("重写", ink::clear), W, W, 0);
    flex(tools);
    add(tools, text("笔迹不保存", 13, MUTED), W, W, 0);
    ink.changed =
        () -> {
          clearError();
          ready(ink.hasInk());
        };
    ready(ink.hasInk());
  }

  String timerKey() {
    return "timer." + h.id + "." + slot;
  }

  private void focusTimer() {
    int size = Math.min(223, widthDp() - 2 * gutter());
    LinearLayout center = put(body, column());
    center.setGravity(Gravity.CENTER_HORIZONTAL);
    FrameLayout dial = add(center, new FrameLayout(this), size, size, 0);
    meter = new ProgressMeter(this);
    dial.addView(meter, F, F);
    countdown = weight(center("", 40, INK), 600);
    countdown.setAutoSizeTextTypeUniformWithConfiguration(
        20, 40, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    countdown.setMaxLines(1);
    pad(countdown, 16, 0);
    dial.addView(countdown, F, F);
    space(body, 12);
    timerHint = put(body, center("", 14, MUTED));
    end = preview ? 0 : r.prefs.getLong(timerKey(), 0);
    if (end == 0) {
      clock(h.duration * 60000L);
      submit.setText(preview ? "返回编辑" : "开始计时");
    } else startTimer();
  }

  void clock(long ms) {
    long sec = (ms + 999) / 1000;
    countdown.setText(String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60));
    float progress = Math.max(0, Math.min(1, 1 - ms / (h.duration * 60000f)));
    meter.show(progress);
  }

  void startTimer() {
    submit.setText("在后台继续");
    timerHint.setText("离开页面后，计时会继续。");
    if (secondary != null) secondary.setVisibility(View.GONE);
    timer =
        new CountDownTimer(Math.max(0, end - System.currentTimeMillis()), 500) {
          public void onTick(long left) {
            clock(left);
          }

          public void onFinish() {
            clock(0);
            submit.setText("完成打卡");
            timerHint.setText("专注结束，记下这一次吧。");
            feedback();
          }
        }.start();
  }

  private void ready(boolean enabled) {
    enabled(submit, enabled);
  }

  private void clearError() {
    problem.setVisibility(View.GONE);
  }

  private void error(String s) {
    problem.setText(s);
    problem.setVisibility(View.VISIBLE);
    if (Build.VERSION.SDK_INT >= 30) root.performHapticFeedback(HapticFeedbackConstants.REJECT);
    if (field != null) {
      field.requestFocus();
      field.selectAll();
    }
  }

  void complete() {
    if (finished) return;
    String text = field == null ? "" : field.getText().toString().trim();
    switch (h.mode) {
      case Habit.TYPE -> {
        if (!h.answer.equals(text)) {
          error("文字有些不同，检查一下大小写和标点。");
          return;
        }
      }
      case Habit.CHOICE -> {
        if (!h.answer.equals("" + chosen)) {
          error(chosen < 0 ? "请选择一个选项" : "答案不对，换个选项试试。");
          return;
        }
      }
      case Habit.MATH -> {
        if (!("" + expected).equals(text)) {
          error("结果不对，再算一次吧。");
          return;
        }
      }
      case Habit.DRAW -> {
        if (!ink.enough()) {
          error("请在画板上多写几笔。");
          return;
        }
      }
      case Habit.JOURNAL -> {
        if (text.isEmpty()) {
          error("先写下一句话吧。");
          return;
        }
      }
      case Habit.TIMER -> {
        if (preview) {
          finish();
          return;
        }
        if (end == 0) {
          end = System.currentTimeMillis() + h.duration * 60000L;
          r.prefs.edit().putLong(timerKey(), end).apply();
          Habit current = db.find(h.id);
          if (current != null && current.slot == slot && current.enabled) {
            r.nm.cancel((int) h.id);
            if (current.trigger < end) {
              current.trigger = Math.min(end, current.expires(r.zone));
              db.save(current);
              r.schedule(current);
            }
          }
          startTimer();
          return;
        }
        if (System.currentTimeMillis() < end) {
          finish();
          return;
        }
      }
    }
    if (preview) {
      hideInput();
      feedback();
      confirm("试打卡成功", "这是预览，没有产生打卡记录。", "返回编辑", this::finish);
      return;
    }
    resolve(Store.DONE, h.mode == Habit.JOURNAL ? text : "");
  }

  private void resolve(int status, String note) {
    if (finished) return;
    finished = true;
    if (r.finish(h.id, slot, status, note)) {
      r.prefs.edit().remove(timerKey()).apply();
      String msg = status == Store.DONE ? "打卡成功" : "已跳过本次";
      setResult(
          RESULT_OK,
          new Intent().putExtra("message", msg).putExtra("id", h.id).putExtra("slot", slot));
      if (getCallingActivity() == null) toast(msg);
      feedback();
    } else toast("这次提醒已结束");
    finish();
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    return ink != null ? ink.snapshot() : null;
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putInt("choice", chosen);
    if (field != null) out.putString("text", field.getText().toString());
    if (scroll != null) out.putInt("y", scroll.getScrollY());
  }

  @Override
  protected void onDestroy() {
    if (timer != null) timer.cancel();
    super.onDestroy();
  }
}

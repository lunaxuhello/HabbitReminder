package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

public final class CheckInActivity extends Ui {
  Habit h;
  long slot, end;
  int chosen = -1, expected;
  EditText field;
  TextView submit, countdown;
  InkPad ink;
  CountDownTimer timer;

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
      // Different reminders must never share an answer or an in-progress drawing.
      finish();
      startActivity(i);
    }
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    h = db.find(getIntent().getLongExtra("id", -1));
    slot = getIntent().getLongExtra("slot", -1);
    if (h == null
        || !h.enabled
        || slot < 0
        || !Habit.date(slot).equals(LocalDate.now())
        || !h.on(LocalDate.now())
        || !h.times.contains((int) (slot % 1440))
        || db.status(h.id, slot) == Store.DONE
        || db.status(h.id, slot) == Store.SKIP) {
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
        header("闹钟提醒", this::finish, false);
        space(body, 60);
        add(body, icon(R.drawable.ic_alarm_clock, BLUE, 4), F, 76, 0);
        space(body, 22);
        put(body, bold(center(Habit.time(slot) + " · 习惯提醒", 24, INK)));
        space(body, 28);
        put(
            body,
            primary(
                "解锁后打卡",
                () ->
                    km.requestDismissKeyguard(
                        this,
                        new KeyguardManager.KeyguardDismissCallback() {
                          @Override
                          public void onDismissSucceeded() {
                            if (!isFinishing() && !isDestroyed()) show(null);
                          }
                        })));
        actions();
        return;
      }
    }
    show(state);
  }

  void show(Bundle state) {
    if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(false);
    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
    header("打卡", this::finish, false);
    space(body, 18);
    add(body, icon(Habit.ICONS[h.icon], Habit.COLORS[h.icon], 4), F, 48, 0);
    space(body, 14);
    put(body, bold(center(h.name, 24, INK)));
    space(body, 9);
    put(body, center(Habit.time(slot) + " · " + Habit.MODES[h.mode], 15, GRAY));
    space(body, 28);
    picture(body, h.photo);
    if (!h.prompt.isEmpty()) {
      put(body, text(h.prompt, 18, INK));
      space(body, 16);
    }
    submit = primary("完成打卡", this::complete);
    switch (h.mode) {
      case Habit.CHOICE -> {
        if (state != null) chosen = state.getInt("choice", -1);
        choices(put(body, column()));
      }
      case Habit.TYPE -> {
        TextView target = put(body, center(h.answer, 20, INK));
        surface(target, 18);
        pad(target, 14, 22);
        space(body, 16);
        field = put(body, field("", "请照着上面的文字输入", 150, true));
      }
      case Habit.JOURNAL -> {
        field = put(body, field("", "写下今天的感受…", 1000, false));
        field.setGravity(Gravity.TOP);
        field.setMinLines(5);
      }
      case Habit.DRAW -> {
        hint(body, "用手指或触控笔书写，不识别也不保存笔迹。");
        ink = add(body, new InkPad(this), F, 248, 0);
        surface(ink, 24);
        ink.setClipToOutline(true);
        LinearLayout l = put(body, row());
        flex(l);
        add(l, pill("撤销", false, ink::undo), W, W, 0);
        add(l, pill("重写", false, ink::clear), W, W, 0);
      }
      case Habit.TIMER -> {
        countdown = put(body, center("", 48, INK));
        space(body, 22);
        end = r.prefs.getLong(timerKey(), 0);
        if (end == 0) {
          clock(h.duration * 60000L);
          submit.setText("开始计时");
        } else startTimer();
      }
      case Habit.MATH -> {
        Random random = new Random(slot * 37 + h.id);
        int a = 10 + random.nextInt(90), b = 10 + random.nextInt(90);
        expected = a + b;
        put(body, center(a + " + " + b + " = ?", 32, INK));
        space(body, 20);
        field = put(body, field("", "输入计算结果", 3, true));
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
      }
    }
    if (state != null && field != null) field.setText(state.getString("text", ""));
    space(body, 22);
    put(body, submit);
    actions();
  }

  void actions() {
    space(body, 12);
    LinearLayout actions = put(body, row());
    int delay = r.prefs.getInt("delay", 5);
    long now = System.currentTimeMillis();
    if (h.slot == slot
        && now >= Habit.millis(slot, r.zone)
        && now + delay * 60000L < h.expires(r.zone)
        && h.snoozes < 3)
      add(
          actions,
          pill(
              delay + " 分钟后",
              false,
              () -> {
                if (r.snooze(db.find(h.id), slot)) {
                  toast("已延后 " + delay + " 分钟");
                  finish();
                } else toast("本次无法继续延后");
              }),
          0,
          W,
          1);
    add(
        actions,
        pill(
            "跳过本次",
            false,
            () -> confirm("跳过本次？", "本次会记录为跳过，后续提醒照常。", "跳过", () -> resolve(Store.SKIP, ""))),
        0,
        W,
        1);
  }

  void choices(LinearLayout box) {
    box.removeAllViews();
    String[] list = h.options.split("\n");
    for (int i = 0; i < list.length; i++) {
      int index = i;
      TextView t =
          put(box, text((char) ('A' + i) + "    " + list[i], 16, chosen == i ? WHITE : INK));
      pad(t, 15, 16);
      t.setBackground(shape(chosen == i ? INK : WHITE, 18, LINE));
      t.setSelected(chosen == i);
      tap(
          t,
          () -> {
            chosen = index;
            choices(box);
          });
      space(box, 10);
    }
  }

  String timerKey() {
    return "timer." + h.id + "." + slot;
  }

  void clock(long ms) {
    long sec = (ms + 999) / 1000;
    countdown.setText(String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60));
  }

  void startTimer() {
    submit.setEnabled(false);
    submit.setAlpha(.45f);
    submit.setText("专注中");
    timer =
        new CountDownTimer(Math.max(0, end - System.currentTimeMillis()), 500) {
          public void onTick(long left) {
            clock(left);
          }

          public void onFinish() {
            clock(0);
            submit.setEnabled(true);
            submit.setAlpha(1);
            submit.setText("完成打卡");
          }
        }.start();
  }

  void complete() {
    String text = field == null ? "" : field.getText().toString().trim();
    switch (h.mode) {
      case Habit.TYPE -> {
        if (!h.answer.equals(text)) {
          toast("文字不一致，再检查一下");
          return;
        }
      }
      case Habit.CHOICE -> {
        if (!h.answer.equals("" + chosen)) {
          toast(chosen < 0 ? "请先选择" : "再想一想，或稍后提醒");
          return;
        }
      }
      case Habit.MATH -> {
        if (!("" + expected).equals(text)) {
          toast("答案不对，再算一次");
          return;
        }
      }
      case Habit.DRAW -> {
        if (!ink.enough()) {
          toast("请在画板上完成书写");
          return;
        }
      }
      case Habit.JOURNAL -> {
        if (text.isEmpty()) {
          toast("先写下一句话吧");
          return;
        }
      }
      case Habit.TIMER -> {
        if (end == 0) {
          end = System.currentTimeMillis() + h.duration * 60000L;
          r.prefs.edit().putLong(timerKey(), end).apply();
          Habit current = db.find(h.id);
          if (current != null && current.slot == slot && current.trigger < end && current.enabled) {
            r.cancel(current);
            current.trigger = Math.min(end, current.expires(r.zone));
            db.save(current);
            r.schedule(current);
          }
          startTimer();
          return;
        }
        if (System.currentTimeMillis() < end) return;
      }
    }
    resolve(Store.DONE, h.mode == Habit.JOURNAL ? text : "");
  }

  void resolve(int status, String note) {
    if (r.finish(h.id, slot, status, note)) {
      r.prefs.edit().remove(timerKey()).apply();
      toast(status == Store.DONE ? "打卡成功" : "已跳过本次");
    } else toast("这次提醒已结束");
    finish();
  }

  @Override
  protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    state.putInt("choice", chosen);
    if (field != null) state.putString("text", field.getText().toString());
  }

  @Override
  protected void onDestroy() {
    if (timer != null) timer.cancel();
    super.onDestroy();
  }
}

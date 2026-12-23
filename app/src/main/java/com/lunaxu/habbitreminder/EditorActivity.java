package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;

public final class EditorActivity extends Ui {
  Habit h;
  String original, typed = "", choice = "0";
  EditText name, prompt, answer, options, minutes;
  LinearLayout timeBox, dayBox, modeBox, details, photoBox, levels;
  ImageView icon;
  Switch enabled, alarm;
  boolean importing;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    long id = getIntent().getLongExtra("id", 0);
    h = id == 0 ? Habit.template(getIntent().getIntExtra("template", -1)) : db.find(id);
    if (h == null) {
      finish();
      return;
    }
    original = h.photo;
    if (h.mode == Habit.CHOICE) choice = h.answer;
    if (h.mode == Habit.TYPE) typed = h.answer;
    if (state != null) {
      h.name = state.getString("name");
      h.prompt = state.getString("prompt");
      h.photo = state.getString("photo");
      h.days = state.getInt("days");
      h.mode = state.getInt("mode");
      h.icon = state.getInt("icon");
      h.options = state.getString("options");
      h.duration = state.getInt("duration");
      h.interval = state.getInt("interval");
      h.retries = state.getInt("retries");
      h.enabled = state.getBoolean("enabled");
      h.alarm = state.getBoolean("alarm");
      choice = state.getString("choice");
      typed = state.getString("typed");
      h.times.clear();
      for (int t : state.getIntArray("times")) h.times.add(t);
    }
    LinearLayout top = header(id == 0 ? "新建习惯" : "编辑习惯", this::finish, false);
    add(top, button(R.drawable.ic_check, "保存", this::save), 48, 48, 0);
    space(body, 10);
    LinearLayout title = put(body, row());
    icon = add(title, badge(h.icon), 52, 52, 0);
    tap(icon, this::icons);
    icon.setContentDescription("更换图标");
    space(title, 12);
    name = add(title, field(h.name, "习惯名称", 48, true), 0, W, 1);
    section(body, "重复日期");
    dayBox = put(body, row());
    days();
    section(body, "提醒时间");
    timeBox = put(body, column());
    times();
    section(body, "打卡方式");
    modeBox = put(body, column());
    space(body, 10);
    prompt = put(body, field(h.prompt, "问题或提示语（可选）", 400, false));
    space(body, 10);
    photoBox = put(body, column());
    photo();
    details = put(body, column());
    modes();
    section(body, "未回应时");
    levels = put(body, column());
    levelOptions();
    alarm = new Switch(this);
    alarm.setChecked(h.alarm);
    alarm.setContentDescription("闹钟模式");
    item(body, null, "闹钟模式", "最后一次使用闹铃通知，允许时尝试锁屏全屏提醒。", alarm, alarm::toggle);
    hint(body, "普通提醒 → 加强振动与横幅 → 可选闹钟。设为不重复时，闹钟在首次触发。到下一时段、午夜或 3 小时后停止。");
    enabled = new Switch(this);
    enabled.setChecked(h.enabled);
    enabled.setContentDescription("启用提醒");
    item(body, null, "启用提醒", "关闭后保留习惯和记录", enabled, enabled::toggle);
    if (id != 0) {
      TextView del =
          put(
              body,
              pill(
                  "删除习惯",
                  false,
                  () ->
                      confirm(
                          "删除习惯？",
                          "将取消后续提醒并删除题图，历史记录仍会保留。",
                          "删除",
                          () -> {
                            r.cancel(h);
                            db.delete(h.id);
                            remove(original);
                            finish();
                          })));
      del.setTextColor(RED);
    }
    add(footer(), primary(id == 0 ? "创建习惯" : "保存修改", this::save), F, W, 0);
  }

  void remember() {
    if (answer != null) {
      if (h.mode == Habit.TYPE) typed = value(answer);
      if (h.mode == Habit.CHOICE) {
        choice = value(answer).isEmpty() ? "" : "" + (number(answer) - 1);
        h.options = value(options);
      }
    }
    if (minutes != null) h.duration = number(minutes);
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    remember();
    out.putString("name", value(name));
    out.putString("prompt", value(prompt));
    out.putString("photo", h.photo);
    out.putString("choice", choice);
    out.putString("typed", typed);
    out.putString("options", h.options);
    out.putInt("days", h.days);
    out.putInt("mode", h.mode);
    out.putInt("icon", h.icon);
    out.putInt("duration", h.duration);
    out.putInt("interval", h.interval);
    out.putInt("retries", h.retries);
    out.putBoolean("alarm", alarm.isChecked());
    out.putBoolean("enabled", enabled.isChecked());
    out.putIntArray("times", h.times.stream().mapToInt(i -> i).toArray());
  }

  void icons() {
    GridLayout grid = new GridLayout(this);
    grid.setColumnCount(4);
    pad(grid, 12, 12);
    AlertDialog dialog = new AlertDialog.Builder(this).setTitle("选择图标").setView(grid).create();
    for (int i = 0; i < Habit.ICONS.length; i++) {
      int pos = i;
      ImageView b = badge(i);
      b.setContentDescription(Habit.NAMES[i]);
      grid.addView(b, dp(52), dp(52));
      tap(
          b,
          () -> {
            h.icon = pos;
            icon.setImageResource(Habit.ICONS[pos]);
            icon.setColorFilter(Habit.COLORS[pos]);
            dialog.dismiss();
          });
    }
    dialog.show();
  }

  void days() {
    dayBox.removeAllViews();
    for (int i = 0; i < 7; i++) {
      int bit = 1 << i;
      boolean on = (h.days & bit) != 0;
      TextView t = add(dayBox, center(Habit.DAYS[i], 15, on ? WHITE : GRAY), 0, 44, 1);
      t.setBackground(shape(on ? INK : SOFT, 24, 0));
      t.setSelected(on);
      tap(
          t,
          () -> {
            h.days ^= bit;
            days();
          });
      if (i < 6) space(dayBox, 4);
    }
  }

  void pick(int old) {
    int m = old < 0 ? (h.times.last() + 60) % 1440 : old;
    new TimePickerDialog(
            this,
            (v, hour, min) -> {
              int n = hour * 60 + min;
              if (h.times.contains(n)) {
                if (old != n) toast("该时间已存在");
                return;
              }
              h.times.remove(old);
              h.times.add(n);
              times();
            },
            m / 60,
            m % 60,
            true)
        .show();
  }

  void times() {
    timeBox.removeAllViews();
    for (int m : h.times) {
      LinearLayout l = add(timeBox, row(), F, 52, 0);
      surface(l, 18);
      add(l, icon(R.drawable.ic_clock_3, GRAY, 13), 48, 48, 0);
      add(l, bold(text(Habit.clock(m), 18, INK)), 0, W, 1);
      tap(l, () -> pick(m));
      if (h.times.size() > 1)
        add(
            l,
            button(
                R.drawable.ic_x,
                "删除时间",
                () -> {
                  h.times.remove(m);
                  times();
                }),
            48,
            48,
            0);
      space(timeBox, 7);
    }
    if (h.times.size() < 12) put(timeBox, pill("＋ 添加时间", false, () -> pick(-1))).setTextColor(BLUE);
  }

  void modes() {
    modeBox.removeAllViews();
    details.removeAllViews();
    answer = options = minutes = null;
    for (int i = 0; i < Habit.MODES.length; i += 3) {
      LinearLayout l = put(modeBox, row());
      for (int k = i; k < i + 3; k++) {
        int pos = k;
        if (k >= Habit.MODES.length) {
          flex(l);
          continue;
        }
        TextView t =
            add(
                l,
                pill(
                    Habit.MODES[k],
                    h.mode == k,
                    () -> {
                      remember();
                      h.mode = pos;
                      modes();
                    }),
                0,
                W,
                1);
        pad(t, 2, 12);
        t.setSelected(k == h.mode);
      }
      space(modeBox, 4);
    }
    switch (h.mode) {
      case Habit.CHOICE -> {
        hint(details, "每行一个选项，填写 2 至 6 项");
        options = put(details, field(h.options, "例：\n已经完成\n还没开始", 500, false));
        options.setMinLines(2);
        hint(details, "正确选项序号（从 1 开始）");
        answer =
            put(
                details,
                field(choice.isEmpty() ? "" : "" + (Integer.parseInt(choice) + 1), "1", 1, true));
        answer.setInputType(InputType.TYPE_CLASS_NUMBER);
      }
      case Habit.TYPE -> {
        hint(details, "打卡时需照着输入，区分大小写");
        answer = put(details, field(typed, "要复述的文字", 150, true));
      }
      case Habit.DRAW -> hint(details, "在画板上手写。只检测笔画，不识别文字或保存笔迹。");
      case Habit.MATH -> hint(details, "每次生成一道两位数加法题。");
      case Habit.TIMER -> {
        hint(details, "专注分钟数（1 至 120）");
        minutes = put(details, field("" + h.duration, "分钟", 3, true));
        minutes.setInputType(InputType.TYPE_CLASS_NUMBER);
      }
      case Habit.JOURNAL -> hint(details, "写下一句话，之后可以在统计页回看。");
    }
  }

  void levelOptions() {
    levels.removeAllViews();
    LinearLayout l = put(levels, row());
    for (int i = 0; i <= 3; i++) {
      int n = i;
      TextView b =
          add(
              l,
              pill(
                  i == 0 ? "不重复" : "追加 " + n + " 次",
                  h.retries == i,
                  () -> {
                    h.retries = n;
                    levelOptions();
                  }),
              0,
              W,
              1);
      pad(b, 1, 12);
      b.setTextSize(14);
    }
    if (h.retries > 0) {
      space(levels, 10);
      LinearLayout times = put(levels, row());
      for (int n : new int[] {5, 10, 15, 30}) {
        TextView b =
            add(
                times,
                pill(
                    n + " 分钟",
                    h.interval == n,
                    () -> {
                      h.interval = n;
                      levelOptions();
                    }),
                0,
                W,
                1);
        pad(b, 1, 12);
      }
      hint(levels, "未回应时，每隔 " + h.interval + " 分钟升级提醒，最多追加 " + h.retries + " 次。");
    }
  }

  void photo() {
    photoBox.removeAllViews();
    picture(photoBox, h.photo);
    if (!h.photo.isEmpty())
      put(
          photoBox,
          pill(
              "移除图片",
              false,
              () -> {
                discardDraft();
                h.photo = "";
                photo();
              }));
    else
      put(
              photoBox,
              pill(
                  importing ? "正在导入…" : "＋ 添加题图",
                  false,
                  () -> {
                    if (!importing) systemPicker();
                  }))
          .setTextColor(BLUE);
  }

  void systemPicker() {
    try {
      startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
              .setType("image/*")
              .addCategory(Intent.CATEGORY_OPENABLE),
          22);
    } catch (ActivityNotFoundException e) {
      toast("此设备缺少选图器");
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code != 22 || result != RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    importing = true;
    photo();
    new Thread(
            () -> {
              String file = UUID.randomUUID() + ".jpg";
              try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                  BitmapFactory.decodeStream(in, null, opts);
                }
                int max = Math.max(opts.outWidth, opts.outHeight);
                if (max <= 0 || max > 65000) throw new IOException();
                opts.inJustDecodeBounds = false;
                opts.inSampleSize = 1;
                while (max / opts.inSampleSize > 1600) opts.inSampleSize *= 2;
                try (InputStream in = getContentResolver().openInputStream(uri);
                    FileOutputStream out = openFileOutput(file, MODE_PRIVATE)) {
                  Bitmap b = BitmapFactory.decodeStream(in, null, opts);
                  if (b == null || !b.compress(Bitmap.CompressFormat.JPEG, 90, out))
                    throw new IOException();
                }
                runOnUiThread(
                    () -> {
                      if (isDestroyed() || isFinishing()) {
                        remove(file);
                        return;
                      }
                      h.photo = file;
                      importing = false;
                      photo();
                    });
              } catch (IOException | RuntimeException e) {
                remove(file);
                runOnUiThread(
                    () -> {
                      importing = false;
                      toast("图片无法读取，请尝试另一张");
                      photo();
                    });
              }
            })
        .start();
  }

  void remove(String file) {
    if (!file.isEmpty()) deleteFile(file);
  }

  void discardDraft() {
    if (!h.photo.equals(original)) remove(h.photo);
  }

  @Override
  protected void onDestroy() {
    if (isFinishing() && h != null) discardDraft();
    super.onDestroy();
  }

  int number(EditText field) {
    try {
      return Integer.parseInt(value(field));
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  String value(EditText field) {
    return field.getText().toString().trim();
  }

  void save() {
    if (importing) {
      toast("请等待题图导入完成");
      return;
    }
    remember();
    h.name = value(name);
    h.prompt = value(prompt);
    if (h.name.isEmpty()) {
      name.requestFocus();
      name.setError("请输入习惯名称");
      return;
    }
    if (h.days == 0) {
      toast("至少选择一天");
      return;
    }
    h.answer = "";
    if (h.mode == Habit.CHOICE) {
      if (h.prompt.isEmpty() && h.photo.isEmpty()) {
        toast("请填写问题或添加题图");
        return;
      }
      String[] list = h.options.split("\n");
      if (list.length < 2
          || list.length > 6
          || Arrays.stream(list).anyMatch(s -> s.trim().isEmpty())) {
        toast("请填写 2 至 6 个选项，每行一项");
        return;
      }
      int index = number(answer) - 1;
      if (index < 0 || index >= list.length) {
        toast("请检查正确选项序号");
        return;
      }
      h.answer = "" + index;
    } else h.options = "";
    if (h.mode == Habit.TYPE) {
      h.answer = typed;
      if (typed.isEmpty()) {
        toast("请填写要复述的文字");
        return;
      }
    }
    if (h.mode == Habit.TIMER && (h.duration < 1 || h.duration > 120)) {
      toast("请输入 1 至 120 分钟");
      return;
    }
    h.alarm = alarm.isChecked();
    h.enabled = enabled.isChecked();
    r = new Reminders(this);
    r.reset(h);
    if (!original.equals(h.photo)) remove(original);
    original = h.photo;
    if (h.enabled
        && Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        && (!r.prefs.getBoolean("asked", false)
            || shouldShowRequestPermissionRationale(
                android.Manifest.permission.POST_NOTIFICATIONS))) {
      permission();
      return;
    }
    saved();
  }

  void saved() {
    if (h.enabled && !r.nm.areNotificationsEnabled()) {
      toast("已保存，请到设置开启通知");
      finish();
      return;
    }
    String next =
        Habit.date(h.slot).equals(LocalDate.now())
            ? "今天"
            : Habit.date(h.slot).getMonthValue()
                + " 月 "
                + Habit.date(h.slot).getDayOfMonth()
                + " 日";
    toast(
        !h.enabled
            ? "习惯已暂停"
            : "下次提醒 · " + next + " " + Habit.time(h.slot) + (r.exact() ? "" : "（可能延迟）"));
    finish();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    super.onRequestPermissionsResult(code, p, result);
    saved();
  }
}

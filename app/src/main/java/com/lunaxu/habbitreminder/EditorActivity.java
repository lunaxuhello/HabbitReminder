package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

public final class EditorActivity extends Ui {
  Habit h;
  String original, typed = "";
  private List<Object> initial;
  EditText name, prompt, answer;
  private final ArrayList<String> choices = new ArrayList<>();
  private final ArrayList<EditText> inputs = new ArrayList<>();
  private final ArrayList<ImageView> radios = new ArrayList<>();
  int choice;
  LinearLayout timeBox, modeBox, details, photoBox, choiceBox, levels;
  ImageView icon;
  TextView problem;
  boolean importing, expanded, committed;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (state != null && state.containsKey("committedId")) {
      committed = true;
      h = db.find(state.getLong("committedId"));
      if (h != null) {
        original = h.photo;
        saved();
      } else finish();
      return;
    }
    long id = getIntent().getLongExtra("id", 0);
    h = id == 0 ? Habit.template(getIntent().getIntExtra("template", -1)) : db.find(id);
    if (h == null) {
      finish();
      return;
    }
    original = h.photo;
    initial = Draft.values(h);
    if (state != null) {
      Draft.read(h, state.getBundle("draft"));
      expanded = state.getBoolean("expanded");
      typed = state.getString("typed", "");
      choices.addAll(state.getStringArrayList("choices"));
      choice = state.getInt("choice");
      initial =
          state.getSerializable("initial") instanceof List<?> saved
              ? new ArrayList<>(saved)
              : initial;
    } else {
      if (h.mode == Habit.CHOICE) {
        choices.addAll(Arrays.asList(h.options.split("\n", -1)));
        choice = Integer.parseInt(h.answer);
      }
      if (h.mode == Habit.TYPE) typed = h.answer;
      expanded = !h.photo.isEmpty() || !h.prompt.isEmpty();
    }
    while (choices.size() < 2) choices.add("");
    handleBack(this::leave);
    LinearLayout top = header(id == 0 ? "新建习惯" : "编辑习惯", this::leave);
    add(top, action("预览", this::preview), W, W, 0);

    space(body, 8);
    LinearLayout title = put(body, row());
    title.setBackground(shape(PANEL, 20, LINE));
    pad(title, 14, 14);
    FrameLayout avatar = add(title, new FrameLayout(this), 54, 54, 0);
    icon = badge(h.icon);
    pad(icon, 12, 12);
    avatar.addView(icon, dp(52), dp(52));
    ImageView pen = icon(R.drawable.ic_pen_line, ON_ACCENT, 4);
    pen.setBackground(shape(ACCENT, 20, PANEL));
    avatar.addView(pen, new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.END | Gravity.BOTTOM));
    avatar.setContentDescription("选择习惯图标");
    tap(avatar, 28, this::icons);
    space(title, 6);
    name = add(title, field(h.name, "输入习惯名称", 48, true), 0, W, 1);
    name.setTextSize(18);
    weight(name, 550);
    name.setBackground(null);
    pad(name, 6, 10);
    name.setContentDescription("习惯名称");
    name.setOnEditorActionListener(
        (v, action, event) -> {
          hideInput();
          body.requestFocus();
          return true;
        });

    LinearLayout schedule = section(body, "时间安排");
    TextView plus = add(schedule, action("添加时间", () -> pick(-1)), W, W, 0);
    plus.setMinHeight(dp(36));
    pad(plus, 6, 4);
    timeBox = group(body);
    times();
    section(body, "打卡内容");
    modeBox = group(body);
    modes();
    section(body, "提醒设置");
    levels = group(body);
    levelOptions();
    if (id != 0) {
      space(body, 16);
      LinearLayout controls = group(body);
      Switch on = toggle("启用习惯", h.enabled);
      option(controls, R.drawable.ic_bell, "启用习惯", "暂停后保留打卡记录", on, on::toggle);
      on.setOnCheckedChangeListener((v, checked) -> h.enabled = checked);
      space(body, 9);
      TextView remove =
          put(
              body,
              action(
                  "删除习惯",
                  () ->
                      confirm(
                          "删除「" + h.name + "」？",
                          "将取消后续提醒并删除题图，已有的打卡记录会保留。",
                          "删除",
                          true,
                          () -> {
                            r.cancel(h);
                            db.delete(h.id);
                            remove(original);
                            result("习惯已删除", false);
                            finish();
                          })));
      remove.setTextColor(RED);
    }
    LinearLayout foot = footer();
    problem = put(foot, text("", 14, RED));
    problem.setVisibility(View.GONE);
    problem.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    inset(problem, 3, 0, 3, 9);
    put(foot, primary(id == 0 ? "创建习惯" : "保存修改", this::save));
    name.addTextChangedListener(watch(this::clearProblem));
    if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("y")));
  }

  void clearProblem() {
    if (problem != null) problem.setVisibility(View.GONE);
  }

  void error(String s, View target) {
    problem.setText(s);
    problem.setVisibility(View.VISIBLE);
    if (target instanceof EditText e) focusInput(e);
    if (target != null)
      target.post(
          () ->
              target.requestRectangleOnScreen(
                  new Rect(0, -dp(12), target.getWidth(), target.getHeight() + dp(12)), true));
  }

  private void remember() {
    h.name = name.getText().toString().trim();
    if (prompt != null) h.prompt = prompt.getText().toString().trim();
    if (answer != null) typed = answer.getText().toString().trim();
    for (int i = 0; i < inputs.size(); i++)
      choices.set(i, inputs.get(i).getText().toString().trim());
    h.answer = h.mode == Habit.CHOICE ? "" + choice : h.mode == Habit.TYPE ? typed : "";
    h.options = h.mode == Habit.CHOICE ? String.join("\n", choices) : "";
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    if (h == null || name == null) return;
    if (committed) {
      out.putLong("committedId", h.id);
      return;
    }
    remember();
    out.putBundle("draft", Draft.pack(h));
    out.putBoolean("expanded", expanded);
    out.putStringArrayList("choices", new ArrayList<>(choices));
    out.putInt("choice", choice);
    out.putString("typed", typed);
    out.putInt("y", scroll.getScrollY());
    out.putSerializable("initial", new ArrayList<>(initial));
  }

  private void leave() {
    remember();
    if (!committed && !initial.equals(Draft.values(h))) {
      confirm("放弃这次修改？", "还没有保存，离开后这些更改会丢失。", "放弃修改", true, this::finish);
    } else finish();
  }

  private void icons() {
    sheet(
        "选择图标",
        panel -> {
          for (int i = 0; i < Habit.ICONS.length; i += 4) {
            LinearLayout line = put(panel, row());
            for (int k = i; k < i + 4; k++) {
              int index = k;
              FrameLayout cell = add(line, new FrameLayout(this), 0, 66, 1);
              ImageView symbol = badge(k);
              cell.addView(symbol, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));
              if (h.icon == k) cell.setBackground(shape(0, 18, ACCENT));
              cell.setSelected(h.icon == k);
              cell.setContentDescription(Habit.NAMES[k]);
              tap(
                  cell,
                  () -> {
                    h.icon = index;
                    setBadge(icon, index);
                    closeSheet();
                  });
            }
          }
        });
  }

  private void days() {
    sheet(
        "重复日期",
        box -> {
          int[] selected = {h.days};
          LinearLayout shortcuts = put(box, row());
          space(box, 18);
          LinearLayout days = put(box, row());
          space(box, 22);
          TextView save =
              put(
                  box,
                  primary(
                      "完成",
                      () -> {
                        if (selected[0] != 0) {
                          h.days = selected[0];
                          closeSheet();
                          times();
                        }
                      }));
          Runnable draw =
              new Runnable() {
                @Override
                public void run() {
                  shortcuts.removeAllViews();
                  days.removeAllViews();
                  for (int v : new int[] {127, 31, 96}) {
                    if (v != 127) space(shortcuts, 7);
                    TextView t =
                        add(
                            shortcuts,
                            chip(
                                v == 127 ? "每天" : v == 31 ? "周一至五" : "周末",
                                v == selected[0],
                                () -> {
                                  selected[0] = v;
                                  run();
                                }),
                            0,
                            W,
                            1);
                    pad(t, 3, 7);
                  }
                  for (int i = 0; i < 7; i++) {
                    int bit = 1 << i;
                    boolean on = (selected[0] & bit) != 0;
                    LinearLayout col = add(days, column(), 0, W, 1);
                    col.setGravity(Gravity.CENTER);
                    int size = Math.min(42, (widthDp() - 44) / 7 - 1);
                    TextView label =
                        add(col, center(Habit.DAYS[i], 15, on ? ON_ACCENT : MUTED), size, size, 0);
                    label.setBackground(shape(on ? ACCENT : SOFT, 30, 0));
                    col.setMinimumHeight(dp(48));
                    col.setContentDescription("星期" + Habit.DAYS[i]);
                    col.setSelected(on);
                    tap(
                        col,
                        22,
                        () -> {
                          selected[0] ^= bit;
                          run();
                        });
                  }
                  save.setText(selected[0] != 0 ? "完成" : "至少选择一天");
                  enabled(save, selected[0] != 0);
                }
              };
          draw.run();
        });
  }

  private void pick(int old) {
    if (old < 0 && h.times.size() >= 12) {
      error("每天最多添加 12 个时间", timeBox);
      return;
    }
    hideInput();
    clearProblem();
    int initial = old < 0 ? (h.times.last() + 60) % 1440 : old;
    new TimePickerDialog(
            this,
            (v, hour, min) -> {
              int n = hour * 60 + min;
              if (h.times.contains(n)) {
                if (old != n) error("这个时间已经在计划里了", timeBox);
                return;
              }
              h.times.remove(old);
              h.times.add(n);
              times();
            },
            initial / 60,
            initial % 60,
            true)
        .show();
  }

  private void times() {
    timeBox.removeAllViews();
    clearProblem();
    valueRow(timeBox, R.drawable.ic_repeat_2, "重复", h.repeat(), this::days);
    for (int m : h.times) {
      divider(timeBox, 49);
      LinearLayout row = put(timeBox, row());
      inset(row, 16, 4, 8, 4);
      row.setMinimumHeight(dp(59));
      add(row, icon(R.drawable.ic_clock_3, ACCENT, 0), 21, 21, 0);
      space(row, 12);
      add(row, weight(text(Habit.clock(m), 19, INK), 550), 0, W, 1);
      if (h.times.size() > 1) {
        ImageView remove =
            add(
                row,
                button(
                    R.drawable.ic_x,
                    "移除 " + Habit.clock(m),
                    () -> {
                      h.times.remove(m);
                      times();
                    }),
                48,
                48,
                0);
        pad(remove, 15, 15);
        remove.setColorFilter(MUTED);
      } else {
        add(row, chevron(), 19, 19, 0);
        space(row, 8);
      }
      tap(row, () -> pick(m));
    }
  }

  private void chooseMode() {
    sheet(
        "打卡方式",
        sheet -> {
          for (int i = 0; i < Habit.MODES.length; i++) {
            int mode = i;
            LinearLayout item =
                option(
                    sheet,
                    Habit.MODE_ICONS[i],
                    Habit.MODES[i],
                    Habit.EXAMPLES[i],
                    i == h.mode ? icon(R.drawable.ic_check, ACCENT, 0) : null,
                    () -> {
                      closeSheet();
                      if (h.mode == mode) return;
                      remember();
                      h.mode = mode;
                      clearProblem();
                      modes();
                      reveal(details, 4);
                    });
            item.setSelected(i == h.mode);
            if (i == h.mode) item.setBackground(shape(WASH, 16, 0));
          }
        });
  }

  private void modes() {
    modeBox.removeAllViews();
    inputs.clear();
    radios.clear();
    answer = prompt = null;
    valueRow(modeBox, Habit.MODE_ICONS[h.mode], "打卡方式", Habit.MODES[h.mode], this::chooseMode);
    divider(modeBox, 49);
    if (h.mode == Habit.TIMER) {
      valueRow(modeBox, R.drawable.ic_clock_3, "专注时长", h.duration + " 分钟", this::duration);
      divider(modeBox, 49);
    }
    details = put(modeBox, column());
    if (!expanded && h.mode == Habit.QUICK) {
      option(
          details,
          R.drawable.ic_image_plus,
          "添加提示或图片",
          "",
          chevron(),
          () -> {
            expanded = true;
            modes();
            focusInput(prompt);
            reveal(details, 4);
          });
      return;
    }
    inset(details, 14, 10, 14, 12);
    String placeholder =
        switch (h.mode) {
          case Habit.CHOICE -> "输入问题，或添加题图";
          case Habit.DRAW -> "要写什么？例如，写下今天的目标";
          case Habit.JOURNAL -> "给自己一个问题（可选）";
          default -> "写给自己的提示（可选）";
        };
    prompt = put(details, field(h.prompt, placeholder, 400, false));
    prompt.setContentDescription("问题或提示");
    prompt.addTextChangedListener(watch(this::clearProblem));
    photoBox = put(details, column());
    photo();
    switch (h.mode) {
      case Habit.CHOICE -> {
        label(details, "点选左侧圆圈，设置正确答案");
        choiceBox = put(details, column());
        options();
      }
      case Habit.TYPE -> {
        label(details, "需要复述的文字");
        answer = put(details, field(typed, "打卡时需照着输入", 150, true));
        answer.setContentDescription("复述目标");
        answer.addTextChangedListener(watch(this::clearProblem));
      }
      case Habit.DRAW -> hint(details, "手写只检查笔画长度，不识别文字，也不保存笔迹。");
      case Habit.MATH -> hint(details, "每次打卡会生成一道两位数加法题。");
      case Habit.JOURNAL -> hint(details, "写下的内容可以在「回顾」里重读。");
    }
  }

  private void options() {
    choiceBox.removeAllViews();
    inputs.clear();
    radios.clear();
    for (int i = 0; i < choices.size(); i++) {
      int index = i;
      if (i != 0) space(choiceBox, 7);
      LinearLayout option = put(choiceBox, row());
      ImageView radio =
          add(
              option,
              button(
                  R.drawable.ic_circle,
                  "将选项 " + (i + 1) + " 设为正确答案",
                  () -> {
                    choice = index;
                    selectAnswer();
                    clearProblem();
                  }),
              44,
              48,
              0);
      radios.add(radio);
      EditText field = add(option, field(choices.get(i), "选项 " + (i + 1), 160, true), 0, W, 1);
      field.setContentDescription("选项 " + (i + 1));
      field.addTextChangedListener(watch(this::clearProblem));
      inputs.add(field);
      if (choices.size() > 2) {
        ImageView remove =
            add(
                option,
                button(
                    R.drawable.ic_minus,
                    "删除选项 " + (i + 1),
                    () -> {
                      remember();
                      choices.remove(index);
                      if (choice == index) choice = 0;
                      else if (choice > index) choice--;
                      options();
                      clearProblem();
                    }),
                42,
                48,
                0);
        remove.setColorFilter(MUTED);
      }
    }
    selectAnswer();
    if (choices.size() < 6) {
      space(choiceBox, 5);
      put(
          choiceBox,
          action(
              "添加选项",
              () -> {
                remember();
                choices.add("");
                options();
                focusInput(inputs.get(inputs.size() - 1));
              }));
    }
  }

  private void selectAnswer() {
    for (int i = 0; i < radios.size(); i++) {
      ImageView v = radios.get(i);
      v.setImageResource(i == choice ? R.drawable.ic_circle_check : R.drawable.ic_circle);
      v.setColorFilter(i == choice ? ACCENT : MUTED);
      v.setSelected(i == choice);
    }
  }

  private void duration() {
    sheet(
        "专注时长",
        box -> {
          LinearLayout l = put(box, row());
          EditText e = add(l, field("" + h.duration, "1 至 120", 3, true), 0, W, 1);
          e.setInputType(InputType.TYPE_CLASS_NUMBER);
          space(l, 10);
          add(l, text("分钟", 16, INK), W, W, 0);
          space(box, 12);
          LinearLayout shortcuts = put(box, row());
          for (int n : new int[] {2, 5, 15, 25}) {
            if (n != 2) space(shortcuts, 7);
            add(
                shortcuts,
                chip(
                    "" + n,
                    false,
                    () -> {
                      e.setText(String.format(Locale.ROOT, "%d", n));
                      e.setSelection(e.length());
                    }),
                0,
                W,
                1);
          }
          space(box, 20);
          Runnable done =
              () -> {
                int value;
                try {
                  value = Integer.parseInt(e.getText().toString());
                } catch (NumberFormatException ex) {
                  value = 0;
                }
                if (value < 1 || value > 120) {
                  e.setError("请输入 1 至 120 分钟");
                  return;
                }
                h.duration = value;
                remember();
                closeSheet();
                modes();
              };
          put(box, primary("完成", done));
          e.setOnEditorActionListener(
              (v, i, event) -> {
                if (i == EditorInfo.IME_ACTION_DONE) {
                  done.run();
                  return true;
                }
                return false;
              });
        });
  }

  private void levelOptions() {
    levels.removeAllViews();
    String desc = h.retries == 0 ? "不重复" : "每 " + h.interval + " 分钟，最多 " + h.retries + " 次";
    valueRow(levels, R.drawable.ic_bell_ring, "未打卡时", desc, this::retries);
    divider(levels, 49);
    Switch alarm = toggle("闹钟模式", h.alarm);
    String when = h.retries == 0 ? "到点时" : "最后一次提醒时";
    String info = when + "使用闹铃，并尝试在锁屏显示";
    option(levels, R.drawable.ic_alarm_clock, "闹钟模式", info, alarm, alarm::toggle);
    alarm.setOnCheckedChangeListener((v, on) -> h.alarm = on);
  }

  private void retries() {
    sheet(
        "未打卡时",
        box -> {
          int[] count = {h.retries}, delay = {h.interval};
          label(box, "追加提醒次数");
          LinearLayout amounts = put(box, row());
          TextView label = label(box, "每次间隔");
          LinearLayout times = put(box, row());
          space(box, 10);
          TextView example = hint(box, "");
          TextView policy = hint(box, "到下一个时间点、午夜或 3 小时后停止，以最早的时间为准。");
          space(box, 12);
          put(
              box,
              primary(
                  "完成",
                  () -> {
                    h.retries = count[0];
                    h.interval = delay[0];
                    closeSheet();
                    levelOptions();
                  }));
          Runnable update =
              new Runnable() {
                @Override
                public void run() {
                  amounts.removeAllViews();
                  times.removeAllViews();
                  for (int i = 0; i < 4; i++) {
                    int index = i;
                    if (i > 0) space(amounts, 6);
                    TextView t =
                        add(
                            amounts,
                            chip(
                                i == 0 ? "不重复" : i + " 次",
                                count[0] == i,
                                () -> {
                                  count[0] = index;
                                  run();
                                }),
                            0,
                            W,
                            1);
                    pad(t, 2, 8);
                  }
                  int visibility = count[0] == 0 ? View.GONE : View.VISIBLE;
                  label.setVisibility(visibility);
                  times.setVisibility(visibility);
                  policy.setVisibility(visibility);
                  for (int d : new int[] {5, 10, 15, 30}) {
                    if (d != 5) space(times, 6);
                    TextView t =
                        add(
                            times,
                            chip(
                                d + " 分钟",
                                delay[0] == d,
                                () -> {
                                  delay[0] = d;
                                  run();
                                }),
                            0,
                            W,
                            1);
                    pad(t, 2, 8);
                  }
                  if (count[0] == 0) example.setText("只在设定的时间提醒一次。");
                  else {
                    int begin = h.times.first();
                    StringBuilder s = new StringBuilder("以 " + Habit.clock(begin) + " 为例");
                    int added = 0;
                    for (int i = 1; i <= count[0]; i++) {
                      int minute = begin + i * delay[0];
                      if (minute >= 1440
                          || h.times.higher(begin) != null && minute >= h.times.higher(begin))
                        break;
                      s.append(added++ == 0 ? "，未打卡会在 " : "、").append(Habit.clock(minute));
                    }
                    example.setText(s.append(added == 0 ? "，下一次计划或午夜前没有足够时间追加提醒。" : " 再次提醒。"));
                  }
                }
              };
          update.run();
        });
  }

  void photo() {
    photoBox.removeAllViews();
    if (!h.photo.isEmpty()) {
      space(photoBox, 10);
      picture(photoBox, h.photo);
      put(
          photoBox,
          action(
              "移除图片",
              () -> {
                discardDraft();
                h.photo = "";
                photo();
              }));
    } else {
      LinearLayout attach = add(photoBox, row(), W, 46, 0);
      pad(attach, 4, 0);
      add(attach, icon(R.drawable.ic_image_plus, ACCENT, 0), 19, 19, 0);
      space(attach, 7);
      add(attach, text(importing ? "正在导入…" : "添加图片", 14, ACCENT), W, W, 0);
      tap(
          attach,
          () -> {
            if (!importing) systemPicker();
          });
    }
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

  private boolean validate(boolean preview) {
    clearProblem();
    if (importing) {
      error("请等待图片导入完成", photoBox);
      return false;
    }
    remember();
    if (!preview && h.name.isEmpty()) {
      error("给这个习惯起个名字", name);
      return false;
    }
    if (h.days == 0) {
      error("至少选择一个重复日", timeBox);
      return false;
    }
    if (h.mode == Habit.CHOICE) {
      if (h.prompt.isEmpty() && h.photo.isEmpty()) {
        error("请填写问题或添加题图", prompt);
        return false;
      }
      Set<String> seen = new HashSet<>();
      for (int i = 0; i < choices.size(); i++) {
        String s = choices.get(i);
        if (s.isEmpty()) {
          error("请填写选项 " + (i + 1), inputs.get(i));
          return false;
        }
        if (!seen.add(s)) {
          error("选项内容重复，请换一个答案", inputs.get(i));
          return false;
        }
      }
    }
    if (h.mode == Habit.TYPE && typed.isEmpty()) {
      error("请填写需要复述的文字", answer);
      return false;
    }
    return true;
  }

  void preview() {
    if (!validate(true)) return;
    hideInput();
    startActivity(new Intent(this, CheckInActivity.class).putExtra("preview", Draft.pack(h)));
  }

  void save() {
    if (committed || !validate(false)) return;
    hideInput();
    r = new Reminders(this);
    r.reset(h);
    committed = true;
    if (!original.equals(h.photo)) remove(original);
    original = h.photo;
    feedback();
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

  private void result(String message, boolean created) {
    setResult(RESULT_OK, new Intent().putExtra("message", message).putExtra("created", created));
    if (getCallingActivity() == null) toast(message);
  }

  void saved() {
    LocalDate next = Habit.date(h.slot);
    String day =
        next.equals(LocalDate.now())
            ? "今天"
            : next.equals(LocalDate.now().plusDays(1))
                ? "明天"
                : next.format(DateTimeFormatter.ofPattern("M月d日"));
    String msg =
        !h.enabled
            ? "已暂停这个习惯"
            : !r.nm.areNotificationsEnabled()
                ? "已保存，开启通知后可接收提醒"
                : "下次提醒  " + day + " " + Habit.time(h.slot) + (r.exact() ? "" : "（可能延迟）");
    result(msg, getIntent().getLongExtra("id", 0) == 0);
    finish();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    super.onRequestPermissionsResult(code, p, result);
    if (committed) saved();
  }
}

package com.lunaxu.habbitreminder;

import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Shared controls for the habit and chain editors. */
abstract class FormActivity extends Ui {
  EditText name;
  private ImageView icon;
  private int selected;

  void titleInput(String type, String initialName, int index, IntConsumer changed) {
    selected = index;
    space(body, 8);
    LinearLayout title = put(body, row());
    pad(title, 1, 10);
    FrameLayout avatar = add(title, new FrameLayout(this), 54, 54, 0);
    icon = badge(selected);
    pad(icon, 12, 12);
    avatar.addView(icon, dp(52), dp(52));
    ImageView pen = icon(R.drawable.ic_pen_line, ON_ACCENT, 4);
    pen.setBackground(shape(ACCENT, 20, PANEL));
    avatar.addView(pen, new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.END | Gravity.BOTTOM));
    avatar.setContentDescription("选择" + type + "图标");
    tap(avatar, 28, () -> icons(changed));
    space(title, 6);
    name = add(title, field(initialName, "输入" + type + "名称", 48, true), 0, W, 1);
    name.setTextSize(21);
    weight(name, 600);
    name.setBackground(null);
    pad(name, 6, 10);
    name.setContentDescription(type + "名称");
    name.setOnEditorActionListener(
        (v, action, event) -> {
          hideInput();
          body.requestFocus();
          return true;
        });
  }

  private void icons(IntConsumer changed) {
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
              if (selected == k) cell.setBackground(shape(WASH, 18, 0));
              cell.setSelected(selected == k);
              cell.setContentDescription(Habit.NAMES[k]);
              tap(
                  cell,
                  () -> {
                    selected = index;
                    changed.accept(index);
                    setBadge(icon, index);
                    closeSheet();
                  });
            }
          }
        });
  }

  void chooseMinutes(String title, int current, int max, int[] choices, IntConsumer chosen) {
    sheet(
        title,
        box -> {
          LinearLayout l = put(box, row());
          EditText e = add(l, field("" + current, "1 至 " + max, 3, true), 0, W, 1);
          e.setInputType(InputType.TYPE_CLASS_NUMBER);
          space(l, 10);
          add(l, text("分钟", 16, INK), W, W, 0);
          space(box, 12);
          LinearLayout shortcuts = put(box, row());
          for (int n : choices) {
            if (n != choices[0]) space(shortcuts, 7);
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
                if (value < 1 || value > max) {
                  e.setError("请输入 1 至 " + max + " 分钟");
                  return;
                }
                closeSheet();
                chosen.accept(value);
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
}

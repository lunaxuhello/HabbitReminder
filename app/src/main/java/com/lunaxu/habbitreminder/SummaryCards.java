package com.lunaxu.habbitreminder;

import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

/** Quiet category colours are confined to summaries, with a text label for each state. */
final class SummaryCards {
  private static final int[] LIGHT = {0xffeae4f6, 0xfff8e4d4, 0xffdbede2, 0xfff1f1f2};
  private static final int[] DARK = {0xff383043, 0xff49372d, 0xff283e35, 0xff262627};

  static void draw(Ui ui, String[] labels, int[] values, int selected, IntConsumer action) {
    LinearLayout row = ui.put(ui.body, ui.row());
    boolean compact = ui.widthDp() < 360 || ui.largeText();
    for (int i = 0; i < values.length; i++) {
      if (i > 0) ui.space(row, compact ? 6 : 9);
      LinearLayout card = ui.add(row, ui.column(), 0, Ui.W, 1);
      boolean active = selected == i && i != 0;
      int color = (ui.dark ? DARK : LIGHT)[i];
      card.setBackground(ui.shape(active ? Ui.mix(color, ui.INK, .09f) : color, 19, 0));
      int padding = compact ? 6 : 12;
      ui.pad(card, padding, 13);
      card.setGravity(Gravity.CENTER_VERTICAL);
      TextView value = ui.put(card, ui.weight(ui.text("" + values[i], 29, ui.INK), 550));
      value.setMaxLines(1);
      value.setMinHeight(ui.dp(38));
      value.setAutoSizeTextTypeUniformWithConfiguration(12, 29, 1, TypedValue.COMPLEX_UNIT_SP);
      ui.space(card, 4);
      TextView label = ui.put(card, ui.text(labels[i], 13, Ui.mix(ui.INK, ui.PAPER, .18f)));
      if (active) {
        ui.bold(label);
        android.graphics.drawable.Drawable check = ui.getDrawable(R.drawable.ic_check).mutate();
        check.setBounds(0, 0, ui.dp(14), ui.dp(14));
        check.setTint(ui.INK);
        if (!compact) label.setCompoundDrawablesRelative(null, null, check, null);
      }
      label.setMinHeight(ui.dp(20));
      label.setMaxLines(1);
      label.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP);
      if (compact) {
        value.setGravity(Gravity.CENTER);
        label.setGravity(Gravity.CENTER);
      }
      card.setContentDescription(labels[i] + "，" + values[i]);
      card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
      value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      if (action != null) {
        int index = i;
        card.setSelected(i == selected);
        ui.tap(card, 19, () -> action.accept(index));
        ui.press(card);
      }
    }
  }
}

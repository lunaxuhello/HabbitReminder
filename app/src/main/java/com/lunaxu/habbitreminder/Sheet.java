package com.lunaxu.habbitreminder;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** A bounded, scrollable bottom sheet that leaves Android back and outside-tap dismissal intact. */
final class Sheet extends Dialog {
  final LinearLayout content;
  private final LinearLayout panel;
  private float startY;

  // The drag handle has a separate, labelled close button for accessibility services.
  @android.annotation.SuppressLint("ClickableViewAccessibility")
  Sheet(Ui ui, String title) {
    super(
        ui,
        ui.dark
            ? android.R.style.Theme_Material_Dialog_NoActionBar
            : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
    setCanceledOnTouchOutside(true);
    panel = ui.column();
    GradientDrawable bg = ui.shape(ui.PANEL, 0, 0);
    float r = ui.dp(26);
    bg.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
    panel.setBackground(bg);
    panel.setClipToOutline(true);
    LinearLayout handle = ui.add(panel, ui.column(), Ui.F, 24, 0);
    handle.setGravity(Gravity.CENTER);
    View grab = ui.add(handle, new View(ui), 36, 4, 0);
    grab.setBackground(ui.shape(Ui.mix(ui.MUTED, ui.PANEL, .68f), 3, 0));
    handle.setContentDescription("关闭");
    handle.setOnClickListener(v -> dismiss());
    handle.setOnTouchListener(
        (v, event) -> {
          switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
              panel.animate().cancel();
              startY = event.getRawY();
            }
            case MotionEvent.ACTION_MOVE ->
                panel.setTranslationY(Math.max(0, event.getRawY() - startY));
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
              if (event.getActionMasked() == MotionEvent.ACTION_UP
                  && (panel.getTranslationY() > ui.dp(64)
                      || Math.abs(event.getRawY() - startY)
                          < ViewConfiguration.get(ui).getScaledTouchSlop())) v.performClick();
              else
                panel.animate().translationY(0).setDuration(175).setInterpolator(Ui.EASE).start();
            }
          }
          return true;
        });
    LinearLayout heading = ui.put(panel, ui.row());
    ui.inset(heading, 22, 0, 10, 3);
    TextView text = ui.add(heading, ui.bold(ui.text(title, 20, ui.INK)), 0, Ui.W, 1);
    ui.heading(text);
    ui.add(heading, ui.button(R.drawable.ic_x, "关闭", this::dismiss), 48, 48, 0);
    ScrollView scroll = ui.put(panel, new ScrollView(ui));
    scroll.setVerticalScrollBarEnabled(false);
    content = ui.column();
    ui.inset(content, 20, 2, 20, 24);
    scroll.addView(content, Ui.F, Ui.W);
    setContentView(panel);
    Window win = getWindow();
    win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    win.setGravity(Gravity.BOTTOM);
    win.setDimAmount(ui.dark ? .53f : .26f);
    win.setWindowAnimations(R.style.SheetMotion);
    win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    win.setLayout(Math.min(ui.dp(560), ui.getResources().getDisplayMetrics().widthPixels), Ui.W);
    if (android.os.Build.VERSION.SDK_INT >= 27) {
      win.setNavigationBarColor(ui.PANEL);
      if (!ui.dark)
        win.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    win.setTitle(title);
  }
}

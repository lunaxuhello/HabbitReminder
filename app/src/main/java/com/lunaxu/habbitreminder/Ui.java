package com.lunaxu.habbitreminder;

import android.animation.*;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.File;

/** Shared type scale, surfaces, motion and native controls for the app. */
abstract class Ui extends Activity {
  static final int F = ViewGroup.LayoutParams.MATCH_PARENT, W = ViewGroup.LayoutParams.WRAP_CONTENT;
  static final PathInterpolator EASE = new PathInterpolator(.2f, .75f, .26f, 1f);
  int INK, MUTED, PAPER, PANEL, ACCENT, ON_ACCENT, WASH, SOFT, LINE, RED, AMBER, HONEY;
  boolean dark;
  Reminders r;
  Store db;
  LinearLayout base, body;
  FrameLayout root;
  ScrollView scroll;
  private Dialog dialog;
  private View snack;
  private Runnable customBack;
  private Object backCallback;

  void handleBack(Runnable action) {
    customBack = action;
    if (Build.VERSION.SDK_INT >= 33) {
      if (backCallback != null)
        getOnBackInvokedDispatcher()
            .unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) backCallback);
      backCallback = null;
      if (action != null) {
        android.window.OnBackInvokedCallback callback = action::run;
        backCallback = callback;
        getOnBackInvokedDispatcher()
            .registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
      }
    }
  }

  @Override
  public void onBackPressed() {
    if (customBack != null) customBack.run();
    else super.onBackPressed();
  }

  private final Runnable removeSnack = () -> dismissSnack(true);

  int dp(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  int widthDp() {
    return getResources().getConfiguration().screenWidthDp;
  }

  boolean largeText() {
    return getResources().getConfiguration().fontScale > 1.23f;
  }

  int gutter() {
    return widthDp() < 360 ? 16 : 20;
  }

  boolean motion() {
    return ValueAnimator.areAnimatorsEnabled();
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    dark =
        (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    INK = getColor(R.color.ink);
    MUTED = getColor(R.color.secondary);
    PAPER = getColor(R.color.paper);
    PANEL = getColor(R.color.panel);
    ACCENT = getColor(R.color.accent);
    ON_ACCENT = dark ? 0xff101010 : Color.WHITE;
    WASH = getColor(R.color.tonal);
    SOFT = getColor(R.color.soft);
    LINE = getColor(R.color.divider);
    RED = getColor(R.color.destructive);
    AMBER = getColor(R.color.notice);
    HONEY = getColor(R.color.notice_surface);
    r = new Reminders(this);
    db = r.db;
    root = new FrameLayout(this);
    root.setBackgroundColor(PAPER);
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setDecorFitsSystemWindows(false);
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            Insets in =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            v.setPadding(in.left, in.top, in.right, in.bottom);
            return i;
          });
    }
    setContentView(root);
    base = column();
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(widthDp() > 640 ? dp(640) : F, F, Gravity.CENTER_HORIZONTAL);
    root.addView(base, p);
  }

  @Override
  protected void onDestroy() {
    closeSheet();
    dismissSnack(false);
    super.onDestroy();
  }

  static int mix(int a, int b, float amount) {
    return Color.rgb(
        Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * amount),
        Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * amount),
        Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * amount));
  }

  LinearLayout column() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  LinearLayout row() {
    LinearLayout l = new LinearLayout(this);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  void inset(View v, int l, int t, int r, int b) {
    v.setPadding(dp(l), dp(t), dp(r), dp(b));
  }

  void pad(View v, int x, int y) {
    inset(v, x, y, x, y);
  }

  int size(int x) {
    return x < 0 ? x : dp(x);
  }

  <T extends View> T add(LinearLayout box, T v, int w, int h, float weight) {
    box.addView(v, new LinearLayout.LayoutParams(size(w), size(h), weight));
    return v;
  }

  <T extends View> T put(LinearLayout box, T v) {
    return add(box, v, F, W, 0);
  }

  void space(LinearLayout box, int h) {
    if (h > 0)
      add(
          box,
          new Space(this),
          box.getOrientation() == LinearLayout.HORIZONTAL ? h : 0,
          box.getOrientation() == LinearLayout.VERTICAL ? h : 0,
          0);
  }

  void flex(LinearLayout box) {
    add(box, new Space(this), 0, 0, 1);
  }

  void divider(LinearLayout box, int offset) {
    View d = new View(this);
    d.setBackgroundColor(LINE);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(F, Math.max(1, dp(.55f)));
    p.setMarginStart(dp(offset));
    p.setMarginEnd(dp(16));
    box.addView(d, p);
  }

  GradientDrawable shape(int bg, int radius, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(bg);
    d.setCornerRadius(dp(radius));
    if (border != 0) d.setStroke(Math.max(1, dp(.8f)), border);
    return d;
  }

  void surface(View v, int radius) {
    v.setBackground(shape(SOFT, radius, 0));
  }

  LinearLayout list(LinearLayout parent) {
    return put(parent, column());
  }

  LinearLayout group(LinearLayout parent) {
    LinearLayout box = put(parent, column());
    box.setBackground(shape(PANEL, 20, LINE));
    box.setClipToOutline(true);
    return box;
  }

  void tap(View v, Runnable action) {
    tap(v, 18, action);
  }

  void tap(View v, int radius, Runnable action) {
    v.setOnClickListener(x -> action.run());
    v.setFocusable(true);
    v.setForeground(
        new RippleDrawable(
            ColorStateList.valueOf(dark ? 0x26ffffff : 0x16000000),
            null,
            shape(Color.WHITE, radius, 0)));
  }

  void press(View v) {
    if (!motion()) return;
    StateListAnimator list = new StateListAnimator();
    for (boolean down : new boolean[] {true, false}) {
      float scale = down ? .965f : 1;
      ObjectAnimator a =
          ObjectAnimator.ofPropertyValuesHolder(
              v,
              PropertyValuesHolder.ofFloat(View.SCALE_X, scale),
              PropertyValuesHolder.ofFloat(View.SCALE_Y, scale));
      a.setDuration(down ? 85 : 190);
      a.setInterpolator(EASE);
      list.addState(down ? new int[] {android.R.attr.state_pressed} : new int[] {}, a);
    }
    v.setStateListAnimator(list);
  }

  void reveal(View v, int distance) {
    if (!motion() || !v.isAttachedToWindow()) return;
    v.animate().cancel();
    v.setAlpha(.45f);
    v.setTranslationY(dp(distance));
    v.animate().alpha(1f).translationY(0).setDuration(215).setInterpolator(EASE).start();
  }

  void feedback() {
    root.performHapticFeedback(
        Build.VERSION.SDK_INT >= 30
            ? HapticFeedbackConstants.CONFIRM
            : HapticFeedbackConstants.VIRTUAL_KEY);
  }

  TextView text(String s, int size, int color) {
    TextView t = new TextView(this);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setText(s);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setIncludeFontPadding(false);
    t.setLineSpacing(dp(3), 1);
    if (Build.VERSION.SDK_INT >= 29)
      t.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
    return t;
  }

  TextView center(String s, int size, int color) {
    TextView t = text(s, size, color);
    t.setGravity(Gravity.CENTER);
    return t;
  }

  TextView weight(TextView t, int w) {
    if (Build.VERSION.SDK_INT >= 28) t.setTypeface(Typeface.create(Typeface.SANS_SERIF, w, false));
    else
      t.setTypeface(
          Typeface.create(
              w >= 600 ? "sans-serif" : "sans-serif-medium",
              w >= 600 ? Typeface.BOLD : Typeface.NORMAL));
    return t;
  }

  TextView bold(TextView t) {
    return weight(t, 600);
  }

  TextView line(String s, int size, int color) {
    TextView t = text(s, size, color);
    t.setSingleLine();
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  void heading(TextView t) {
    if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
  }

  LinearLayout section(LinearLayout box, String title) {
    space(box, 22);
    LinearLayout l = put(box, row());
    inset(l, 1, 0, 0, 0);
    TextView name = add(l, bold(text(title, 16, INK)), 0, W, 1);
    heading(name);
    l.setMinimumHeight(dp(28));
    space(box, 10);
    return l;
  }

  TextView hint(LinearLayout box, String s) {
    TextView t = put(box, text(s, 13, MUTED));
    pad(t, 4, 9);
    return t;
  }

  TextView label(LinearLayout box, String s) {
    space(box, 18);
    TextView t = put(box, weight(text(s, 14, MUTED), 550));
    space(box, 9);
    return t;
  }

  ImageView icon(int id, int color, int padding) {
    ImageView v = new ImageView(this);
    v.setImageResource(id);
    v.setColorFilter(color);
    pad(v, padding, padding);
    return v;
  }

  ImageView button(int id, String label, Runnable onTap) {
    ImageView v = icon(id, INK, 12);
    v.setContentDescription(label);
    tap(v, 24, onTap);
    press(v);
    return v;
  }

  int pigment(int i) {
    return dark ? mix(Habit.COLORS[i], Color.WHITE, .48f) : Habit.COLORS[i];
  }

  void setBadge(ImageView v, int i) {
    int color = pigment(i);
    v.setImageResource(Habit.ICONS[i]);
    v.setColorFilter(color);
    v.setBackground(shape(mix(PANEL, color, dark ? .14f : .085f), 14, 0));
  }

  ImageView badge(int i) {
    ImageView v = new ImageView(this);
    pad(v, 11, 11);
    setBadge(v, i);
    return v;
  }

  ImageView chevron() {
    return icon(R.drawable.ic_chevron_right, mix(MUTED, PANEL, .16f), 1);
  }

  TextView action(String title, Runnable onTap) {
    TextView t = weight(center(title, 14, ACCENT), 550);
    t.setMinHeight(dp(44));
    pad(t, 8, 6);
    tap(t, onTap);
    return t;
  }

  TextView chip(String title, boolean selected, Runnable onTap) {
    TextView t = weight(center(title, 14, selected ? ACCENT : MUTED), selected ? 600 : 450);
    t.setBackground(shape(selected ? WASH : SOFT, 22, selected ? ACCENT : 0));
    t.setSelected(selected);
    t.setMinHeight(dp(44));
    pad(t, 8, 8);
    tap(t, 16, onTap);
    return t;
  }

  TextView primary(String title, Runnable onTap) {
    TextView t = bold(center(title, 16, ON_ACCENT));
    t.setMinHeight(dp(54));
    t.setBackground(shape(ACCENT, 40, 0));
    pad(t, 16, 13);
    tap(t, 40, onTap);
    t.setForeground(
        new RippleDrawable(
            ColorStateList.valueOf(dark ? 0x26000000 : 0x39ffffff),
            null,
            shape(Color.WHITE, 40, 0)));
    press(t);
    return t;
  }

  Switch toggle(String description, boolean on) {
    Switch v = new Switch(this);
    v.setChecked(on);
    v.setContentDescription(description);
    int[][] states = {{android.R.attr.state_checked}, {}};
    v.setShowText(false);
    GradientDrawable thumb = shape(Color.WHITE, 14, 0);
    thumb.setSize(dp(22), dp(22));
    v.setThumbDrawable(new InsetDrawable(thumb, dp(3)));
    GradientDrawable track =
        new GradientDrawable() {
          @Override
          public boolean getPadding(Rect out) {
            out.set(dp(3), 0, dp(3), 0);
            return true;
          }
        };
    track.setColor(ACCENT);
    track.setCornerRadius(dp(16));
    track.setSize(dp(48), dp(28));
    v.setTrackDrawable(track);
    v.setSplitTrack(false);
    v.setSwitchMinWidth(dp(48));
    v.setTrackTintList(new ColorStateList(states, new int[] {ACCENT, mix(PANEL, MUTED, .39f)}));
    v.setThumbTintList(
        new ColorStateList(states, new int[] {dark ? ON_ACCENT : Color.WHITE, Color.WHITE}));
    v.setMinimumWidth(dp(48));
    v.setMinimumHeight(dp(48));
    return v;
  }

  EditText field(String value, String placeholder, int max, boolean single) {
    EditText e = new EditText(this);
    e.setTextSize(16);
    e.setTextColor(INK);
    e.setHintTextColor(MUTED);
    e.setSingleLine(single);
    if (single) {
      e.setImeOptions(EditorInfo.IME_ACTION_DONE);
      e.setMinHeight(dp(50));
    } else {
      e.setGravity(Gravity.START | Gravity.TOP);
      e.setMinLines(2);
      e.setLineSpacing(dp(3), 1);
    }
    e.setHint(placeholder);
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
    e.setText(value);
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {android.R.attr.state_focused}, shape(PANEL, 15, ACCENT));
    d.addState(new int[] {}, shape(SOFT, 15, 0));
    e.setBackground(d);
    pad(e, 14, 12);
    return e;
  }

  // These fields sit directly on the page, so their resting fill contrasts with the canvas.
  void inputSurface(EditText e) {
    StateListDrawable field = new StateListDrawable();
    field.addState(new int[] {android.R.attr.state_focused}, shape(PANEL, 17, ACCENT));
    field.addState(new int[] {}, shape(PANEL, 17, mix(PANEL, MUTED, .26f)));
    e.setBackground(field);
    pad(e, 16, 16);
  }

  void enabled(TextView primary, boolean enabled) {
    if (primary.isEnabled() == enabled) return;
    primary.setEnabled(enabled);
    primary.setBackground(shape(enabled ? ACCENT : WASH, 40, 0));
    primary.setTextColor(enabled ? ON_ACCENT : mix(MUTED, INK, .16f));
  }

  void focusInput(EditText e) {
    e.requestFocus();
    e.setSelection(e.length());
    e.post(
        () -> {
          if (e.isAttachedToWindow() && e.hasFocus())
            getSystemService(InputMethodManager.class)
                .showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        });
  }

  void hideInput() {
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
  }

  TextWatcher watch(Runnable changed) {
    return new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

      public void onTextChanged(CharSequence s, int start, int before, int count) {}

      public void afterTextChanged(Editable e) {
        changed.run();
      }
    };
  }

  LinearLayout option(
      LinearLayout box, int glyph, String title, String sub, View end, Runnable action) {
    LinearLayout l = put(box, row());
    l.setMinimumHeight(dp(58));
    pad(l, 16, sub.isEmpty() ? 5 : 13);
    if (glyph != 0) {
      add(l, icon(glyph, ACCENT, 0), 21, 21, 0);
      space(l, 12);
    }
    LinearLayout words = add(l, column(), 0, W, 1);
    put(words, weight(text(title, 16, INK), 500));
    if (!sub.isEmpty()) {
      space(words, 4);
      put(words, text(sub, 13, MUTED));
    }
    if (end != null) {
      space(l, 8);
      add(l, end, end instanceof ImageView ? 19 : W, end instanceof ImageView ? 19 : W, 0);
    }
    if (action != null) tap(l, 8, action);
    return l;
  }

  LinearLayout valueRow(
      LinearLayout parent, int glyph, String title, String value, Runnable click) {
    if (largeText() || value.length() > 10 || widthDp() < 340 && value.length() > 5)
      return option(parent, glyph, title, value, click == null ? null : chevron(), click);
    LinearLayout end = row();
    add(end, text(value, 14, MUTED), W, W, 0);
    if (click != null) {
      space(end, 5);
      add(end, chevron(), 19, 19, 0);
    }
    return option(parent, glyph, title, "", end, click);
  }

  void content(LinearLayout holder) {
    scroll = add(holder, new ScrollView(this), F, 0, 1);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
    body = column();
    inset(body, gutter(), 0, gutter(), 24);
    scroll.addView(body, F, W);
    body.setFocusableInTouchMode(true);
    body.requestFocus();
  }

  LinearLayout header(String title, Runnable onBack) {
    base.removeAllViews();
    LinearLayout top = put(base, row());
    pad(top, gutter() - 8, 4);
    top.setMinimumHeight(dp(60));
    add(top, button(R.drawable.ic_arrow_left, "返回", onBack), 48, 48, 0);
    space(top, 5);
    TextView t = add(top, bold(text(title, 20, INK)), 0, W, 1);
    heading(t);
    content(base);
    return top;
  }

  void seam(LinearLayout holder) {
    View seam = put(holder, new View(this));
    seam.getLayoutParams().height = Math.max(1, dp(.6f));
    seam.setBackgroundColor(LINE);
    // Hide the separator at the end of a list, so it only divides overlapping surfaces.
    ScrollView observed = scroll;
    Runnable update = () -> seam.setAlpha(observed.canScrollVertically(1) ? 1 : 0);
    observed.setOnScrollChangeListener((v, x, y, oldX, oldY) -> update.run());
    observed.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or_, ob) -> update.run());
    if (body != null)
      body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or_, ob) -> update.run());
  }

  LinearLayout footer() {
    seam(base);
    LinearLayout foot = put(base, column());
    inset(foot, gutter(), 10, gutter(), 14);
    return foot;
  }

  void closeSheet() {
    if (dialog != null) dialog.dismiss();
    dialog = null;
  }

  void sheet(String title, java.util.function.Consumer<LinearLayout> fill) {
    hideInput();
    closeSheet();
    Sheet d = new Sheet(this, title);
    dialog = d;
    fill.accept(d.content);
    d.show();
  }

  void confirm(String title, String message, String yes, Runnable action) {
    confirm(title, message, yes, false, action);
  }

  void confirm(String title, String message, String yes, boolean danger, Runnable action) {
    sheet(
        title,
        l -> {
          TextView info = put(l, text(message, 15, MUTED));
          pad(info, 2, 8);
          space(l, 12);
          LinearLayout actions = put(l, row());
          TextView cancel = add(actions, primary("取消", this::closeSheet), 0, W, 1);
          cancel.setBackground(shape(SOFT, 40, 0));
          cancel.setTextColor(INK);
          space(actions, 12);
          TextView ok =
              add(
                  actions,
                  primary(
                      yes,
                      () -> {
                        closeSheet();
                        action.run();
                      }),
                  0,
                  W,
                  1);
          if (danger) {
            ok.setBackground(shape(RED, 40, 0));
            ok.setTextColor(dark ? 0xff3e1917 : Color.WHITE);
          }
        });
  }

  void dismissSnack(boolean animate) {
    root.removeCallbacks(removeSnack);
    if (snack == null) return;
    View old = snack;
    snack = null;
    if (animate && motion())
      old.animate()
          .alpha(0)
          .translationY(dp(8))
          .setDuration(170)
          .withEndAction(() -> root.removeView(old))
          .start();
    else root.removeView(old);
  }

  void message(String message, String label, Runnable action) {
    dismissSnack(false);
    LinearLayout panel = row();
    snack = panel;
    panel.setBackground(shape(dark ? 0xffeeeeee : 0xff202020, 17, 0));
    int foreground = dark ? 0xff171717 : Color.WHITE;
    inset(panel, 17, 6, 9, 6);
    TextView txt = add(panel, text(message, 14, foreground), 0, W, 1);
    txt.setMinHeight(dp(44));
    txt.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    if (action != null) {
      TextView button =
          add(
              panel,
              action(
                  label,
                  () -> {
                    dismissSnack(false);
                    action.run();
                  }),
              W,
              W,
              0);
      button.setTextColor(foreground);
      button.setBackground(shape(dark ? 0xffdcdcdc : 0xff404040, 24, 0));
      button.setMinHeight(dp(38));
      pad(button, 15, 6);
    }
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(
            widthDp() > 640 ? dp(550) : F, W, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    p.setMargins(dp(16), 0, dp(16), dp(88));
    root.addView(panel, p);
    reveal(panel, 10);
    int timeout = action == null ? 3100 : 5700;
    if (Build.VERSION.SDK_INT >= 29)
      timeout =
          getSystemService(android.view.accessibility.AccessibilityManager.class)
              .getRecommendedTimeoutMillis(
                  timeout,
                  android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS
                      | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
    root.postDelayed(removeSnack, timeout);
  }

  void toast(String msg) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
  }

  void system(Intent i) {
    try {
      startActivity(i);
    } catch (ActivityNotFoundException | SecurityException e) {
      toast("系统没有提供此入口，请在应用信息中设置");
    }
  }

  Uri packageUri() {
    return Uri.parse("package:" + getPackageName());
  }

  void permission() {
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        && (!r.prefs.getBoolean("asked", false)
            || shouldShowRequestPermissionRationale(
                android.Manifest.permission.POST_NOTIFICATIONS))) {
      r.prefs.edit().putBoolean("asked", true).apply();
      requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 11);
    } else
      system(
          new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
              .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
  }

  void picture(LinearLayout box, String file) {
    if (file.isEmpty()) return;
    Bitmap b = BitmapFactory.decodeFile(new File(getFilesDir(), file).getPath());
    if (b == null) {
      hint(box, "图片已不可用，请重新选择");
      return;
    }
    ImageView v = put(box, new ImageView(this));
    v.setAdjustViewBounds(true);
    v.setMaxHeight(dp(240));
    v.setImageBitmap(b);
    v.setContentDescription("题目图片");
    v.setBackground(shape(PANEL, 18, 0));
    v.setClipToOutline(true);
    space(box, 12);
  }
}

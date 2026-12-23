package com.lunaxu.habbitreminder;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.io.File;

abstract class Ui extends Activity {
  static final int INK = 0xff121212,
      GRAY = 0xff747474,
      SOFT = 0xffededed,
      PAPER = 0xfffafafa,
      WHITE = Color.WHITE,
      BLUE = 0xff008bea,
      GREEN = 0xff148563,
      RED = 0xffce3939,
      LINE = 0xffe7e7e7;
  static final int F = -1, W = -2;
  Reminders r;
  Store db;
  LinearLayout base, body;
  FrameLayout root;
  ScrollView scroll;

  int dp(float d) {
    return Math.round(d * getResources().getDisplayMetrics().density);
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    r = new Reminders(this);
    db = r.db;
    root = new FrameLayout(this);
    root.setBackgroundColor(PAPER);
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setDecorFitsSystemWindows(false);
      int light =
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
              | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
      getWindow().getInsetsController().setSystemBarsAppearance(light, light);
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            Insets in =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            root.setPadding(in.left, in.top, in.right, in.bottom);
            return i;
          });
    }
    setContentView(root);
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

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  int size(int x) {
    return x < 0 ? x : dp(x);
  }

  <T extends View> T add(LinearLayout box, T v, int width, int height, float weight) {
    box.addView(v, new LinearLayout.LayoutParams(size(width), size(height), weight));
    return v;
  }

  <T extends View> T put(LinearLayout box, T v) {
    return add(box, v, F, W, 0);
  }

  void space(LinearLayout box, int size) {
    add(box, new Space(this), size, size, 0);
  }

  void flex(LinearLayout box) {
    add(box, new Space(this), 0, 0, 1);
  }

  GradientDrawable shape(int bg, int radius, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(bg);
    d.setCornerRadius(dp(radius));
    if (border != 0) d.setStroke(Math.max(1, dp(.7f)), border);
    return d;
  }

  void surface(View v, int radius) {
    v.setBackground(shape(WHITE, radius, LINE));
    v.setElevation(dp(1));
    if (Build.VERSION.SDK_INT >= 28) v.setOutlineSpotShadowColor(0x26000000);
  }

  void tap(View v, Runnable action) {
    v.setOnClickListener(x -> action.run());
    v.setForeground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x16000000), null, shape(WHITE, 24, 0)));
  }

  TextView text(String value, int size, int color) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setIncludeFontPadding(false);
    t.setLineSpacing(dp(2), 1);
    return t;
  }

  TextView center(String s, int size, int color) {
    TextView t = text(s, size, color);
    t.setGravity(Gravity.CENTER);
    return t;
  }

  TextView bold(TextView t) {
    t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return t;
  }

  TextView line(String s, int size, int color) {
    TextView t = text(s, size, color);
    t.setSingleLine();
    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    return t;
  }

  TextView section(LinearLayout box, String s) {
    space(box, 24);
    TextView t = put(box, bold(text(s, 15, GRAY)));
    space(box, 13);
    return t;
  }

  void hint(LinearLayout box, String s) {
    TextView t = put(box, text(s, 13, GRAY));
    pad(t, 3, 8);
  }

  ImageView icon(int id, int color, int padding) {
    ImageView i = new ImageView(this);
    i.setImageResource(id);
    i.setColorFilter(color);
    pad(i, padding, padding);
    return i;
  }

  ImageView button(int id, String label, Runnable onTap) {
    ImageView i = icon(id, INK, 11);
    i.setContentDescription(label);
    tap(i, onTap);
    return i;
  }

  ImageView badge(int i) {
    ImageView v = icon(Habit.ICONS[i], Habit.COLORS[i], 10);
    v.setBackground(shape(WHITE, 13, LINE));
    return v;
  }

  TextView pill(String title, boolean selected, Runnable action) {
    TextView t = center(title, 15, selected ? INK : GRAY);
    pad(t, 16, 11);
    if (selected) t.setBackground(shape(0xffe9e9e9, 30, 0));
    tap(t, action);
    return t;
  }

  TextView primary(String title, Runnable action) {
    TextView t = bold(center(title, 16, WHITE));
    t.setBackground(shape(INK, 30, 0));
    pad(t, 18, 15);
    tap(t, action);
    return t;
  }

  EditText field(String value, String hint, int max, boolean single) {
    EditText e = new EditText(this);
    e.setTextSize(16);
    e.setTextColor(INK);
    e.setHintTextColor(0xff939393);
    e.setSingleLine(single);
    e.setHint(hint);
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
    e.setText(value);
    e.setBackground(shape(WHITE, 18, LINE));
    pad(e, 15, 14);
    return e;
  }

  LinearLayout item(
      LinearLayout box, View icon, String title, String sub, View end, Runnable action) {
    LinearLayout l = put(box, row());
    l.setMinimumHeight(dp(70));
    pad(l, 0, 10);
    if (icon != null) {
      add(l, icon, 46, 46, 0);
      space(l, 14);
    }
    LinearLayout words = add(l, column(), 0, W, 1);
    put(words, line(title, 16, INK));
    if (!sub.isEmpty()) {
      space(words, 3);
      put(words, text(sub, 14, GRAY));
    }
    if (end != null) {
      space(l, 4);
      add(l, end, end instanceof Switch ? W : 44, 44, 0);
    }
    if (action != null) tap(l, action);
    return l;
  }

  LinearLayout header(String title, Runnable back, boolean menu) {
    root.removeAllViews();
    base = column();
    root.addView(base, F, F);
    FrameLayout top = add(base, new FrameLayout(this), F, 68, 0);
    TextView t = bold(center(title, 17, INK));
    t.setSingleLine();
    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    pad(t, 110, 0);
    top.addView(t, F, F);
    ImageView left =
        button(menu ? R.drawable.ic_menu : R.drawable.ic_arrow_left, menu ? "菜单" : "返回", back);
    surface(left, 32);
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL);
    p.setMarginStart(dp(20));
    top.addView(left, p);
    LinearLayout right = row();
    surface(right, 32);
    p = new FrameLayout.LayoutParams(W, dp(48), Gravity.END | Gravity.CENTER_VERTICAL);
    p.setMarginEnd(dp(20));
    top.addView(right, p);
    scroll = add(base, new ScrollView(this), F, 0, 1);
    scroll.setVerticalScrollBarEnabled(false);
    body = column();
    body.setPadding(dp(20), dp(8), dp(20), dp(24));
    scroll.addView(body, F, W);
    body.setFocusableInTouchMode(true);
    body.requestFocus();
    return right;
  }

  LinearLayout footer() {
    LinearLayout foot = put(base, row());
    pad(foot, 20, 10);
    return foot;
  }

  void toast(String msg) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
  }

  void confirm(String title, String body, String yes, Runnable action) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(body)
        .setNegativeButton("取消", null)
        .setPositiveButton(yes, (d, i) -> action.run())
        .show();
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
    v.setBackground(shape(WHITE, 18, 0));
    v.setClipToOutline(true);
    space(box, 12);
  }
}

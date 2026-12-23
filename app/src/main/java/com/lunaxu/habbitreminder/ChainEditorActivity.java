package com.lunaxu.habbitreminder;

import android.content.*;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

public final class ChainEditorActivity extends FormActivity {
  private long id;
  private Chain.Plan original;
  private int icon, minutes, window;
  private boolean camera, committed;
  private EditText goal, ritual;
  private Switch booking, ceremony;
  private LinearLayout timeBox, startBox, windowBox;
  private TextView problem;

  static Intent intent(Context context, long id, int template) {
    return new Intent(context, ChainEditorActivity.class)
        .putExtra("id", id)
        .putExtra("template", template);
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    id = getIntent().getLongExtra("id", 0);
    Chain chain = db.chains.find(id);
    if (id != 0 && (chain == null || chain.archived() || db.chains.busy(id))) {
      toast("当前无法编辑这条链");
      finish();
      return;
    }
    original = id == 0 ? Chain.example(getIntent().getIntExtra("template", -1)) : chain.plan();
    Chain.Plan draft =
        state != null && state.getSerializable("draft") instanceof Chain.Plan p ? p : original;
    icon = draft.icon();
    minutes = draft.minutes();
    camera = draft.camera();
    window = state != null ? state.getInt("window", 15) : draft.window() > 0 ? draft.window() : 15;
    handleBack(this::leave);
    LinearLayout top = header(id == 0 ? "新建链条" : "编辑链条", this::leave);
    add(top, action("玩法", () -> ChainPage.help(this)), W, W, 0);
    titleInput("链条", draft.name(), icon, i -> icon = i);
    space(body, 10);
    goal = put(body, field(draft.goal(), "想专心完成什么？（选填）", 140, false));
    goal.setContentDescription("专注目标");
    space(body, 6);
    timeBox = list(body);
    duration();
    section(body, "开始方式");
    space(body, 7);
    startBox = list(body);
    startOptions();

    section(body, "可选设置");
    ceremony =
        toggle("开始仪式", state == null ? !draft.ritual().isEmpty() : state.getBoolean("ceremony"));
    option(body, R.drawable.ic_sprout, "开始仪式", "开始前提醒自己做一个小动作", ceremony, ceremony::toggle);
    ritual =
        put(
            body,
            field(
                state == null ? draft.ritual() : state.getString("ritual", ""),
                "例如，戴上耳机",
                60,
                true));
    ritual.setContentDescription("仪式动作");
    ritual.setVisibility(ceremony.isChecked() ? View.VISIBLE : View.GONE);
    ceremony.setOnCheckedChangeListener(
        (v, on) -> {
          ritual.setVisibility(on ? View.VISIBLE : View.GONE);
          if (on) focusInput(ritual);
          else {
            hideInput();
            clearProblem();
          }
        });
    booking = toggle("预约链", draft.window() > 0);
    option(body, R.drawable.ic_alarm_clock, "预约链", "先约定开始时间，单独计算连胜", booking, booking::toggle);
    windowBox = list(body);
    booking.setOnCheckedChangeListener((v, on) -> reservation());
    reservation();

    LinearLayout bottom = footer();
    problem = put(bottom, text("", 14, RED));
    problem.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    inset(problem, 3, 0, 3, 9);
    clearProblem();
    name.addTextChangedListener(watch(this::clearProblem));
    ritual.addTextChangedListener(watch(this::clearProblem));
    put(bottom, primary(id == 0 ? "创建链条" : "保存修改", this::save));
    if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("scroll")));
  }

  private void duration() {
    timeBox.removeAllViews();
    valueRow(
        timeBox,
        R.drawable.ic_timer,
        "专注时长",
        minutes + " 分钟",
        () ->
            chooseMinutes(
                "专注时长",
                minutes,
                180,
                new int[] {15, 25, 45, 60},
                value -> {
                  minutes = value;
                  duration();
                }));
  }

  private void startOptions() {
    startBox.removeAllViews();
    LinearLayout bar = put(startBox, row());
    for (boolean photo : new boolean[] {false, true}) {
      if (photo) space(bar, 10);
      boolean chosen = photo == camera;
      TextView button =
          add(
              bar,
              chip(
                  photo ? "拍照开始" : "点击开始",
                  chosen,
                  () -> {
                    if (camera != photo) {
                      camera = photo;
                      startOptions();
                    }
                  }),
              0,
              W,
              1);
      button.setMinHeight(dp(49));
      if (!largeText() && widthDp() >= 350) {
        Drawable glyph = getDrawable(photo ? R.drawable.ic_camera : R.drawable.ic_play).mutate();
        glyph.setBounds(0, 0, dp(19), dp(19));
        glyph.setTint(chosen ? ON_ACCENT : INK);
        button.setCompoundDrawablesRelative(glyph, null, null, null);
        button.setCompoundDrawablePadding(dp(5));
        pad(button, 17, 8);
      }
    }
    hint(startBox, camera ? "快门启动计时，照片自动加上时间水印。" : "轻点一次就开始计时，完成一次接上一环。");
  }

  private void reservation() {
    windowBox.removeAllViews();
    if (booking.isChecked())
      valueRow(
          windowBox,
          R.drawable.ic_clock_3,
          "预约时限",
          window + " 分钟",
          () ->
              chooseMinutes(
                  "预约时限",
                  window,
                  60,
                  new int[] {5, 10, 15, 30},
                  value -> {
                    window = value;
                    reservation();
                  }));
  }

  private Chain.Plan plan() {
    return new Chain.Plan(
        name.getText().toString().trim(),
        icon,
        goal.getText().toString().trim(),
        minutes,
        ceremony.isChecked() ? ritual.getText().toString().trim() : "",
        booking.isChecked() ? window : 0,
        camera);
  }

  private void clearProblem() {
    problem.setVisibility(View.GONE);
  }

  private void error(String text, EditText field) {
    problem.setText(text);
    problem.setVisibility(View.VISIBLE);
    focusInput(field);
  }

  private void save() {
    if (committed) return;
    Chain.Plan plan = plan();
    if (plan.name().isEmpty()) {
      error("先给链条起个名字", name);
      return;
    }
    if (ceremony.isChecked() && plan.ritual().isEmpty()) {
      error("填一个动作，或关闭开始仪式", ritual);
      return;
    }
    long saved = db.chains.save(id, plan);
    if (saved == 0) {
      toast("链条状态已变更，请返回查看");
      return;
    }
    committed = true;
    feedback();
    hideInput();
    setResult(RESULT_OK, new Intent().putExtra("message", id == 0 ? "链条已创建" : "已保存修改"));
    finish();
  }

  private void leave() {
    if (!committed
        && (!original.equals(plan()) || ceremony.isChecked() && plan().ritual().isEmpty()))
      confirm("放弃这次修改？", "离开后不会保存修改。", "放弃修改", true, this::finish);
    else finish();
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    if (name == null) return;
    out.putSerializable("draft", plan());
    out.putString("ritual", ritual.getText().toString());
    out.putBoolean("ceremony", ceremony.isChecked());
    out.putInt("window", window);
    out.putInt("scroll", scroll.getScrollY());
  }
}

package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Chain.*;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class ChainActivity extends Ui {
  private long id, revision = -1;
  private Chain chain;
  private Session active;
  private int limit = 12;
  private boolean expired, visible;
  private TextView time;
  private ProgressMeter meter;
  private EditText next;
  private String draft = "";
  private long draftFor;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable pulse = this::tick;

  static Intent intent(Context context, long id) {
    return new Intent(context, ChainActivity.class).putExtra("id", id);
  }

  static void open(Ui ui, long id) {
    ui.startActivity(intent(ui, id));
  }

  /** Both the list shortcut and the detail screen enter through the same commitment. */
  static void begin(Ui ui, Chain chain, long bookingId) {
    begin(ui, chain, bookingId, false);
  }

  /** A shutter start opens the camera first; the timer starts only once the photo is saved. */
  static void begin(Ui ui, Chain chain, long bookingId, boolean photo) {
    if (chain.plan().ritual().isEmpty()) start(ui, chain, bookingId, photo);
    else
      ui.confirm(
          "开始仪式",
          chain.plan().ritual(),
          photo ? "去拍照" : "开始专注",
          () -> start(ui, chain, bookingId, photo));
  }

  /** Starts after the caller has already asked. The list confirmation includes the ritual. */
  static void start(Ui ui, Chain chain, long bookingId, boolean photo) {
    Session other = ui.db.chains.session();
    if (other != null && other.id() != bookingId) {
      if (other.chainId() == chain.id()) open(ui, chain.id());
      else ui.message("先处理正在进行的链条", "去查看", () -> open(ui, other.chainId()));
      return;
    }
    if (photo) {
      ui.startActivity(CaptureActivity.intent(ui, chain.id(), bookingId));
    } else if (ui.db.chains.start(chain, false, bookingId, Moment.now(ui), "")) {
      ui.feedback();
      new ChainTimer(ui.r).sync();
      if (ui instanceof ChainActivity page) page.render(false);
      else open(ui, chain.id());
    } else ui.message("状态已更新，请重新查看", null, null);
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    id = getIntent().getLongExtra("id", 0);
    handleBack(this::leave);
    if (state != null) {
      limit = state.getInt("limit", 12);
      draft = state.getString("draft", "");
      draftFor = state.getLong("draftFor");
    }
    render(false);
    if (state != null && scroll != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("y")));
  }

  private void leave() {
    if (isTaskRoot()) startActivity(new Intent(this, MainActivity.class).putExtra("chains", true));
    finish();
  }

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    id = i.getLongExtra("id", 0);
    closeSheet();
    render(false);
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putInt("limit", limit);
    out.putString("draft", next == null ? draft : next.getText().toString());
    out.putLong("draftFor", draftFor);
    if (scroll != null) out.putInt("y", scroll.getScrollY());
  }

  @Override
  protected void onResume() {
    super.onResume();
    visible = true;
    if (isFinishing()) return;
    if (db.revision != revision) render(true);
    else tick();
  }

  @Override
  protected void onPause() {
    visible = false;
    handler.removeCallbacks(pulse);
    super.onPause();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] result) {
    super.onRequestPermissionsResult(code, permissions, result);
    new ChainTimer(r).sync();
    render(true);
  }

  private void render(boolean keepPosition) {
    handler.removeCallbacks(pulse);
    int y = keepPosition && scroll != null ? scroll.getScrollY() : 0;
    if (next != null) draft = next.getText().toString();
    next = null;
    chain = db.chains.find(id);
    if (chain == null) {
      finish();
      return;
    }
    Session current = db.chains.session();
    active = current != null && current.chainId() == id ? current : null;
    revision = db.revision;
    if (active == null || draftFor != active.id()) draft = "";
    draftFor = active == null ? 0 : active.id();
    if (active != null) {
      Moment now = Moment.now(this);
      expired = active.remaining(now) == 0;
      focus(now);
      tick();
    } else details();
    if (y > 0) {
      ScrollView view = scroll;
      view.post(
          () -> {
            if (view == scroll) view.scrollTo(0, y);
          });
    }
  }

  private void tick() {
    handler.removeCallbacks(pulse);
    if (active == null || isFinishing()) return;
    if (db.revision != revision) {
      if (!active.equals(db.chains.session())) {
        render(false);
        return;
      }
      revision = db.revision;
    }
    Moment now = Moment.now(this);
    long left = active.remaining(now);
    if (expired != (left == 0)) {
      feedback();
      new ChainTimer(r).sync();
      render(false);
      return;
    }
    boolean counting = expired && keepsCounting();
    long over = counting ? active.overtime(now) : 0;
    if (counting) {
      time.setText(String.format(Locale.ROOT, "+%s", clock(over)));
      meter.show(1f);
    } else {
      time.setText(clock(left));
      int minutes = active.booking() ? chain.plan().window() : chain.plan().minutes();
      meter.show(1f - left / (minutes * 60000f));
    }
    if (visible && !active.paused() && (left > 0 || counting))
      handler.postDelayed(pulse, left > 0 ? (left - 1) % 1000 + 1 : 1000 - over % 1000);
  }

  /** By default the clock keeps counting past the planned duration until the user confirms. */
  private boolean keepsCounting() {
    return active != null
        && !active.booking()
        && !active.paused()
        && !chain.plan().stopAtEnd();
  }

  private void details() {
    Plan p = chain.plan();
    Stats stats = chain.stats();
    LinearLayout top = header(chain.archived() ? "已归档" : "链条详情", this::leave);
    if (!chain.archived())
      add(
          top,
          button(
              R.drawable.ic_square_pen,
              "编辑链条",
              () -> startActivity(ChainEditorActivity.intent(this, id, -1))),
          48,
          48,
          0);
    add(top, button(R.drawable.ic_ellipsis, "更多操作", this::actions), 48, 48, 0);
    space(body, 15);
    LinearLayout title = put(body, row());
    add(title, badge(p.icon()), 48, 48, 0);
    space(title, 13);
    LinearLayout words = add(title, column(), 0, W, 1);
    put(words, bold(text(p.name(), 21, INK)));
    if (!p.goal().isEmpty()) {
      space(words, 5);
      put(words, text(p.goal(), 14, MUTED));
    }
    space(body, 19);
    int surface = mix(PAPER, pigment(p.icon()), dark ? .16f : .105f);
    LinearLayout card = put(body, column());
    card.setBackground(shape(surface, 23, 0));
    pad(card, 18, 17);
    LinearLayout head = put(card, row());
    add(head, weight(text("主链连胜", 14, INK), 550), 0, W, 1);
    add(head, text("最佳 #" + stats.best(), 14, INK), W, W, 0);
    space(card, 4);
    TextView count = put(card, weight(text("#" + stats.streak(), 41, INK), 650));
    count.setContentDescription("主链连胜 " + stats.streak());
    space(card, 8);
    LinkStrip strip = add(card, new LinkStrip(this, chain, surface), F, 36, 0);
    if (celebrate) {
      strip.celebrate();
      celebrate = false;
    }
    if (!chain.next().isEmpty()) {
      space(body, 15);
      option(body, R.drawable.ic_notebook_pen, "下一步", chain.next(), null, null);
    }
    space(body, 18);
    if (chain.archived()) put(body, primary("恢复链条", () -> archive(false)));
    else {
      put(body, primary("开始专注  ·  " + p.minutes() + " 分钟", () -> begin(this, chain, 0)));
      space(body, 3);
      put(body, action("拍照开始", () -> begin(this, chain, 0, true)));
      if (p.window() > 0) {
        space(body, 2);
        put(body, action("预约  ·  " + p.window() + " 分钟内开始", this::reserve));
      }
    }
    space(body, 20);
    LinearLayout totals = put(body, row());
    metric(totals, stats.links() + "", "完成");
    metric(totals, stats.breaks() + "", "断链");
    metric(totals, stats.minutes() + "", "专注分钟");
    space(body, 15);
    if (p.window() > 0 || stats.kept() + stats.missed() > 0)
      valueRow(
          body,
          R.drawable.ic_alarm_clock,
          "预约链 #" + stats.reserved(),
          "如约 " + stats.kept() + " 次 · 断链 " + stats.missed() + " 次",
          this::bookingRules);
    int rules = db.chains.rules(id, false).size();
    valueRow(
        body,
        R.drawable.ic_shield_check,
        "主链判例",
        rules == 0 ? "暂无判例" : rules + " 条",
        () -> rules(false));
    section(body, "链条记录");
    List<Event> events = db.chains.history(id, null, limit + 1);
    if (events.isEmpty()) hint(body, "接上第一环后，会在这里留下记录。");
    else
      ChainHistory.list(
          this,
          events,
          limit,
          () -> {
            limit += 24;
            render(true);
          });
  }

  private void metric(LinearLayout parent, String value, String label) {
    LinearLayout col = add(parent, column(), 0, W, 1);
    TextView v = put(col, weight(center(value, 25, INK), 550));
    v.setMinHeight(dp(36));
    v.setMaxLines(1);
    v.setAutoSizeTextTypeUniformWithConfiguration(
        12, 25, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    space(col, 4);
    put(col, center(label, 13, MUTED));
  }

  private void reserve() {
    Session other = db.chains.session();
    if (other != null) {
      message("先处理正在进行的链条", "去查看", () -> open(this, other.chainId()));
      return;
    }
    changed(db.chains.start(chain, true, 0, Moment.now(this), ""));
  }

  private void actions() {
    sheet(
        chain.plan().name(),
        box -> {
          option(box, R.drawable.ic_circle_help, "链条玩法", "", chevron(), () -> ChainPage.help(this));
          option(
              box,
              R.drawable.ic_archive,
              chain.archived() ? "恢复链条" : "归档链条",
              "保留连胜、判例和全部记录",
              null,
              () -> {
                closeSheet();
                archive(!chain.archived());
              });
          if (chain.archived())
            option(
                box,
                R.drawable.ic_trash_2,
                "删除链条",
                "",
                null,
                () ->
                    confirm(
                        "删除这条链？",
                        "该链条、判例、所有记录与本地打卡照片都将永久删除。",
                        "删除",
                        true,
                        () -> {
                          List<String> photos = new ArrayList<>();
                          if (db.chains.deleteArchived(id, photos)) {
                            for (String file : photos) ChainPhoto.delete(this, file);
                            finish();
                          } else render(false);
                        }));
        });
  }

  private void archive(boolean archived) {
    if (!db.chains.archive(id, archived)) {
      render(false);
      return;
    }
    toast(archived ? "已归档，记录已保留" : "链条已恢复");
    if (archived) finish();
    else render(false);
  }

  private void bookingRules() {
    rules(true);
  }

  private void rules(boolean booking) {
    sheet(
        booking ? "预约链判例" : "主链判例",
        box -> {
          hint(
              box,
              booking ? "未能按约开始时，可选择断开预约链，或允许同类情况。主链不受影响。" : "专注中遇到干扰时，可以立下判例。下次再遇到同类情况，就可以据此暂停。");
          List<String> rules = db.chains.rules(id, booking);
          for (String reason : rules) option(box, R.drawable.ic_check, reason, "", null, null);
          if (rules.isEmpty()) hint(box, "还没有判例");
          else hint(box, "判例一经允许，对这条链永久生效。");
        });
  }

  private void focus(Moment now) {
    Plan p = chain.plan();
    boolean booking = active.booking();
    int number = (booking ? chain.stats().reserved() : chain.stats().streak()) + 1;
    header(active.status(now, chain.plan().stopAtEnd()), this::leave);
    int height = getResources().getConfiguration().screenHeightDp;
    boolean compact = height < 720 || largeText();
    space(body, compact ? 6 : 20);
    LinearLayout heading = put(body, column());
    heading.setGravity(Gravity.CENTER_HORIZONTAL);
    add(heading, badge(p.icon()), 46, 46, 0);
    space(body, 12);
    put(body, bold(center(p.name(), 22, INK)));
    space(body, 6);
    String goal = !chain.next().isEmpty() ? "下一步  " + chain.next() : p.goal();
    if (!goal.isEmpty()) {
      put(body, center(goal, 15, MUTED));
      space(body, 6);
    }
    int size = Math.min(widthDp() - 2 * gutter(), compact ? 176 : 226);
    LinearLayout center = put(body, column());
    center.setGravity(Gravity.CENTER_HORIZONTAL);
    space(center, compact ? 8 : 22);
    FrameLayout dial = add(center, new FrameLayout(this), size, size, 0);
    meter = new ProgressMeter(this);
    dial.addView(meter, F, F);
    LinearLayout labels = column();
    dial.addView(labels, new FrameLayout.LayoutParams(dp(size - 34), W, Gravity.CENTER));
    time = put(labels, weight(center("", 42, INK), 650));
    time.setMinHeight(dp(compact ? 45 : 60));
    time.setMaxLines(1);
    time.setAutoSizeTextTypeUniformWithConfiguration(
        19, 42, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    time.setFontFeatureSettings("tnum");
    space(labels, 3);
    TextView ring = put(labels, center((booking ? "预约链" : "主链") + "  #" + number, 14, MUTED));
    ring.setMaxLines(1);
    ring.setMinHeight(dp(23));
    ring.setAutoSizeTextTypeUniformWithConfiguration(
        10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    space(center, 14);
    String end = ChainHistory.stamp(now.wall() + active.remaining(now), "HH:mm");
    if (active.paused()) {
      put(
          body,
          bold(
              center(
                  "已暂停  ·  "
                      + active.exceptions().substring(active.exceptions().lastIndexOf('\n') + 1),
                  16,
                  INK)));
      space(body, 6);
      put(body, center("暂停时间不计入专注", 14, MUTED));
    } else if (expired) {
      if (booking) put(body, center("错过了预约，只需处理预约链。", 15, MUTED));
      else {
        if (keepsCounting()) {
          put(body, center("已到专注时长，计时仍在继续", 14, MUTED));
          space(body, 12);
        }
        put(body, bold(center("这段时间，专心完成了吗？", 17, INK)));
        space(body, 14);
        next = put(body, field(draft, "留给下一环的一句话（选填）", 120, false));
        next.setContentDescription("下一步");
      }
    } else {
      put(body, center(booking ? "请在 " + end + " 前开始专注" : "预计 " + end + " 完成", 15, MUTED));
      if (!r.nm.areNotificationsEnabled()) {
        space(body, 6);
        put(body, action("开启通知，接收到点提醒", this::permission));
      } else {
        space(body, 5);
        put(
            body,
            center(
                booking || chain.plan().stopAtEnd()
                    ? "离开页面后计时继续"
                    : "到点后继续计时，离开页面也会继续",
                13,
                MUTED));
      }
    }
    if (!active.photo().isEmpty()) photoRow(active.photo());
    LinearLayout foot = footer();
    if (booking && !expired) {
      put(
          foot,
          primary("开始专注  ·  " + p.minutes() + " 分钟", () -> begin(this, chain, active.id())));
      put(foot, action("拍照开始", () -> begin(this, chain, active.id(), true)));
    } else if (active.paused()) {
      put(foot, primary("继续专注", () -> changed(db.chains.resume(active, Moment.now(this)))));
    } else if (expired && !booking) {
      put(foot, primary("确认完成  ·  接上 #" + number, this::complete));
    }
    if (active.paused()) put(foot, action("断开主链", () -> broken(active, "")));
    else {
      String text = booking ? expired ? "处理超时预约" : "无法按约开始" : "遇到干扰";
      if (booking && expired) put(foot, primary(text, this::interruption));
      else if (!booking && !expired) put(foot, chip(text, false, this::interruption));
      else put(foot, action(text, this::interruption));
    }
  }

  private void photoRow(String file) {
    space(body, 20);
    LinearLayout panel = put(body, row());
    surface(panel, 18);
    pad(panel, 10, 10);
    ImageView thumb = add(panel, new ImageView(this), 56, 60, 0);
    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
    thumb.setBackground(shape(WASH, 11, 0));
    thumb.setClipToOutline(true);
    ChainPhoto.load(thumb, file, dp(84));
    space(panel, 12);
    LinearLayout info = add(panel, column(), 0, W, 1);
    put(info, bold(text("打卡照片", 15, INK)));
    space(info, 4);
    put(info, text(ChainHistory.stamp(active.started(), "HH:mm:ss") + "  拍摄", 13, MUTED));
    add(
        panel,
        button(R.drawable.ic_share, "分享打卡照片", () -> ChainPhoto.share(this, file)),
        48,
        48,
        0);
    tap(panel, () -> PhotoActivity.open(this, file));
  }

  private boolean celebrate;

  private void complete() {
    if (active == null || next == null) return;
    int n = chain.stats().streak() + 1;
    Moment now = Moment.now(this);
    int minutes = ChainStore.focusedMinutes(chain, active, now);
    boolean ok = db.chains.finish(active, true, now, next.getText().toString());
    celebrate = ok;
    changed(ok);
    if (ok) message("已接上第 " + n + " 环  ·  " + Chain.duration(minutes), null, null);
  }

  private void changed(boolean ok) {
    closeSheet();
    hideInput();
    if (ok) feedback();
    new ChainTimer(r).sync();
    render(false);
    if (!ok) message("状态已更新，请重新查看", null, null);
  }

  private void interruption() {
    Session s = active;
    boolean booking = s.booking();
    String track = booking ? "预约链" : "主链";
    sheet(
        booking ? "这次没能按约开始" : "遇到了什么？",
        box -> {
          List<String> rules = db.chains.rules(id, booking);
          if (!rules.isEmpty()) {
            hint(box, booking ? "使用已有判例，保留预约连胜，不新增一环。" : "同样的情况，沿用已有判例。");
            for (String rule : rules)
              option(
                  box,
                  R.drawable.ic_shield_check,
                  rule,
                  "",
                  chevron(),
                  () -> changed(db.chains.allow(s, rule, Moment.now(this))));
          }
          space(box, 8);
          EditText reason = put(box, field("", "新情况，例如接到紧急电话", 60, true));
          reason.setContentDescription("新情况");
          hint(
              box,
              "立为判例后，这条"
                  + track
                  + "今后会一直允许同类情况。"
                  + (booking ? "本次预约不计入连胜。" : expired ? "" : "暂停期间不计时。"));
          space(box, 8);
          String action = booking || expired ? "立为判例" : "立为判例并暂停";
          put(
              box,
              primary(
                  action,
                  () -> {
                    String text = reason.getText().toString().trim();
                    if (text.isEmpty()) {
                      reason.setError("请写下要允许的情况");
                      reason.requestFocus();
                      return;
                    }
                    confirm(
                        "允许「" + text + "」？",
                        "这条判例将永久适用于当前" + track + "。",
                        "永久允许",
                        () -> changed(db.chains.allow(s, text, Moment.now(this))));
                  }));
          space(box, 6);
          TextView stop =
              put(box, action("断开" + track, () -> broken(s, reason.getText().toString())));
          stop.setTextColor(RED);
        });
  }

  private void broken(Session s, String reason) {
    String track = s.booking() ? "预约链" : "主链";
    int count = s.booking() ? chain.stats().reserved() : chain.stats().streak();
    confirm(
        "断开" + track + "？",
        "当前"
            + track
            + " #"
            + count
            + " 将归零，下一次从 #1 开始。"
            + (s.booking() ? "主链不受影响。" : "历史记录和最佳连胜会保留。"),
        "确认断链",
        true,
        () -> {
          boolean ok = db.chains.finish(s, false, Moment.now(this), reason);
          changed(ok);
          if (ok) message(track + "已断开", null, null);
        });
  }
}

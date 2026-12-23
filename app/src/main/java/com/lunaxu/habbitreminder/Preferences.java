package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Ui.*;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

final class Preferences {
  private final MainActivity m;

  Preferences(MainActivity m) {
    this.m = m;
  }

  void draw() {
    Reminders r = m.r;
    int delay = r.prefs.getInt("delay", 5);
    LinearLayout controls = m.list(m.body);
    m.valueRow(controls, R.drawable.ic_timer, "稍后提醒", delay + " 分钟", () -> delay(delay));

    Switch quiet = m.toggle("安静时段", r.prefs.getBoolean("quiet", false));
    m.option(controls, R.drawable.ic_moon, "安静时段", "仅静默通知，不响铃、不弹窗", quiet, quiet::toggle);
    quiet.setOnCheckedChangeListener(
        (v, on) -> {
          r.prefs.edit().putBoolean("quiet", on).apply();
          r.restore(false);
          m.refresh(false);
        });
    if (quiet.isChecked()) {

      time(controls, "start", "开始时间", 1320);

      time(controls, "end", "结束时间", 420);
      if (r.prefs.getInt("start", 1320) == r.prefs.getInt("end", 420))
        m.hint(m.body, "开始和结束时间相同，全天静默。");
    }
    heading("系统权限");
    LinearLayout permissions = m.list(m.body);
    m.option(
        permissions,
        R.drawable.ic_bell,
        "通知与声音",
        r.nm.areNotificationsEnabled() ? "已允许，可调整铃声和振动" : "未开启，点此允许接收提醒",
        m.chevron(),
        m::permission);
    if (Build.VERSION.SDK_INT >= 31) {

      m.option(
          permissions,
          R.drawable.ic_alarm_clock,
          "精确提醒",
          r.exact() ? "已允许按时提醒" : "未开启，省电时可能延迟",
          m.chevron(),
          () -> m.system(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, m.packageUri())));
    }
    if (Build.VERSION.SDK_INT >= 34) {

      m.option(
          permissions,
          R.drawable.ic_lock,
          "全屏闹钟",
          r.fullscreen() ? "已允许，仅用于闹钟模式" : "未允许，将改用通知",
          m.chevron(),
          () ->
              m.system(
                  new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, m.packageUri())));
    }

    boolean unrestricted =
        m.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(m.getPackageName());
    m.option(
        permissions,
        R.drawable.ic_shield_check,
        "后台运行",
        unrestricted ? "系统已允许后台运行" : "提醒延迟时，检查电池和自启动设置",
        m.chevron(),
        () -> m.system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, m.packageUri())));
    m.option(permissions, R.drawable.ic_bell_ring, "发送测试通知", "立即检查提醒效果", null, this::test);
    heading("关于");
    LinearLayout about = m.list(m.body);
    m.option(
        about,
        R.drawable.ic_circle_help,
        "提醒是如何升级的",
        "",
        m.chevron(),
        () ->
            m.sheet(
                "提醒是如何升级的",
                box -> {
                  m.option(box, R.drawable.ic_bell, "到达提醒时间", "先发一条日常通知。划走通知不会完成打卡。", null, null);
                  m.option(
                      box,
                      R.drawable.ic_vibrate,
                      "没有回应时",
                      "按你选的间隔加强振动，最多追加 3 次。完成或跳过就会停止。",
                      null,
                      null);
                  m.option(
                      box,
                      R.drawable.ic_alarm_clock,
                      "可选的闹钟模式",
                      "最后一次提醒会尝试响铃和锁屏显示。安静时段只发静默通知。",
                      null,
                      null);
                  m.hint(box, "系统勿扰、通知渠道和电池设置会影响实际效果。强行停止应用后，需要重新打开。");
                }));

    m.option(
        about,
        R.drawable.ic_leaf,
        "数据与隐私",
        "",
        m.chevron(),
        () ->
            m.sheet(
                "数据与隐私",
                box -> {
                  m.hint(box, "习惯、题图、日记和链条都保存在手机上。KeepIt 不申请联网权限。");
                  m.hint(box, "拍照开始只保存带时间水印的照片，不获取位置。仅在你主动分享时将照片交给所选应用。");
                  m.hint(box, "语音搜索由设备的语音服务提供，可能需要联网。手写只检查笔画，不存储笔迹。");
                  m.hint(box, "删除习惯会保留历史记录。清除应用数据或卸载后，所有本地记录将被删除。");
                }));
    m.space(m.body, 18);
    m.put(
        m.body,
        m.center(m.getString(R.string.app_name) + "  ·  " + BuildConfig.VERSION_NAME, 12, m.MUTED));
  }

  private void heading(String text) {
    m.space(m.body, 25);
    TextView title = m.put(m.body, m.weight(m.text(text, 14, m.MUTED), 550));
    m.pad(title, 2, 5);
    m.heading(title);
    m.space(m.body, 4);
  }

  private void time(LinearLayout box, String key, String title, int fallback) {
    SharedPreferences prefs = m.r.prefs;
    int t = prefs.getInt(key, fallback);
    String next = "end".equals(key) && t < prefs.getInt("start", 1320) ? "次日 " : "";
    m.valueRow(
        box,
        R.drawable.ic_clock_3,
        title,
        next + Habit.clock(t),
        () ->
            new TimePickerDialog(
                    m,
                    (v, h, min) -> {
                      prefs.edit().putInt(key, h * 60 + min).apply();
                      m.r.restore(false);
                      m.refresh(false);
                    },
                    t / 60,
                    t % 60,
                    true)
                .show());
  }

  private void delay(int current) {
    m.sheet(
        "稍后提醒",
        box -> {
          m.hint(box, "每次打卡最多可以延后 3 次。");
          for (int n : new int[] {5, 10, 15, 30}) {
            m.option(
                    box,
                    0,
                    n + " 分钟",
                    "",
                    n == current ? m.icon(R.drawable.ic_check, m.ACCENT, 0) : null,
                    () -> {
                      m.closeSheet();
                      m.r.prefs.edit().putInt("delay", n).apply();
                      m.refresh(false);
                    })
                .setSelected(n == current);
          }
        });
  }

  private void test() {
    if (!m.r.nm.areNotificationsEnabled()) {
      m.permission();
      return;
    }
    if (m.r.nm.getNotificationChannel(Reminders.STRONG).getImportance()
        == NotificationManager.IMPORTANCE_NONE) {
      m.message("加强提醒已关闭", "去开启", m::permission);
      return;
    }
    m.r.test();
    m.message("已发送一条加强提醒，请查看通知栏", null, null);
  }
}

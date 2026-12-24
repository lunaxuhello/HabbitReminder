package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.Ui.*;

import android.view.*;
import android.widget.*;
import androidx.core.view.ViewCompat;
import java.util.*;

final class ChainPage {
  private final MainActivity m;

  ChainPage(MainActivity m) {
    this.m = m;
  }

  void draw() {
    List<Chain> all = m.db.chains.all();
    if (!m.searching && all.isEmpty()) {
      firstUse();
      return;
    }
    if (!m.searching) {
      m.filters(
          m.body,
          new String[] {"进行中", "已归档"},
          m.archived ? 1 : 0,
          index -> {
            if (m.archived == (index == 1)) return;
            m.archived = index == 1;
            m.refresh(true);
            m.reveal(m.body, 4);
          });
      m.space(m.body, 17);
    }
    List<Chain> visible = new ArrayList<>();
    int longest = 0, minutes = 0;
    for (Chain chain : all) {
      Chain.Plan p = chain.plan();
      if (m.searching
          ? !m.matches(p.name() + " " + p.goal() + " " + p.ritual() + " " + chain.next())
          : chain.archived() != m.archived) continue;
      visible.add(chain);
      longest = Math.max(longest, chain.stats().best());
      minutes += chain.stats().minutes();
    }
    if (visible.isEmpty()) {
      if (m.searching)
        m.empty(
            R.drawable.empty_cat, "没找到相关链条", "试试链条名或专注目标。", "退出搜索", () -> m.toggleSearch(false));
      else if (m.archived)
        m.empty(
            R.drawable.empty_cat,
            "还没有归档的链条",
            "归档不会清空连胜和记录。",
            "查看进行中",
            () -> {
              m.archived = false;
              m.refresh(true);
            });
      else firstUse();
      return;
    }
    if (!m.searching) {
      SummaryCards.draw(
          m,
          new String[] {"链条数", "最长连胜", "专注分钟"},
          new int[] {visible.size(), longest, minutes},
          -1,
          null);
      m.space(m.body, 15);
    }
    Chain.Session active = m.db.chains.session();
    for (Chain chain : visible) item(chain, active != null && active.chainId() == chain.id());
  }

  private void item(Chain c, boolean active) {
    Chain.Plan p = c.plan();
    LinearLayout row = m.put(m.body, m.row());
    m.inset(row, 1, 15, 0, 15);
    m.add(row, m.badge(p.icon()), 44, 44, 0);
    m.space(row, 12);
    LinearLayout words = m.add(row, m.column(), 0, W, 1);
    m.put(words, m.bold(m.line(p.name(), 17, m.INK)));
    m.space(words, 4);
    String sub = (c.archived() ? "已归档  ·  " : "") + p.minutes() + " 分钟  ·  最佳 #" + c.stats().best();
    m.put(words, m.text(sub, 13, m.MUTED));
    m.space(words, 6);
    LinearLayout links = m.put(words, m.row());
    TextView count =
        m.add(links, m.bold(m.text("#" + c.stats().streak(), 15, m.pigment(p.icon()))), W, W, 0);
    count.setContentDescription("主链连胜 " + c.stats().streak());
    m.space(links, 9);
    m.add(links, new LinkStrip(m, c, m.PAPER), 0, 24, 1);
    if (!c.next().isEmpty()) {
      m.space(words, 5);
      m.put(words, m.line("下一步  " + c.next(), 13, m.MUTED));
    }
    m.space(row, 12);
    if (c.archived()) m.add(row, m.chevron(), 22, 22, 0);
    else {
      int icon = active ? R.drawable.ic_timer : R.drawable.ic_play;
      String label = active ? "返回计时" : "开始专注";
      ImageView start =
          m.add(
              row,
              m.button(
                  icon,
                  label + " " + p.name(),
                  () -> {
                    if (active) ChainActivity.open(m, c.id());
                    else askStart(c);
                  }),
              48,
              48,
              0);
      m.pad(start, 13, 13);
      start.setBackground(m.shape(active ? m.WASH : m.ACCENT, 25, 0));
      start.setColorFilter(active ? m.INK : m.ON_ACCENT);
      if (!active) {
        // The list always starts by a tap. Holding the play button is the shutter shortcut.
        start.setOnLongClickListener(
            v -> {
              ChainActivity.begin(m, c, 0, true);
              return true;
            });
        ViewCompat.addAccessibilityAction(
            start,
            "拍照开始",
            (view, command) -> {
              ChainActivity.begin(m, c, 0, true);
              return true;
            });
      }
    }
    m.tap(row, () -> ChainActivity.open(m, c.id()));
  }

  /** The list play button asks before committing; the ritual, if set, is part of that prompt. */
  private void askStart(Chain c) {
    if (m.db.chains.session() != null) {
      ChainActivity.begin(m, c, 0);
      return;
    }
    Chain.Plan p = c.plan();
    String message = p.name() + "  ·  " + p.minutes() + " 分钟";
    if (!p.ritual().isEmpty()) message += "\n开始仪式：" + p.ritual();
    m.confirm("开始专注？", message, "开始专注", () -> ChainActivity.start(m, c, 0, false));
  }

  private void firstUse() {
    m.space(m.body, 14);
    LinearLayout intro = m.put(m.body, m.column());
    intro.setGravity(Gravity.CENTER_HORIZONTAL);
    m.space(intro, 14);
    ImageView cat = m.add(intro, new ImageView(m), 155, 110, 0);
    cat.setImageResource(R.drawable.empty_cat);
    cat.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    m.space(intro, 13);
    m.put(intro, m.bold(m.center("从第一环开始", 20, m.INK)));
    m.space(intro, 9);
    m.put(intro, m.center("每完成一次专注，就接上一环。\n隔天也能继续。", 14, m.MUTED));
    m.space(intro, 19);
    TextView create = m.add(intro, m.primary("新建链条", () -> m.newChain(-1)), W, W, 0);
    create.setMinHeight(m.dp(48));
    m.pad(create, 24, 12);
    m.section(m.body, "试试这些链条");
    for (int i = 0; i < 3; i++) {
      int index = i;
      Chain.Plan p = Chain.example(i);
      LinearLayout row = m.put(m.body, m.row());
      m.pad(row, 1, 12);
      m.add(row, m.badge(p.icon()), 44, 44, 0);
      m.space(row, 12);
      LinearLayout words = m.add(row, m.column(), 0, W, 1);
      m.put(words, m.weight(m.text(p.name(), 16, m.INK), 550));
      m.space(words, 4);
      m.put(words, m.text(p.minutes() + " 分钟", 13, m.MUTED));
      m.add(row, m.icon(R.drawable.ic_plus, m.ACCENT, 6), 32, 32, 0);
      m.tap(row, () -> m.newChain(index));
    }
  }

  static void help(Ui ui) {
    ui.sheet(
        "链条怎么玩",
        box -> {
          ui.option(box, R.drawable.ic_link, "一次专注，一环", "选一件事和一段时间。完成后确认接环，隔多久再开始都可以。默认到点后继续计时，可在编辑时打开「时间截止即停」。", null, null);
          ui.option(
              box,
              R.drawable.ic_camera,
              "快门也能开始计时",
              "点播放键会先确认再开始；进入链条后点「拍照开始」，或在列表长按播放键，按下快门就开始专注。带时间水印的照片可以直接分享。",
              null,
              null);
          ui.option(
              box,
              R.drawable.ic_shield_check,
              "遇到干扰，做个决定",
              "断链后从 #1 重新开始。也可以立一条判例，今后这条链都允许同类情况，暂停的时间不计入专注。",
              null,
              null);
          ui.option(
              box,
              R.drawable.ic_alarm_clock,
              "预约是可选的",
              "约好在几分钟内开始，按约开始就接上预约链。超时只处理预约链，主链不受影响。",
              null,
              null);
          ui.space(box, 12);
          ui.put(box, ui.primary("知道了", ui::closeSheet));
        });
  }
}

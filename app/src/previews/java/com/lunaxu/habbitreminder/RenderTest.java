package com.lunaxu.habbitreminder;

import android.app.Dialog;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
public class RenderTest {
  Typeface regular, bold;
  String key = "";
  File output;

  @Before
  public void init() {
    TestData.reset(RuntimeEnvironment.getApplication());
    output = new File(System.getProperty("previewDir"));
    Assert.assertTrue(output.isDirectory() || output.mkdirs());
    File fonts = new File(System.getProperty("previewFonts"));
    regular = Typeface.createFromFile(new File(fonts, "NotoSansCJK-Regular.ttc"));
    bold = Typeface.createFromFile(new File(fonts, "NotoSansCJK-Bold.ttc"));
  }

  void font(View v) {
    if (v instanceof TextView t)
      t.setTypeface(t.getTypeface() != null && t.getTypeface().getWeight() >= 600 ? bold : regular);
    if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) font(g.getChildAt(i));
  }

  void save(Ui a, String file) throws Exception {
    save(a, file, a.root);
  }

  void save(Ui a, String file, View view) throws Exception {
    font(view);
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    int width = a.getResources().getDisplayMetrics().widthPixels;
    int height = a.getResources().getDisplayMetrics().heightPixels - a.dp(54);
    view.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(
            height, view == a.root ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST));
    height = view.getMeasuredHeight();
    view.layout(0, 0, width, height);
    Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    view.draw(new Canvas(b));
    try (FileOutputStream out = new FileOutputStream(new File(output, key + file + ".png"))) {
      b.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
    b.recycle();
  }

  boolean select(View v, String label) {
    if (v instanceof TextView t && label.equals(t.getText().toString())) {
      while (!v.isClickable() && v.getParent() instanceof View p) v = p;
      return v.performClick();
    }
    if (v instanceof ViewGroup g)
      for (int i = 0; i < g.getChildCount(); i++) if (select(g.getChildAt(i), label)) return true;
    return false;
  }

  void dialog(EditorActivity e, String label, String file) throws Exception {
    Assert.assertTrue(select(e.root, label));
    Dialog d = ShadowDialog.getLatestDialog();
    save(e, file, ((ViewGroup) d.findViewById(android.R.id.content)).getChildAt(0));
    d.dismiss();
  }

  MainActivity main(int tab) {
    Bundle state = new Bundle();
    state.putInt("tab", tab);
    state.putLong("day", LocalDate.now().toEpochDay());
    return Robolectric.buildActivity(MainActivity.class).setup(state).get();
  }

  void populate(MainActivity a) {
    int[] counts = {2, 3, 2, 4, 0, 3};
    LocalDate today = LocalDate.now();
    for (int i = 0; i < 6; i++) {
      Habit h = Habit.template(i);
      a.r.reset(h);
      for (int j = 0; j < 6; j++)
        if (i < counts[j])
          a.db.log(h, Habit.key(today.minusDays(6 - j), h.times.first()), Store.DONE, "");
      if (i == 0 || i == 2 || i == 4)
        a.r.finish(h.id, Habit.key(today, h.times.first()), Store.DONE, "");
    }
  }

  private void chainScreens() throws Exception {
    MainActivity a = main(1);
    save(a, "chain-empty");
    ChainStore store = a.db.chains;
    long writing = store.save(0, Chain.example(2));
    long reading = store.save(0, new Chain.Plan("图书馆自习", 1, "读完这一章，整理笔记。", 25, "", 0, false));
    long work = store.save(0, Chain.example(0));
    long[] ids = {writing, work, reading};
    long at = System.currentTimeMillis() - 6 * 86400000L;
    for (int i = 0; i < 6; i++) {
      for (long id : ids) {
        if (id == writing && i % 2 == 0) continue;
        Chain chain = store.find(id);
        Assert.assertTrue(store.start(chain, false, 0, new Chain.Moment(at, 0, 1), ""));
        long duration = chain.plan().minutes() * 60000L;
        at += duration;
        Assert.assertTrue(
            store.finish(
                store.session(),
                true,
                new Chain.Moment(at, duration, 1),
                id == reading && i == 5 ? "从第 37 页继续" : ""));
      }
      at += 80000000L;
    }
    store.save(reading, new Chain.Plan("图书馆自习", 1, "读完这一章，整理笔记。", 25, "", 0, true));
    save(main(1), "chains");
    save(
        Robolectric.buildActivity(
                ChainEditorActivity.class, ChainEditorActivity.intent(a, reading, -1))
            .setup()
            .get(),
        "chain-editor");
    save(
        Robolectric.buildActivity(ChainActivity.class, ChainActivity.intent(a, reading))
            .setup()
            .get(),
        "chain-detail");
    MainActivity review = main(2);
    review.review.chains = true;
    review.render();
    save(review, "chain-review");
    Chain.Moment now = Chain.Moment.now(a);
    Assert.assertTrue(
        store.start(store.find(work), false, 0, new Chain.Moment(now.wall() - 906000, 0, -1), ""));
    ChainActivity focus =
        Robolectric.buildActivity(ChainActivity.class, ChainActivity.intent(a, work)).setup().get();
    save(focus, "focus");
    save(main(0), "timer-bar");
    Assert.assertTrue(select(focus.root, "遇到干扰"));
    Dialog d = ShadowDialog.getLatestDialog();
    save(focus, "interruption", ((ViewGroup) d.findViewById(android.R.id.content)).getChildAt(0));
    d.dismiss();
    Assert.assertTrue(store.finish(store.session(), false, now, ""));
  }

  @Test
  public void chains() throws Exception {
    chainScreens();
  }

  @Test
  @Config(qualifiers = "zh-rCN-w390dp-h844dp-night-xhdpi")
  public void darkChains() throws Exception {
    key = "dark-";
    chainScreens();
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
  public void largeChains() throws Exception {
    RuntimeEnvironment.setFontScale(1.5f);
    key = "large-";
    try {
      chainScreens();
    } finally {
      RuntimeEnvironment.setFontScale(1f);
    }
  }

  @Test
  public void draw() throws Exception {
    MainActivity a = main(0);
    save(a, "home");
    populate(a);
    save(main(0), "today");
    MainActivity empty = main(0);
    empty.filterToday(3);
    save(empty, "empty");
    MainActivity library = main(0);
    library.manageHabits();
    save(library, "library");
    save(main(2), "review");
    save(main(3), "settings");
    EditorActivity e = Robolectric.buildActivity(EditorActivity.class).setup().get();
    save(e, "editor");
    MainActivity none = main(0);
    for (Habit h : none.habits) {
      h.enabled = false;
      none.db.save(h);
    }
    save(main(0), "rest");
    for (Habit h : none.habits) {
      h.enabled = true;
      none.db.save(h);
      for (int t : h.times) none.r.finish(h.id, Habit.key(none.today, t), Store.DONE, "");
    }
    save(main(0), "complete");
    e =
        Robolectric.buildActivity(
                EditorActivity.class, new Intent(a, EditorActivity.class).putExtra("template", 3))
            .setup()
            .get();
    save(e, "editChoice");
    dialog(e, "打卡方式", "methods");
    dialog(e, "重复", "week");
    dialog(e, "未打卡时", "levels");
    for (int i : new int[] {0, 1, 3, 4, 5, 6, 7}) {
      Habit h = Habit.template(i);
      a.r.reset(h);
      CheckInActivity c =
          Robolectric.buildActivity(
                  CheckInActivity.class,
                  CheckInActivity.intent(a, h, Habit.key(a.today, h.times.first())))
              .setup()
              .get();
      save(c, "mode" + h.mode);
    }
  }

  @Test
  @Config(qualifiers = "zh-rCN-w390dp-h844dp-night-xhdpi")
  public void dark() throws Exception {
    key = "dark-";
    MainActivity a = main(0);
    save(a, "home");
    populate(a);
    save(main(0), "today");
    MainActivity empty = main(0);
    empty.filterToday(3);
    save(empty, "empty");
    MainActivity library = main(0);
    library.manageHabits();
    save(library, "library");
    save(main(2), "review");
    save(main(3), "settings");
    save(Robolectric.buildActivity(EditorActivity.class).setup().get(), "editor");
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
  public void small() throws Exception {
    key = "small-";
    MainActivity a = main(0);
    save(a, "home");
    populate(a);
    save(main(0), "today");
    save(Robolectric.buildActivity(EditorActivity.class).setup().get(), "editor");
    RuntimeEnvironment.setFontScale(1.5f);
    key = "large-";
    save(main(0), "today");
    MainActivity empty = main(0);
    empty.filterToday(3);
    save(empty, "empty");
    MainActivity library = main(0);
    library.manageHabits();
    save(library, "library");
    save(main(2), "review");
    save(main(3), "settings");
    save(Robolectric.buildActivity(EditorActivity.class).setup().get(), "editor");
    MainActivity holiday = main(0);
    holiday.selected = holiday.today.plusDays(22);
    holiday.render();
    save(holiday, "future");
    RuntimeEnvironment.setFontScale(1f);
  }
}

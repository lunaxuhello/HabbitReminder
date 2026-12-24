package com.lunaxu.habbitreminder;

import static com.lunaxu.habbitreminder.InteractionTest.*;
import static org.junit.Assert.*;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
public class ChainInteractionTest {
  private Application app;
  private Reminders r;
  private ChainStore store;

  @Before
  public void setup() {
    app = RuntimeEnvironment.getApplication();
    r = TestData.reset(app);
    store = r.db.chains;
  }

  private MainActivity home() {
    return Robolectric.buildActivity(MainActivity.class).setup().get();
  }

  private ChainActivity page(long id) {
    return Robolectric.buildActivity(ChainActivity.class, ChainActivity.intent(app, id))
        .setup()
        .get();
  }

  @Test
  public void editorHasNoStartMethodAndEveryChainOffersTapAndPhotoStarts() {
    MainActivity home = home();
    assertEquals("KeepIt", home.getString(R.string.app_name));
    assertNull(named(home.nav, "今天"));
    assertNull(named(home.nav, "今日"));
    click(home.root, "管理");
    click(home.root, "模板");
    click(home.root, "返回习惯");
    assertFalse(home.library);
    click(home.nav, "链条");
    assertNotNull(named(home.root, "从第一环开始"));
    click(home.nav, "新建链条");
    Intent create = Shadows.shadowOf(home).getNextStartedActivity();
    assertEquals(ChainEditorActivity.class.getName(), create.getComponent().getClassName());
    var controller = Robolectric.buildActivity(ChainEditorActivity.class, create).setup();
    ChainEditorActivity editor = controller.get();
    assertNull(named(editor.root, "开始方式"));
    assertNull(named(editor.root, "点击开始"));
    assertNull(named(editor.root, "拍照开始"));
    assertNull(named(editor.root, "预约时限"));
    assertEquals(View.GONE, named(editor.root, "仪式动作").getVisibility());
    click(editor.root, "创建链条");
    assertTrue(store.all().isEmpty());
    editor.name.setText("晨读");
    click(editor.root, "专注时长");
    click(dialog(), "45");
    click(dialog(), "完成");
    click(editor.root, "预约链");
    click(editor.root, "开始仪式");
    ((EditText) named(editor.root, "仪式动作")).setText("开灯");
    controller.recreate();
    editor = controller.get();
    assertNull(named(editor.root, "开始方式"));
    assertEquals("开灯", ((EditText) named(editor.root, "仪式动作")).getText().toString());
    click(editor.root, "返回");
    click(dialog(), "取消");
    click(editor.root, "创建链条");
    Chain c = store.all().get(0);
    assertEquals(new Chain.Plan("晨读", 6, "", 45, "开灯", 15), c.plan());
    assertFalse(c.plan().stopAtEnd());
    assertNull(store.session());
    home.refresh(false);
    View play = named(home.body, "开始专注 晨读");
    assertNotNull(play);
    assertTrue(play instanceof ImageView);
    assertEquals(
        R.drawable.ic_play,
        Shadows.shadowOf(((ImageView) play).getDrawable()).getCreatedFromResId());
    click(home.body, "开始专注 晨读");
    click(dialog(), "开始专注");
    assertEquals(c.id(), store.session().chainId());
    assertEquals("", store.session().photo());
    assertEquals(
        ChainActivity.class.getName(),
        Shadows.shadowOf(home).getNextStartedActivity().getComponent().getClassName());
    assertTrue(store.finish(store.session(), false, Chain.Moment.now(app), ""));
    ChainActivity detail = page(c.id());
    assertNotNull(named(detail.root, "开始专注  ·  45 分钟"));
    assertNotNull(named(detail.root, "拍照开始"));
    click(detail.root, "拍照开始");
    click(dialog(), "去拍照");
    Intent open = Shadows.shadowOf(detail).getNextStartedActivity();
    assertEquals(CaptureActivity.class.getName(), open.getComponent().getClassName());
    assertNull(store.session());
    Shadows.shadowOf(app).denyPermissions(Manifest.permission.CAMERA);
    CaptureActivity camera = Robolectric.buildActivity(CaptureActivity.class, open).setup().get();
    assertFalse(camera.isFinishing());
    click(camera.root, "返回");
    assertTrue(camera.isFinishing());
    assertNull(store.session());
  }

  @Test
  public void listAlwaysShowsThePlayTriangleAndHoldingItStartsWithTheCamera() {
    long tapOnly = store.save(0, new Chain.Plan("自习", 1, "", 25, "", 0));
    long photoOnly = store.save(0, new Chain.Plan("写作", 5, "", 15, "", 0));
    SQLiteDatabase sql = Store.get(app).getWritableDatabase();
    sql.execSQL("UPDATE chains SET camera=0 WHERE id=" + tapOnly);
    sql.execSQL("UPDATE chains SET camera=1 WHERE id=" + photoOnly);
    MainActivity m = home();
    click(m.nav, "链条");
    for (String name : new String[] {"自习", "写作"}) {
      View start = named(m.body, "开始专注 " + name);
      assertNotNull(name, start);
      assertTrue(start instanceof ImageView);
      assertEquals(
          R.drawable.ic_play,
          Shadows.shadowOf(((ImageView) start).getDrawable()).getCreatedFromResId());
      assertTrue(start.performLongClick());
      Intent capture = Shadows.shadowOf(m).getNextStartedActivity();
      assertNotNull(name, capture);
      assertEquals(CaptureActivity.class.getName(), capture.getComponent().getClassName());
      assertNull(store.session());
    }
    // A tap asks first. Cancelling leaves nothing running.
    click(m.body, "开始专注 写作");
    assertNotNull(dialog());
    assertNotNull(named(dialog(), "写作  ·  15 分钟"));
    assertNull(store.session());
    click(dialog(), "取消");
    assertNull(store.session());
    // The chain previously saved as photo-only now also accepts an ordinary tap start.
    click(m.body, "开始专注 写作");
    click(dialog(), "开始专注");
    assertNotNull(store.session());
    assertEquals(photoOnly, store.session().chainId());
    assertEquals("", store.session().photo());
  }

  @Test
  public void oneTapFocusCanPauseOnlyByPrecedentAndCanBeRecovered() {
    long id = store.save(0, Chain.example(1));
    MainActivity m = home();
    click(m.nav, "链条");
    click(m.body, "开始专注 沉浸阅读");
    click(dialog(), "开始专注");
    assertEquals(id, store.session().chainId());
    assertFalse(store.session().booking());
    ChainActivity screen = page(id);
    click(screen.root, "遇到干扰");
    ((EditText) named(dialog(), "新情况")).setText("急事");
    click(dialog(), "立为判例并暂停");
    click(dialog(), "取消");
    assertFalse(store.session().paused());
    click(screen.root, "遇到干扰");
    ((EditText) named(dialog(), "新情况")).setText("急事");
    click(dialog(), "立为判例并暂停");
    click(dialog(), "永久允许");
    assertTrue(store.session().paused());
    assertEquals(1, store.rules(id, false).size());
    click(screen.root, "返回");
    MainActivity fresh = home();
    click(fresh.root, "判例暂停");
    assertEquals(id, Shadows.shadowOf(fresh).getNextStartedActivity().getLongExtra("id", 0));
    screen = page(id);
    click(screen.root, "继续专注");
    assertFalse(store.session().paused());
    click(screen.root, "遇到干扰");
    click(dialog(), "急事");
    assertTrue(store.session().paused());
    click(screen.root, "断开主链");
    click(dialog(), "确认断链");
    assertNull(store.session());
    assertEquals(1, store.find(id).stats().breaks());
    assertEquals(1, store.rules(id, false).size());
    assertNull(Shadows.shadowOf(r.nm).getNotification(ChainTimer.RUNNING));
    assertNull(Shadows.shadowOf(r.nm).getNotification(ChainTimer.ALERT));
  }

  @Test
  public void timerRequiresConfirmationAndBookmarkSurvivesRotation() {
    long id = store.save(0, Chain.example(1));
    Chain.Moment now = Chain.Moment.now(app);
    Chain.Moment old = new Chain.Moment(now.wall() - 1500000, 0, now.boot() - 1);
    assertTrue(store.start(store.find(id), false, 0, old, ""));
    new ChainTimer(r).sync();
    assertNotNull(Shadows.shadowOf(r.nm).getNotification(ChainTimer.ALERT));
    var controller =
        Robolectric.buildActivity(ChainActivity.class, ChainActivity.intent(app, id)).setup();
    assertEquals(0, store.find(id).stats().streak());
    ((EditText) named(controller.get().root, "下一步")).setText("从第 37 页继续");
    controller.recreate();
    click(controller.get().root, "确认完成  ·  接上 #1");
    assertEquals(1, store.find(id).stats().streak());
    assertEquals("从第 37 页继续", store.find(id).next());
    assertNull(Shadows.shadowOf(r.nm).getNotification(ChainTimer.ALERT));
    assertNotNull(named(controller.get().root, "从第 37 页继续"));
    MainActivity m = home();
    click(m.nav, "回顾");
    click(m.root, "链条专注");
    assertNotNull(named(m.body, "专注分钟，25"));
    assertNotNull(named(m.nav, "新建链条"));
    assertTrue(m.db.history(0, Long.MAX_VALUE).isEmpty());
    click(m.body, "沉浸阅读");
    click(dialog(), "查看链条");
    assertEquals(id, Shadows.shadowOf(m).getNextStartedActivity().getLongExtra("id", 0));
  }

  @Test
  public void archiveSearchAndRestoreKeepTheChain() {
    long id = store.save(0, Chain.example(0));
    ChainActivity details = page(id);
    click(details.root, "更多操作");
    click(dialog(), "归档链条");
    assertTrue(store.find(id).archived());
    MainActivity m = home();
    click(m.nav, "链条");
    click(m.body, "已归档");
    assertNotNull(named(m.body, "深度工作"));
    click(m.root, "搜索链条");
    m.search.setText("消息");
    assertNotNull(named(m.body, "深度工作"));
    m.search.setText("其他");
    assertNull(named(m.body, "深度工作"));
    click(m.root, "退出搜索");
    click(m.body, "深度工作");
    ChainActivity archived = page(id);
    click(archived.root, "恢复链条");
    assertFalse(store.find(id).archived());
    assertNotNull(named(archived.root, "开始专注  ·  45 分钟"));
  }

  @Test
  public void optInBookingCanBeKeptWithoutASecondCommitment() {
    long id = store.save(0, new Chain.Plan("自习", 1, "", 25, "", 15));
    ChainActivity page = page(id);
    click(page.root, "预约  ·  15 分钟内开始");
    assertTrue(store.session().booking());
    assertNotNull(Shadows.shadowOf(r.nm).getNotification(ChainTimer.RUNNING));
    click(page.root, "开始专注  ·  25 分钟");
    assertFalse(store.session().booking());
    assertEquals(1, store.find(id).stats().reserved());
    assertEquals(0, store.find(id).stats().links());
    assertNotNull(named(page.root, "遇到干扰"));
  }

  @Test
  public void aReservationCanAlsoBeKeptByTheShutter() {
    long id = store.save(0, new Chain.Plan("自习", 1, "", 25, "", 15));
    ChainActivity page = page(id);
    click(page.root, "预约  ·  15 分钟内开始");
    Chain.Session held = store.session();
    assertTrue(held.booking());
    click(page.root, "拍照开始");
    Intent capture = Shadows.shadowOf(page).getNextStartedActivity();
    assertEquals(CaptureActivity.class.getName(), capture.getComponent().getClassName());
    assertEquals(id, capture.getLongExtra("id", 0));
    assertEquals(held.id(), capture.getLongExtra("booking", 0));
    assertTrue(store.start(store.find(id), false, held.id(), Chain.Moment.now(app), "photo.jpg"));
    assertEquals(1, store.find(id).stats().reserved());
    assertFalse(store.session().booking());
    assertEquals("photo.jpg", store.session().photo());
  }

  private static TextView textStartingWith(View v, String prefix) {
    if (v instanceof TextView t && t.getText().toString().startsWith(prefix)) return t;
    if (v instanceof ViewGroup g)
      for (int i = 0; i < g.getChildCount(); i++) {
        TextView found = textStartingWith(g.getChildAt(i), prefix);
        if (found != null) return found;
      }
    return null;
  }

  @Test
  public void theEditorOffersStopAtEndOffByDefaultAndPersistsIt() {
    MainActivity home = home();
    click(home.nav, "链条");
    click(home.nav, "新建链条");
    Intent create = Shadows.shadowOf(home).getNextStartedActivity();
    var controller = Robolectric.buildActivity(ChainEditorActivity.class, create).setup();
    ChainEditorActivity editor = controller.get();
    assertNotNull(named(editor.root, "时间截止即停"));
    editor.name.setText("写作");
    click(editor.root, "时间截止即停");
    controller.recreate();
    editor = controller.get();
    click(editor.root, "创建链条");
    Chain c = store.all().get(0);
    assertTrue(c.plan().stopAtEnd());
    var edit =
        Robolectric.buildActivity(
                ChainEditorActivity.class, ChainEditorActivity.intent(app, c.id(), -1))
            .setup();
    assertNotNull(named(edit.get().root, "时间截止即停"));
    click(edit.get().root, "时间截止即停");
    click(edit.get().root, "保存修改");
    assertFalse(store.find(c.id()).plan().stopAtEnd());
  }

  @Test
  public void afterTheDeadlineTheTimerKeepsCountingUntilConfirmed() {
    long id = store.save(0, new Chain.Plan("自习", 1, "", 25, "", 0));
    Chain.Moment now = Chain.Moment.now(app);
    Chain.Moment start = new Chain.Moment(now.wall() - 1560000, 0, now.boot() - 1);
    assertTrue(store.start(store.find(id), false, 0, start, ""));
    ChainActivity screen = page(id);
    assertNotNull(named(screen.root, "继续计时中"));
    assertNotNull(named(screen.root, "已到专注时长，计时仍在继续"));
    assertNotNull(textStartingWith(screen.root, "+01:0"));
    assertNotNull(textStartingWith(home().root, "继续计时中  +01:0"));
    long over = store.session().overtime(Chain.Moment.now(app));
    int expected = (int) ((25 * 60000L + over + 30000L) / 60000L);
    click(screen.root, "确认完成  ·  接上 #1");
    assertEquals(1, store.find(id).stats().streak());
    assertEquals(expected, store.find(id).stats().minutes());
    assertNull(store.session());
  }

  @Test
  public void stopAtEndStopsTheClockAtTheDeadline() {
    long id = store.save(0, new Chain.Plan("自习", 1, "", 25, "", 0, true));
    Chain.Moment now = Chain.Moment.now(app);
    Chain.Moment start = new Chain.Moment(now.wall() - 1560000, 0, now.boot() - 1);
    assertTrue(store.start(store.find(id), false, 0, start, ""));
    ChainActivity screen = page(id);
    assertNotNull(named(screen.root, "待确认完成"));
    assertNotNull(named(screen.root, "00:00"));
    assertNull(textStartingWith(screen.root, "+"));
    click(screen.root, "确认完成  ·  接上 #1");
    assertEquals(1, store.find(id).stats().streak());
    assertEquals(25, store.find(id).stats().minutes());
  }
}

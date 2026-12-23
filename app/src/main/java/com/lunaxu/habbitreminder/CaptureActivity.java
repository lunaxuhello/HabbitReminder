package com.lunaxu.habbitreminder;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.camera.core.*;
import androidx.camera.core.resolutionselector.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.*;
import com.google.common.util.concurrent.ListenableFuture;
import java.nio.ByteBuffer;
import java.time.ZoneId;

/** Shutter time is captured once, before exposure and JPEG processing, and drives both outputs. */
public final class CaptureActivity extends Ui implements LifecycleOwner {
  private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
  private Chain chain;
  private long bookingId;
  private boolean front, resumed, asking;
  private PreviewView preview;
  private ImageCapture camera;
  private ProcessCameraProvider provider;
  private ImageView shutter, flip;
  private TextView status, live;
  private Shot shot;
  private final Handler clock = new Handler(Looper.getMainLooper());
  private final Runnable update = this::tick;

  static Intent intent(Context c, long id, long booking) {
    return new Intent(c, CaptureActivity.class).putExtra("id", id).putExtra("booking", booking);
  }

  @Override
  public Lifecycle getLifecycle() {
    return lifecycle;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    lifecycle.setCurrentState(Lifecycle.State.CREATED);
    chain = db.chains.find(getIntent().getLongExtra("id", 0));
    bookingId = getIntent().getLongExtra("booking", 0);
    if (chain == null || chain.archived() || !chain.plan().camera()) {
      finish();
      return;
    }
    if (state != null) {
      front = state.getBoolean("front");
      asking = state.getBoolean("asking");
    }
    handleBack(this::cancel);
    if (getLastNonConfigurationInstance() instanceof Shot retained) shot = retained;
  }

  private void cancel() {
    if (shot == null) finish();
    else toast("正在生成打卡照片");
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putBoolean("front", front);
    out.putBoolean("asking", asking);
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    return shot;
  }

  @Override
  protected void onStart() {
    super.onStart();
    lifecycle.setCurrentState(Lifecycle.State.STARTED);
  }

  @Override
  protected void onResume() {
    super.onResume();
    lifecycle.setCurrentState(Lifecycle.State.RESUMED);
    resumed = true;
    if (isFinishing()) return;
    if (shot != null) {
      if (status == null) displayMessage("正在生成打卡照片", "", null);
      shot.attach(this);
      return;
    }
    Chain.Session current = db.chains.session();
    if (!canCapture(current, Chain.Moment.now(this))) {
      toast("计时状态已变化，请返回链条查看");
      finish();
      return;
    }
    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
      if (preview == null) displayCamera();
      tick();
    } else {
      boolean blocked =
          r.prefs.getBoolean("cameraAsked", false)
              && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
      displayMessage(
          "拍照开始需要相机权限",
          blocked ? "去设置" : "允许使用相机",
          () -> {
            if (blocked)
              system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()));
            else requestCamera();
          });
      if (!r.prefs.getBoolean("cameraAsked", false)) requestCamera();
    }
  }

  private void requestCamera() {
    if (asking) return;
    asking = true;
    r.prefs.edit().putBoolean("cameraAsked", true).apply();
    requestPermissions(new String[] {Manifest.permission.CAMERA}, 21);
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    asking = false;
  }

  @Override
  protected void onPause() {
    resumed = false;
    clock.removeCallbacks(update);
    if (shot != null) shot.detach(this);
    lifecycle.setCurrentState(Lifecycle.State.STARTED);
    super.onPause();
  }

  @Override
  protected void onStop() {
    lifecycle.setCurrentState(Lifecycle.State.CREATED);
    super.onStop();
  }

  @Override
  protected void onDestroy() {
    lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
    super.onDestroy();
  }

  private boolean canCapture(Chain.Session current, Chain.Moment now) {
    if (bookingId == 0) return current == null;
    return current != null
        && current.id() == bookingId
        && current.booking()
        && current.chainId() == chain.id()
        && current.remaining(now) > 0;
  }

  private void displayMessage(String title, String button, Runnable action) {
    preview = null;
    camera = null;
    clock.removeCallbacks(update);
    header("拍照开始", this::cancel);
    space(body, 60);
    LinearLayout col = put(body, column());
    col.setGravity(Gravity.CENTER_HORIZONTAL);
    add(col, icon(R.drawable.ic_camera, INK, 4), 54, 54, 0);
    space(col, 20);
    put(col, bold(center(title, 19, INK)));
    space(col, 10);
    put(col, center("按下快门开始计时，只保存带时间水印的照片。", 14, MUTED));
    if (action != null) put(footer(), primary(button, action));
  }

  private void displayCamera() {
    header("拍照开始", this::cancel);
    base.removeView(scroll);
    FrameLayout frame = add(base, new FrameLayout(this), F, 0, 1);
    frame.setBackgroundColor(Color.BLACK);
    preview = new PreviewView(this);
    preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
    preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
    frame.addView(preview, F, F);
    LinearLayout overlay = column();
    overlay.setBackground(shape(0xaf121212, 17, 0));
    pad(overlay, 14, 10);
    put(
        overlay,
        bold(line(chain.plan().name() + "   #" + (chain.stats().streak() + 1), 16, Color.WHITE)));
    space(overlay, 4);
    live = put(overlay, text("", 15, 0xffeeeeee));
    FrameLayout.LayoutParams caption =
        new FrameLayout.LayoutParams(W, W, Gravity.START | Gravity.BOTTOM);
    caption.setMargins(dp(18), dp(16), dp(18), dp(18));
    frame.addView(overlay, caption);
    LinearLayout bottom = footer();
    status = put(bottom, center("正在打开相机…", 14, MUTED));
    pad(status, 0, 6);
    LinearLayout actions = put(bottom, row());
    add(actions, action("取消", this::cancel), 0, W, 1);
    shutter = add(actions, button(R.drawable.ic_camera, "拍照并开始计时", this::shoot), 76, 76, 0);
    pad(shutter, 22, 22);
    shutter.setBackground(shape(ACCENT, 40, 0));
    shutter.setColorFilter(ON_ACCENT);
    FrameLayout end = add(actions, new FrameLayout(this), 0, 60, 1);
    flip =
        button(
            R.drawable.ic_switch_camera,
            "切换摄像头",
            () -> {
              front = !front;
              bind();
            });
    end.addView(flip, new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
    controls(false);
    ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
    PreviewView screen = preview;
    future.addListener(
        () -> {
          if (isDestroyed() || isFinishing() || screen != preview) return;
          try {
            provider = future.get();
            bind();
          } catch (Exception e) {
            unavailable();
          }
        },
        ContextCompat.getMainExecutor(this));
  }

  private void unavailable() {
    displayMessage(
        "相机暂不可用",
        "重试",
        () -> {
          displayCamera();
          tick();
        });
  }

  private void controls(boolean on) {
    shutter.setEnabled(on);
    shutter.setAlpha(on ? 1f : .4f);
    flip.setEnabled(on);
  }

  private void bind() {
    try {
      controls(false);
      boolean back = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
      boolean selfie = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
      if (!back && !selfie) {
        unavailable();
        return;
      }
      if (!back) front = true;
      if (!selfie) front = false;
      flip.setVisibility(back && selfie ? View.VISIBLE : View.GONE);
      provider.unbindAll();
      Preview view = new Preview.Builder().build();
      view.setSurfaceProvider(preview.getSurfaceProvider());
      ResolutionSelector selector =
          new ResolutionSelector.Builder()
              .setResolutionStrategy(
                  new ResolutionStrategy(
                      new android.util.Size(1920, 1440),
                      ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
              .build();
      ImageCapture capture =
          new ImageCapture.Builder()
              .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
              .setResolutionSelector(selector)
              .build();
      androidx.camera.core.Camera bound =
          provider.bindToLifecycle(
              this,
              front ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA,
              view,
              capture);
      camera = capture;
      bound
          .getCameraInfo()
          .getCameraState()
          .observe(
              this,
              state -> {
                if (camera != capture || shot != null || preview == null) return;
                if (state.getError() != null) {
                  unavailable();
                  return;
                }
                boolean ready = state.getType() == CameraState.Type.OPEN;
                controls(ready);
                status.setText(ready ? "按下快门，开始 " + chain.plan().minutes() + " 分钟专注" : "正在打开相机…");
              });
    } catch (CameraInfoUnavailableException | RuntimeException e) {
      unavailable();
    }
  }

  private void tick() {
    clock.removeCallbacks(update);
    if (preview == null || shot != null || !resumed) return;
    Chain.Moment now = Chain.Moment.now(this);
    String text = ChainHistory.stamp(now.wall(), "yyyy.MM.dd   HH:mm:ss");
    if (bookingId != 0) {
      Chain.Session reservation = db.chains.session();
      if (!canCapture(reservation, now)) {
        toast("预约已超时，请处理预约链");
        finish();
        return;
      }
      text += "\n预约还剩 " + Chain.clock(reservation.remaining(now));
    }
    live.setText(text);
    clock.postDelayed(update, 1000 - now.wall() % 1000);
  }

  private void shoot() {
    if (camera == null || shot != null || !resumed) return;
    Chain.Moment shutterTime = Chain.Moment.now(this);
    if (!canCapture(db.chains.session(), shutterTime)) {
      toast("计时状态已变化，请返回查看");
      finish();
      return;
    }
    controls(false);
    feedback();
    clock.removeCallbacks(update);
    live.setText(ChainHistory.stamp(shutterTime.wall(), "yyyy.MM.dd   HH:mm:ss"));
    status.setText("正在生成打卡照片…");
    shot = new Shot(getApplicationContext(), chain, bookingId, shutterTime);
    shot.attach(this);
    try {
      if (preview.getDisplay() != null)
        camera.setTargetRotation(preview.getDisplay().getRotation());
      camera.takePicture(ChainPhoto.IO, shot);
    } catch (RuntimeException e) {
      shot.fail();
    }
  }

  private void result(boolean started) {
    shot = null;
    if (started) {
      startActivity(
          ChainActivity.intent(this, chain.id())
              .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
      finish();
    } else
      displayMessage(
          "拍摄或保存失败，计时未开始",
          "重新拍摄",
          () -> {
            displayCamera();
            tick();
          });
  }

  /**
   * The camera callback may outlive a rotation or arrive while the screen is locked. No Activity is
   * retained while invisible. A failed write or stale reservation never starts the timer.
   */
  static final class Shot extends ImageCapture.OnImageCapturedCallback {
    private final Context app;
    private final Chain chain;
    private final long booking;
    private final Chain.Moment shutter;
    private final ZoneId zone = ZoneId.systemDefault();
    private CaptureActivity owner;
    private Boolean done;

    Shot(Context app, Chain chain, long booking, Chain.Moment shutter) {
      this.app = app;
      this.chain = chain;
      this.booking = booking;
      this.shutter = shutter;
    }

    void attach(CaptureActivity screen) {
      owner = screen;
      deliver();
    }

    void detach(CaptureActivity screen) {
      if (owner == screen) owner = null;
    }

    private void deliver() {
      if (owner != null && done != null) {
        CaptureActivity screen = owner;
        owner = null;
        screen.result(done);
      }
    }

    @Override
    public void onCaptureSuccess(ImageProxy image) {
      try (image) {
        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        String file =
            ChainPhoto.save(
                app, chain, shutter.wall(), zone, bytes, image.getImageInfo().getRotationDegrees());
        ChainPhoto.MAIN.post(() -> commit(file));
      } catch (Exception | OutOfMemoryError e) {
        fail();
      }
    }

    void commit(String file) {
      if (done != null) {
        ChainPhoto.delete(app, file);
        return;
      }
      Reminders r = new Reminders(app);
      try {
        done = r.db.chains.start(chain, false, booking, shutter, file);
      } catch (android.database.SQLException e) {
        done = false;
      }
      if (done) new ChainTimer(r).sync();
      else ChainPhoto.delete(app, file);
      deliver();
    }

    @Override
    public void onError(ImageCaptureException error) {
      fail();
    }

    void fail() {
      ChainPhoto.MAIN.post(
          () -> {
            if (done == null) done = false;
            deliver();
          });
    }
  }
}

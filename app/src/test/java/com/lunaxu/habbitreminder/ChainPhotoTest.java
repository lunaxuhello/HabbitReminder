package com.lunaxu.habbitreminder;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.*;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import androidx.core.content.FileProvider;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.io.*;
import java.nio.file.Files;
import java.time.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChainPhotoTest {
  private Application app;
  private Reminders r;
  private Chain chain;
  private final long instant = Instant.parse("2026-01-01T23:59:57Z").toEpochMilli();

  @Before
  public void setup() {
    app = RuntimeEnvironment.getApplication();
    r = TestData.reset(app);
    long id = r.db.chains.save(0, new Chain.Plan("图书馆自习", 1, "不公开的目标", 25, "私密仪式", 0, true));
    chain = r.db.chains.find(id);
  }

  private byte[] cameraJpeg() throws Exception {
    File input = new File(app.getCacheDir(), "original.jpg");
    Bitmap photo = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(photo);
    canvas.drawColor(0xff577387);
    Paint p = new Paint();
    p.setColor(0xffdeb25b);
    canvas.drawRect(0, 0, 800, 1200, p);
    try (FileOutputStream stream = new FileOutputStream(input)) {
      assertTrue(photo.compress(Bitmap.CompressFormat.JPEG, 95, stream));
    }
    photo.recycle();
    ExifInterface exif = new ExifInterface(input);
    exif.setAttribute(ExifInterface.TAG_MAKE, "Camera brand");
    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "34/1,5/1,6/1");
    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N");
    exif.saveAttributes();
    assertNotNull(new ExifInterface(input).getAttribute(ExifInterface.TAG_GPS_LATITUDE));
    byte[] bytes = Files.readAllBytes(input.toPath());
    assertTrue(input.delete());
    return bytes;
  }

  @Test
  public void shutterDrivesBothTheQrAndTheTimerAndOnlyTheProcessedFileIsShared() throws Exception {
    ZoneId zone = ZoneOffset.ofHours(8);
    String name = ChainPhoto.save(app, chain, instant, zone, cameraJpeg(), 90);
    File file = ChainPhoto.file(app, name);
    try {
      ExifInterface result = new ExifInterface(file);
      assertNull(result.getAttribute(ExifInterface.TAG_MAKE));
      assertNull(result.getAttribute(ExifInterface.TAG_GPS_LATITUDE));
      Bitmap jpeg = BitmapFactory.decodeFile(file.getPath());
      assertEquals(1200, jpeg.getWidth());
      assertEquals(1600, jpeg.getHeight());
      int top = jpeg.getPixel(620, 400), bottom = jpeg.getPixel(620, 1000);
      assertTrue(Color.red(top) > Color.blue(top));
      assertTrue(Color.red(bottom) < Color.blue(bottom));
      String code = "KI-" + name.substring(7, 15).toUpperCase(java.util.Locale.ROOT);
      String payload = readQr(jpeg);
      jpeg.recycle();
      assertEquals("KeepIt · 开始专注\n2026.01.02 07:59:57\n图书馆自习 #1\n计划 25 分钟\n" + code, payload);
      assertFalse(payload.contains("私密"));
      assertFalse(payload.contains("目标"));
      Chain.Moment shutter = new Chain.Moment(instant, 1000, 3);
      CaptureActivity.Shot shot = new CaptureActivity.Shot(app, chain, 0, shutter);
      shot.commit(name);
      Chain.Session running = r.db.chains.session();
      assertEquals(name, running.photo());
      assertEquals(instant, running.started());
      assertEquals(1493000, running.remaining(new Chain.Moment(instant + 7000, 8000, 3)));
      Intent send = ChainPhoto.sendIntent(app, name);
      assertEquals(Intent.ACTION_SEND, send.getAction());
      assertEquals("image/jpeg", send.getType());
      assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.getFlags());
      assertEquals(1, send.getClipData().getItemCount());
      Uri uri = send.getClipData().getItemAt(0).getUri();
      assertEquals("content", uri.getScheme());
      assertEquals(uri, send.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class));
      assertEquals(app.getPackageName() + ".photos", uri.getAuthority());
      try (InputStream in = app.getContentResolver().openInputStream(uri)) {
        assertNotNull(in);
        assertEquals(0xff, in.read());
        assertEquals(0xd8, in.read());
      }
      assertThrows(
          IllegalArgumentException.class,
          () ->
              FileProvider.getUriForFile(
                  app, uri.getAuthority(), new File(app.getFilesDir(), "habit-photo.jpg")));
      assertFalse(r.db.chains.removePhoto(name));
      assertTrue(r.db.chains.finish(running, false, shutter, ""));
      assertTrue(r.db.chains.removePhoto(name));
      assertEquals("", r.db.chains.history(chain.id(), null, 1).get(0).photo());
    } finally {
      ChainPhoto.delete(app, name);
    }
    assertFalse(file.exists());
  }

  private String readQr(Bitmap bitmap) throws Exception {
    int w = bitmap.getWidth(), h = bitmap.getHeight();
    int[] pixels = new int[w * h];
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
    RGBLuminanceSource source = new RGBLuminanceSource(w, h, pixels);
    return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
  }

  @Test
  public void invalidCaptureNeverStartsAndOutdatedResultIsDiscarded() throws Exception {
    assertThrows(
        IOException.class,
        () -> ChainPhoto.save(app, chain, instant, ZoneOffset.UTC, new byte[9], 0));
    assertNull(r.db.chains.session());
    String file = ChainPhoto.save(app, chain, instant, ZoneOffset.UTC, cameraJpeg(), 0);
    assertTrue(r.db.chains.archive(chain.id(), true));
    new CaptureActivity.Shot(app, chain, 0, Chain.Moment.now(app)).commit(file);
    assertNull(r.db.chains.session());
    assertFalse(ChainPhoto.file(app, file).exists());
  }
}

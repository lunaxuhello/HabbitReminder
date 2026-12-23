package com.lunaxu.habbitreminder;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.widget.ImageView;
import androidx.core.content.FileProvider;
import com.google.zxing.WriterException;
import java.io.*;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;

/** Only the flattened JPEG reaches disk. The original stays in memory and has no share URI. */
final class ChainPhoto {
  static final ExecutorService IO = Executors.newSingleThreadExecutor();
  static final Handler MAIN = new Handler(Looper.getMainLooper());

  static File file(Context c, String name) {
    if (!name.matches("KeepIt_[a-f0-9]{32}\\.jpg"))
      throw new IllegalArgumentException("Invalid photo name");
    return new File(new File(c.getFilesDir(), "chain-photos"), name);
  }

  static String save(
      Context context, Chain chain, long shutter, ZoneId zone, byte[] jpeg, int degrees)
      throws IOException, WriterException {
    String token = UUID.randomUUID().toString().replace("-", "");
    String name = "KeepIt_" + token + ".jpg";
    TimeMark mark =
        TimeMark.at(chain, shutter, zone, "KI-" + token.substring(0, 8).toUpperCase(Locale.ROOT));
    BitmapFactory.Options options = new BitmapFactory.Options();
    options.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
    if (options.outWidth <= 0 || options.outHeight <= 0)
      throw new IOException("Invalid camera image");
    options.inJustDecodeBounds = false;
    options.inSampleSize = 1;
    int side = Math.max(options.outWidth, options.outHeight);
    while (side / options.inSampleSize > 3000) options.inSampleSize *= 2;
    Bitmap raw = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
    if (raw == null) throw new IOException("Cannot read image");
    Bitmap output;
    try {
      int rw = raw.getWidth(), rh = raw.getHeight();
      float ratio = Math.min(1f, 1920f / Math.max(rw, rh));
      boolean swap = degrees % 180 != 0;
      int width = Math.round((swap ? rh : rw) * ratio),
          height = Math.round((swap ? rw : rh) * ratio);
      output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
      Canvas canvas = new Canvas(output);
      canvas.translate(width / 2f, height / 2f);
      canvas.rotate(degrees);
      canvas.scale(ratio, ratio);
      canvas.drawBitmap(raw, -rw / 2f, -rh / 2f, new Paint(Paint.FILTER_BITMAP_FLAG));
    } finally {
      raw.recycle();
    }
    File target = file(context, name);
    boolean saved = false;
    try {
      mark.draw(new Canvas(output));
      File folder = target.getParentFile();
      if (folder == null || !folder.mkdirs() && !folder.isDirectory())
        throw new IOException("Cannot create folder");
      try (FileOutputStream stream = new FileOutputStream(target)) {
        if (!output.compress(Bitmap.CompressFormat.JPEG, 94, stream))
          throw new IOException("Cannot save image");
      }
      saved = true;
      return name;
    } finally {
      output.recycle();
      if (!saved) target.delete();
    }
  }

  static void load(ImageView image, String name, int maxSide) {
    File photo = file(image.getContext(), name);
    image.setTag(name);
    IO.execute(
        () -> {
          BitmapFactory.Options opts = new BitmapFactory.Options();
          opts.inJustDecodeBounds = true;
          BitmapFactory.decodeFile(photo.getPath(), opts);
          opts.inSampleSize = 1;
          while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > maxSide * 2)
            opts.inSampleSize *= 2;
          opts.inJustDecodeBounds = false;
          Bitmap bitmap = BitmapFactory.decodeFile(photo.getPath(), opts);
          MAIN.post(
              () -> {
                if (name.equals(image.getTag())) image.setImageBitmap(bitmap);
              });
        });
  }

  static void delete(Context c, String name) {
    File photo = file(c, name);
    if (photo.exists() && !photo.delete())
      android.util.Log.w("KeepIt", "Could not remove a local photo");
  }

  static Intent sendIntent(Context c, String name) {
    Uri uri = FileProvider.getUriForFile(c, c.getPackageName() + ".photos", file(c, name));
    Intent share =
        new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri);
    share.setClipData(ClipData.newRawUri("KeepIt", uri));
    return share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  }

  static void share(Ui ui, String name) {
    if (!file(ui, name).isFile()) {
      ui.toast("照片已不可用");
      return;
    }
    try {
      ui.startActivity(Intent.createChooser(sendIntent(ui, name), "分享打卡照片"));
    } catch (ActivityNotFoundException | SecurityException e) {
      ui.toast("没有可用的分享应用");
    }
  }
}

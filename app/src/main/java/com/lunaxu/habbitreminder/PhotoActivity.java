package com.lunaxu.habbitreminder;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.io.*;

public final class PhotoActivity extends Ui {
  private static final int EXPORT = 41;
  private String file;

  static void open(Ui ui, String file) {
    ui.startActivity(new Intent(ui, PhotoActivity.class).putExtra("photo", file));
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    file = getIntent().getStringExtra("photo");
    if (file == null || !ChainPhoto.file(this, file).isFile()) {
      toast("照片已不可用");
      finish();
      return;
    }
    LinearLayout top = header("打卡照片", this::finish);
    add(top, action("另存为", this::export), W, W, 0);
    Chain.Session active = db.chains.session();
    if (active == null || !active.photo().equals(file)) {
      add(
          top,
          button(
              R.drawable.ic_trash_2,
              "删除照片",
              () ->
                  confirm(
                      "删除打卡照片？",
                      "会保留链条记录。已经分享或另存的图片不受影响。",
                      "删除",
                      true,
                      () -> {
                        if (db.chains.removePhoto(file)) ChainPhoto.delete(this, file);
                        finish();
                      })),
          48,
          48,
          0);
    }
    base.removeView(scroll);
    ImageView photo = add(base, new ImageView(this), F, 0, 1);
    photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    photo.setContentDescription("带时间水印的打卡照片");
    ChainPhoto.load(photo, file, 1920);
    LinearLayout bottom = footer();
    TextView tip = put(bottom, center("水印使用快门按下时的手机时间，二维码为打卡文字。", 13, MUTED));
    pad(tip, 4, 10);
    put(bottom, primary("分享照片", () -> ChainPhoto.share(this, file)));
  }

  private void export() {
    try {
      startActivityForResult(
          new Intent(Intent.ACTION_CREATE_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("image/jpeg")
              .putExtra(Intent.EXTRA_TITLE, file.substring(0, 15) + ".jpg"),
          EXPORT);
    } catch (ActivityNotFoundException | SecurityException e) {
      toast("无法打开文件选择器");
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code != EXPORT || result != RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    Context c = getApplicationContext();
    ChainPhoto.IO.execute(
        () -> {
          try (InputStream input = new FileInputStream(ChainPhoto.file(c, file));
              OutputStream output = c.getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
          } catch (IOException | RuntimeException e) {
            ChainPhoto.MAIN.post(() -> toast("保存失败，请检查存储空间后重试"));
            return;
          }
          ChainPhoto.MAIN.post(() -> toast("照片已保存"));
        });
  }
}

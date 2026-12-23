package com.lunaxu.habbitreminder;

import android.graphics.*;
import android.text.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Exactly the public text printed on a shot. No EXIF, goal, notes or device identifiers. */
record TimeMark(String date, String clock, String name, int number, int minutes, String code) {
  static TimeMark at(Chain chain, long shutter, ZoneId zone, String code) {
    ZonedDateTime when = Instant.ofEpochMilli(shutter).atZone(zone);
    return new TimeMark(
        when.format(DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.ROOT)),
        when.format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)),
        chain.plan().name(),
        chain.stats().streak() + 1,
        chain.plan().minutes(),
        code);
  }

  String summary(String printedName) {
    return "KeepIt · 开始专注\n"
        + date
        + " "
        + clock
        + "\n"
        + printedName
        + " #"
        + number
        + "\n计划 "
        + minutes
        + " 分钟\n"
        + code;
  }

  void draw(Canvas c) throws WriterException {
    int width = c.getWidth(), height = c.getHeight();
    float scale = Math.min(width, height) / 1000f;
    float w = width / scale, h = height / scale;
    c.save();
    c.scale(scale, scale);
    TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    Typeface mono = Typeface.MONOSPACE;
    int mint = 0xffb9f4cf;

    // A light repeating imprint survives a simple crop without hiding the scene.
    c.save();
    c.rotate(-23, w / 2, h / 2);
    p.setTextSize(19);
    p.setTypeface(mono);
    p.setColor(0x27ffffff);
    p.setShadowLayer(2, 0, 1, 0x20000000);
    String pattern = "KeepIt   /   " + clock + "   /   " + code;
    for (int i = -3; i <= h / 205 + 3; i++)
      for (float x = -w + (i % 2) * 225; x < 2 * w; x += 520) c.drawText(pattern, x, i * 205, p);
    c.restore();
    p.clearShadowLayer();

    // Two small labels keep the subject clear. The link mark matches the app's navigation.
    p.setColor(0xad101311);
    c.drawRoundRect(42, 44, 253, 112, 34, 34, p);
    c.drawRoundRect(w - 235, 44, w - 42, 112, 34, 34, p);
    p.setColor(mint);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(5);
    c.save();
    c.rotate(-35, 92, 78);
    c.drawRoundRect(66, 68, 97, 88, 10, 10, p);
    c.drawRoundRect(85, 68, 116, 88, 10, 10, p);
    c.restore();
    p.setStyle(Paint.Style.FILL);
    p.setTypeface(bold);
    p.setTextSize(35);
    p.setColor(Color.WHITE);
    c.drawText("KeepIt", 129, 90, p);
    p.setColor(mint);
    c.drawCircle(w - 201, 78, 8, p);
    p.setColor(Color.WHITE);
    p.setTextSize(28);
    p.setTypeface(medium);
    c.drawText("开始专注", w - 178, 88, p);

    p.setShader(
        new LinearGradient(
            0,
            h - 495,
            0,
            h,
            new int[] {0x00101613, 0x9f0a0d0c, 0xeb090b0a},
            new float[] {0, .52f, 1},
            Shader.TileMode.CLAMP));
    c.drawRect(0, h - 495, w, h, p);
    p.setShader(null);
    p.setTypeface(medium);
    p.setColor(Color.WHITE);
    p.setTextSize(38);
    p.setLetterSpacing(.055f);
    c.drawText(date, 50, h - 289, p);
    p.setLetterSpacing(-.025f);
    p.setTextSize(144);
    p.setTypeface(bold);
    p.setFontFeatureSettings("tnum");
    c.drawText(clock, 42, h - 149, p);
    p.setLetterSpacing(0);
    p.setColor(0x80ffffff);
    c.drawRect(50, h - 120, w - 50, h - 118, p);
    p.setTextSize(40);
    p.setColor(Color.WHITE);
    p.setTypeface(medium);
    String suffix = "  #" + number + "   ·   计划 " + minutes + " 分钟";
    String title =
        TextUtils.ellipsize(
                name, p, Math.max(40, w - 100 - p.measureText(suffix)), TextUtils.TruncateAt.END)
            .toString();
    c.drawText(title + suffix, 50, h - 53, p);

    float qr = 174;
    p.setColor(Color.WHITE);
    float left = w - 50 - qr, top = h - 149 - qr;
    c.drawRoundRect(left, top, left + qr, top + qr, 12, 12, p);
    p.setTypeface(mono);
    p.setTextSize(22);
    p.setTextAlign(Paint.Align.CENTER);
    c.drawText(code, left + qr / 2, top - 15, p);
    c.restore();
    // Render integer-sized modules directly in the final pixels so JPEG resizing keeps the text
    // readable.
    int pixels = Math.round(qr * scale);
    Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
    hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
    hints.put(EncodeHintType.MARGIN, 3);
    BitMatrix grid =
        new QRCodeWriter().encode(summary(title), BarcodeFormat.QR_CODE, pixels, pixels, hints);
    p.setAntiAlias(false);
    p.setColor(Color.BLACK);
    int x0 = Math.round(left * scale), y0 = Math.round(top * scale);
    for (int y = 0; y < grid.getHeight(); y++) {
      for (int x = 0; x < grid.getWidth(); x++) {
        if (!grid.get(x, y)) continue;
        int start = x;
        while (x + 1 < grid.getWidth() && grid.get(x + 1, y)) x++;
        c.drawRect(x0 + start, y0 + y, x0 + x + 1, y0 + y + 1, p);
      }
    }
  }
}

package com.lunaxu.habbitreminder;

import android.graphics.*;
import android.view.*;
import java.util.*;

// Constructed programmatically with the host UI for theme tokens, never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class InkPad extends View {
  record Drawing(ArrayList<Path> lines, int width, int height) {}

  private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final ArrayList<Path> strokes = new ArrayList<>();
  private final Ui ui;
  private float previousX, previousY;
  Runnable changed = () -> {};

  InkPad(Ui ui) {
    super(ui);
    this.ui = ui;
    pen.setStrokeJoin(Paint.Join.ROUND);
    pen.setStrokeCap(Paint.Cap.ROUND);
    setContentDescription("手写区域");
  }

  void clear() {
    strokes.clear();
    invalidate();
    changed.run();
  }

  void undo() {
    if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
    invalidate();
    changed.run();
  }

  boolean hasInk() {
    return !strokes.isEmpty();
  }

  boolean enough() {
    float length = 0;
    for (Path p : strokes) length += new PathMeasure(p, false).getLength();
    return length >= ui.dp(80);
  }

  Drawing snapshot() {
    return new Drawing(new ArrayList<>(strokes), getWidth(), getHeight());
  }

  void restore(Drawing d) {
    if (d.width() <= 0 || d.height() <= 0) return;
    post(
        () -> {
          Matrix m = new Matrix();
          m.setRectToRect(
              new RectF(0, 0, d.width(), d.height()),
              new RectF(0, 0, getWidth(), getHeight()),
              Matrix.ScaleToFit.CENTER);
          for (Path path : d.lines()) {
            Path copy = new Path();
            path.transform(m, copy);
            strokes.add(copy);
          }
          changed.run();
          invalidate();
        });
  }

  @Override
  protected void onDraw(Canvas canvas) {
    pen.setColor(Ui.mix(ui.MUTED, ui.PANEL, .78f));
    pen.setStyle(Paint.Style.FILL);
    int step = ui.dp(20);
    for (int x = getWidth() / 2 % step; x < getWidth(); x += step)
      for (int y = getHeight() / 2 % step; y < getHeight(); y += step)
        canvas.drawCircle(x, y, Math.max(.85f, ui.dp(.8f)), pen);
    pen.setColor(ui.INK);
    pen.setStyle(Paint.Style.STROKE);
    pen.setStrokeWidth(ui.dp(3));
    for (Path p : strokes) canvas.drawPath(p, pen);
  }

  private void point(Path p, float x, float y) {
    p.quadTo(previousX, previousY, (previousX + x) * .5f, (previousY + y) * .5f);
    previousX = x;
    previousY = y;
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN -> {
        getParent().requestDisallowInterceptTouchEvent(true);
        previousX = e.getX();
        previousY = e.getY();
        Path p = new Path();
        p.moveTo(previousX, previousY);
        strokes.add(p);
      }
      case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
        if (!strokes.isEmpty()) {
          Path p = strokes.get(strokes.size() - 1);
          for (int i = 0; i < e.getHistorySize(); i++)
            point(p, e.getHistoricalX(i), e.getHistoricalY(i));
          point(p, e.getX(), e.getY());
          if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            p.lineTo(e.getX(), e.getY());
            getParent().requestDisallowInterceptTouchEvent(false);
            changed.run();
            performClick();
          }
        }
      }
      case MotionEvent.ACTION_CANCEL -> getParent().requestDisallowInterceptTouchEvent(false);
    }
    invalidate();
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}

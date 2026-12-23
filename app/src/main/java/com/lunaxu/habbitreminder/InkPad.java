package com.lunaxu.habbitreminder;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

final class InkPad extends View {
  private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final ArrayList<Path> strokes = new ArrayList<>();
  private final float scale;

  InkPad(Context context) {
    super(context);
    scale = getResources().getDisplayMetrics().density;
    pen.setStyle(Paint.Style.STROKE);
    pen.setStrokeJoin(Paint.Join.ROUND);
    pen.setStrokeCap(Paint.Cap.ROUND);
    setContentDescription("手写区域");
  }

  void clear() {
    strokes.clear();
    invalidate();
  }

  void undo() {
    if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
    invalidate();
  }

  boolean enough() {
    float length = 0;
    for (Path p : strokes) length += new PathMeasure(p, false).getLength();
    return length >= 80 * scale;
  }

  @Override
  protected void onDraw(Canvas canvas) {
    pen.setColor(Ui.LINE);
    pen.setStrokeWidth(1);
    canvas.drawLine(0, getHeight() / 2f, getWidth(), getHeight() / 2f, pen);
    canvas.drawLine(getWidth() / 2f, 0, getWidth() / 2f, getHeight(), pen);
    pen.setColor(Ui.INK);
    pen.setStrokeWidth(3 * scale);
    for (Path p : strokes) canvas.drawPath(p, pen);
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN -> {
        getParent().requestDisallowInterceptTouchEvent(true);
        Path path = new Path();
        path.moveTo(event.getX(), event.getY());
        strokes.add(path);
      }
      case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
        if (!strokes.isEmpty()) {
          Path p = strokes.get(strokes.size() - 1);
          for (int i = 0; i < event.getHistorySize(); i++)
            p.lineTo(event.getHistoricalX(i), event.getHistoricalY(i));
          p.lineTo(event.getX(), event.getY());
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
          getParent().requestDisallowInterceptTouchEvent(false);
          performClick();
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

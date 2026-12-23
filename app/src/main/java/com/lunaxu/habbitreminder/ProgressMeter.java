package com.lunaxu.habbitreminder;

import android.graphics.*;
import android.view.View;

// Constructed programmatically with the host UI for theme tokens, never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class ProgressMeter extends View {
  private final Ui ui;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF bounds = new RectF();
  private float ratio;

  ProgressMeter(Ui ui) {
    super(ui);
    this.ui = ui;
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(ui.dp(8));
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  void show(float target) {
    ratio = target;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas c) {
    float size = paint.getStrokeWidth();
    bounds.set(size, size, getWidth() - size, getHeight() - size);
    paint.setColor(ui.WASH);
    c.drawArc(bounds, -90, 360, false, paint);
    paint.setColor(ui.ACCENT);
    if (ratio > 0) c.drawArc(bounds, -90, 360 * ratio, false, paint);
  }
}

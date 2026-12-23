package com.lunaxu.habbitreminder;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.view.View;

/** A sliding strip of interlocked rings. One dashed ring always marks the next commitment. */
@android.annotation.SuppressLint("ViewConstructor")
final class LinkStrip extends View {
  private final Ui ui;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF ring = new RectF();
  private final DashPathEffect dashes;
  private final int color, surface, streak;
  private float progress = 1;

  LinkStrip(Ui ui, Chain c, int background) {
    super(ui);
    this.ui = ui;
    color = ui.pigment(c.plan().icon());
    surface = background;
    streak = c.stats().streak();
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeCap(Paint.Cap.ROUND);
    dashes = new DashPathEffect(new float[] {ui.dp(2), ui.dp(4)}, 0);
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  void celebrate() {
    if (!ui.motion()) return;
    ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
    animator.setDuration(520);
    animator.setInterpolator(Ui.EASE);
    animator.addUpdateListener(
        t -> {
          progress = (float) t.getAnimatedValue();
          invalidate();
        });
    animator.start();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    float h = getHeight();
    if (h <= 0 || getWidth() < h) return;
    float stroke = h * .098f;
    int slots = Math.max(2, Math.min(12, (int) (getWidth() / (h * .8f))));
    float stride = Math.min(h * .9f, (getWidth() - 2 * stroke) / (slots + .47f));
    float a = stride * .67f, b = stride * .34f;
    ring.set(-a, -b, a, b);
    int done = Math.min(slots - 1, streak);
    for (int i = 0; i < slots; i++) {
      boolean next = i == done, earned = i < done;
      boolean arriving = i == done - 1 && progress < 1;
      float cx = stroke + a + i * stride;
      canvas.save();
      canvas.translate(cx, h / 2);
      if (arriving) {
        canvas.translate((1 - progress) * stride, -(1 - progress) * h * .3f);
        canvas.scale(.7f + .3f * progress, .7f + .3f * progress);
      }
      canvas.rotate(((i + streak - done) % 2 == 0 ? -1 : 1) * 17);
      paint.setStrokeWidth(stroke * 1.85f);
      paint.setColor(surface);
      canvas.drawRoundRect(ring, b, b, paint);
      paint.setStrokeWidth(earned ? stroke : stroke * .72f);
      paint.setColor(
          earned ? color : next ? Ui.mix(color, surface, .18f) : Ui.mix(ui.MUTED, surface, .83f));
      if (next) paint.setPathEffect(dashes);
      canvas.drawRoundRect(ring, b, b, paint);
      paint.setPathEffect(null);
      canvas.restore();
    }
  }
}

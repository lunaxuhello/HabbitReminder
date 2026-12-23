package com.lunaxu.habbitreminder;

import android.view.*;
import java.util.*;

/** Preserve the visual position of neighbouring tasks as a row moves between groups. */
final class AgendaMotion {
  private record Key(long id, long slot, int group) {}

  private final Map<Key, View> rows = new HashMap<>();
  private final MainActivity m;
  private final int[] coordinates = new int[2];

  AgendaMotion(MainActivity m) {
    this.m = m;
  }

  void clear() {
    rows.clear();
  }

  void track(View item, long id, long slot, int group) {
    rows.put(new Key(id, slot, group), item);
  }

  private int position(View v) {
    v.getLocationInWindow(coordinates);
    return coordinates[1];
  }

  void refresh() {
    if (m.tab != 0 || !m.motion() || rows.isEmpty() || !m.body.isLaidOut()) {
      m.refresh(false);
      return;
    }
    Map<Key, Integer> before = new HashMap<>();
    rows.forEach((key, v) -> before.put(key, position(v)));
    View page = m.body;
    m.refresh(false);
    page.getViewTreeObserver()
        .addOnPreDrawListener(
            new ViewTreeObserver.OnPreDrawListener() {
              @Override
              public boolean onPreDraw() {
                page.getViewTreeObserver().removeOnPreDrawListener(this);
                if (page != m.body || m.tab != 0) return true;
                int top = position(m.scroll), bottom = top + m.scroll.getHeight();
                rows.forEach(
                    (key, v) -> {
                      int y = position(v);
                      if (y >= bottom || y + v.getHeight() <= top) return;
                      Integer old = before.get(key);
                      if (old == null) {
                        v.setAlpha(.15f);
                        v.setTranslationY(m.dp(9));
                      } else if (old == y) return;
                      else {
                        int max = m.dp(86);
                        v.setTranslationY(Math.max(-max, Math.min(max, old - y)));
                      }
                      v.animate()
                          .alpha(1f)
                          .translationY(0)
                          .setDuration(235)
                          .setInterpolator(Ui.EASE)
                          .start();
                    });
                return true;
              }
            });
  }
}

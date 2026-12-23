package com.lunaxu.habbitreminder;

import android.os.Bundle;
import java.util.*;

/** Unsaved configuration, also used by check-in previews. Never carries scheduler state. */
final class Draft {
  static Bundle pack(Habit h) {
    Bundle out = new Bundle();
    out.putString("name", h.name);
    out.putString("prompt", h.prompt);
    out.putString("photo", h.photo);
    out.putString("options", h.options);
    out.putString("answer", h.answer);
    out.putInt("days", h.days);
    out.putInt("mode", h.mode);
    out.putInt("icon", h.icon);
    out.putInt("duration", h.duration);
    out.putInt("interval", h.interval);
    out.putInt("retries", h.retries);
    out.putBoolean("enabled", h.enabled);
    out.putBoolean("alarm", h.alarm);
    out.putIntArray("times", h.times.stream().mapToInt(i -> i).toArray());
    return out;
  }

  static void read(Habit h, Bundle b) {
    h.name = b.getString("name", "");
    h.prompt = b.getString("prompt", "");
    h.photo = b.getString("photo", "");
    h.options = b.getString("options", "");
    h.answer = b.getString("answer", "");
    h.days = b.getInt("days");
    h.mode = b.getInt("mode");
    h.icon = b.getInt("icon");
    h.duration = b.getInt("duration");
    h.interval = b.getInt("interval");
    h.retries = b.getInt("retries");
    h.enabled = b.getBoolean("enabled");
    h.alarm = b.getBoolean("alarm");
    h.times.clear();
    for (int t : b.getIntArray("times")) h.times.add(t);
  }

  static List<Object> values(Habit h) {
    return Arrays.asList(
        h.name,
        h.icon,
        h.mode,
        h.prompt,
        h.answer,
        h.options,
        h.photo,
        h.days,
        new TreeSet<>(h.times),
        h.enabled,
        h.alarm,
        h.interval,
        h.retries,
        h.duration);
  }
}

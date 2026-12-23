package com.lunaxu.habbitreminder;

import static org.junit.Assert.*;

import java.time.*;
import org.junit.Test;

public class HabitTest {
  private final ZoneId zone = ZoneId.of("Asia/Shanghai");
  private final LocalDate monday = LocalDate.of(2025, 1, 6);

  @Test
  public void skipsResolvedAndWeekends() {
    Habit h = Habit.template(0);
    h.days = 31;
    long fri = Habit.key(monday.plusDays(4), 840);
    long start = Habit.millis(fri, zone);
    assertEquals(fri, h.next(start, -1, zone, k -> false));
    assertEquals(Habit.key(monday.plusDays(7), 540), h.next(start, fri, zone, k -> k == fri + 180));
  }

  @Test
  public void dstUsesWallTime() {
    ZoneId z = ZoneId.of("America/New_York");
    long before = Habit.key(LocalDate.of(2025, 3, 8), 540);
    assertEquals(23 * 3600000L, Habit.millis(before + 1440, z) - Habit.millis(before, z));
  }

  @Test
  public void quietHoursCrossMidnight() {
    assertTrue(Habit.quiet(0, 1320, 420));
    assertTrue(Habit.quiet(1320, 1320, 420));
    assertFalse(Habit.quiet(420, 1320, 420));
    assertFalse(Habit.quiet(60, 120, 180));
    assertTrue(Habit.quiet(720, 0, 0));
  }

  @Test
  public void expirationStopsAtNextSlotOrMidnight() {
    Habit h = Habit.template(0);
    h.move(Habit.key(monday, 840), zone);
    h.times.add(855);
    assertEquals(Habit.millis(h.slot + 15, zone), h.expires(zone));
    h.times.add(1438);
    h.move(Habit.key(monday, 1438), zone);
    assertEquals(Habit.millis(h.slot + 2, zone), h.expires(zone));
  }
}

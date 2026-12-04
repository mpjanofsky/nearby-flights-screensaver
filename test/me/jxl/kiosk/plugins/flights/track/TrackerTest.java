package me.jxl.kiosk.plugins.flights.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import me.jxl.kiosk.plugins.flights.source.Aircraft;
import me.jxl.kiosk.plugins.flights.source.SourceException;
import me.jxl.kiosk.plugins.flights.source.TrackSource;
import me.jxl.kiosk.plugins.flights.track.TrackedFlights.State;
import org.junit.jupiter.api.Test;

class TrackerTest {
  static final long NOW = TrackEntriesTest.NOW;

  static final class Fake implements TrackSource {
    final List<String> asked = new ArrayList<>();
    List<Aircraft> answer = Collections.emptyList();
    boolean fail;

    public String id() {
      return "fake";
    }

    public List<Aircraft> byCallsign(String cs) throws SourceException {
      asked.add("cs:" + cs);
      if (fail) throw new SourceException("fake unreachable");
      return answer;
    }

    public List<Aircraft> byHex(String hex) throws SourceException {
      asked.add("hex:" + hex);
      if (fail) throw new SourceException("fake unreachable");
      return answer;
    }
  }

  static Tracker of(String text, Fake f) {
    return new Tracker(
        TrackEntries.parse(text, NOW, TrackEntriesTest.OFF).entries, f, () -> NOW, () -> true);
  }

  @Test
  void findsAFlightByCallsignThenFollowsItByHex() {
    Fake f = new Fake();
    Tracker t = of("DL1324", f);
    f.answer = List.of(TrackedFlightsTest.ac("aaaaaa", "DAL1324", false, 10000, 40, -80));
    t.pollOnce();
    assertEquals(List.of("cs:DAL1324"), f.asked);
    assertEquals(State.AIRBORNE, t.shown(NOW, 2).get(0).state);
    assertTrue(t.status().startsWith("Tracking: 1 airborne"));
  }

  @Test
  void nothingIsAskedWhenNoFlightIsDue() {
    Fake f = new Fake();
    Tracker t = of("DL1324 · 2026-12-20", f); // window not open
    t.pollOnce();
    assertTrue(f.asked.isEmpty());
  }

  @Test
  void aFailedLookupIsOnTheStatusLineAndNotRetriedAtOnce() {
    Fake f = new Fake();
    f.fail = true;
    Tracker t = of("DL1324", f);
    t.pollOnce();
    t.pollOnce();
    assertEquals(1, f.asked.size());
    assertTrue(t.status().contains("fake: fake unreachable"));
  }

  @Test
  void editingTheListKeepsTheStateOfAFlightThatStays() {
    Fake f = new Fake();
    Tracker t = of("DL1324", f);
    t.observeFeed(List.of(TrackedFlightsTest.ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    t.setEntries(TrackEntries.parse("DL1324 · Sam\nDL843", NOW, TrackEntriesTest.OFF).entries);
    List<TrackedFlights.Flight> s = t.shown(NOW, 2);
    assertEquals(State.AIRBORNE, s.get(0).state);
    assertEquals("aaaaaa", s.get(0).hex);
    assertEquals(State.WAITING, s.get(1).state);
  }
}

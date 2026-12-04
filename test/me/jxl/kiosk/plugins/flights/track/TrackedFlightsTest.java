package me.jxl.kiosk.plugins.flights.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import me.jxl.kiosk.plugins.flights.source.Aircraft;
import me.jxl.kiosk.plugins.flights.track.TrackedFlights.State;
import org.junit.jupiter.api.Test;

class TrackedFlightsTest {
  static final long NOW = TrackEntriesTest.NOW, MIN = 60_000L;

  static TrackedFlights of(String text) {
    return new TrackedFlights(TrackEntries.parse(text, NOW, TrackEntriesTest.OFF).entries);
  }

  static Aircraft ac(String hex, String cs, boolean ground, double alt, double lat, double lon) {
    return new Aircraft(hex, cs, null, null, null, lat, lon, alt, 230, 90, 0, 0, ground);
  }

  @Test
  void waitsQuietlyUntilItIsSeenAirborne() {
    TrackedFlights t = of("DL1324");
    t.observe(Collections.emptyList(), NOW);
    assertEquals(State.WAITING, t.all().get(0).state);
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    assertEquals(State.AIRBORNE, t.all().get(0).state);
    assertEquals("aaaaaa", t.all().get(0).hex);
  }

  @Test
  void aGroundedMatchDoesNotLock() {
    TrackedFlights t = of("DL1324");
    t.observe(List.of(ac("aaaaaa", "DAL1324", true, Double.NaN, 40, -80)), NOW);
    assertEquals(State.WAITING, t.all().get(0).state);
    assertNull(t.all().get(0).hex);
  }

  @Test
  void twoAirborneAircraftOnOneCallsignIsAmbiguousAndNeverGuessed() {
    TrackedFlights t = of("DL1324");
    t.observe(
        Arrays.asList(
            ac("aaaaaa", "DAL1324", false, 10000, 40, -80),
            ac("bbbbbb", "DAL1324", false, 9000, 30, -90)),
        NOW);
    assertEquals(State.AMBIGUOUS, t.all().get(0).state);
    assertNull(t.all().get(0).hex);
    assertTrue(t.ranked().isEmpty());
  }

  @Test
  void aSightingBeforeTheWindowIsIgnored() {
    TrackedFlights t = of("DL1324 · 2026-12-05");
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    assertEquals(State.WAITING, t.all().get(0).state);
  }

  @Test
  void afterLockingOnlyThatHexCounts() {
    TrackedFlights t = of("DL1324");
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    t.observe(List.of(ac("bbbbbb", "DAL1324", false, 9000, 30, -90)), NOW + MIN);
    assertEquals("aaaaaa", t.all().get(0).hex);
    assertEquals(40, t.all().get(0).last.lat, 0);
  }

  @Test
  void silenceDimsThenLandingOnTheGroundEndsItAndItLingersThenGoes() {
    TrackedFlights t = of("DL1324");
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    t.tick(NOW + 5 * MIN);
    assertEquals(State.LOST, t.all().get(0).state);
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 9000, 39, -81)), NOW + 6 * MIN);
    assertEquals(State.AIRBORNE, t.all().get(0).state);
    t.observe(List.of(ac("aaaaaa", "DAL1324", true, Double.NaN, 39, -81)), NOW + 20 * MIN);
    assertEquals(State.LANDED, t.all().get(0).state);
    t.tick(NOW + 49 * MIN);
    assertEquals(State.LANDED, t.all().get(0).state);
    t.tick(NOW + 51 * MIN);
    assertEquals(State.REMOVED, t.all().get(0).state);
  }

  @Test
  void aLandedFlightIsNotTakenOverByTheNextOneOnTheSameCallsign() {
    TrackedFlights t = of("DL1324");
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    t.observe(List.of(ac("aaaaaa", "DAL1324", true, Double.NaN, 40, -80)), NOW + MIN);
    t.observe(List.of(ac("cccccc", "DAL1324", false, 5000, 41, -80)), NOW + 2 * MIN);
    assertEquals("aaaaaa", t.all().get(0).hex);
    assertEquals(State.LANDED, t.all().get(0).state);
  }

  @Test
  void lostLowAndNearTheDestinationCountsAsLanded() {
    TrackedFlights t = of("DL1324");
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 600, 42.2, -83.3)), NOW);
    t.setDestination(t.all().get(0), 42.21, -83.35);
    t.tick(NOW + 11 * MIN);
    assertEquals(State.LANDED, t.all().get(0).state);
  }

  @Test
  void lostHighStaysLostAndLowButFarFromTheDestinationStaysLost() {
    TrackedFlights t = of("DL1324");
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 42.2, -83.3)), NOW);
    t.tick(NOW + 30 * MIN);
    assertEquals(State.LOST, t.all().get(0).state);
    TrackedFlights u = of("DL1324");
    u.observe(List.of(ac("aaaaaa", "DAL1324", false, 600, 42.2, -83.3)), NOW);
    u.setDestination(u.all().get(0), 25.8, -80.3);
    u.tick(NOW + 30 * MIN);
    assertEquals(State.LOST, u.all().get(0).state);
  }

  @Test
  void waitingFlightsAreAskedForSlowlyAndLockedOnesByHex() {
    TrackedFlights t = of("DL1324");
    List<TrackedFlights.Poll> d = t.due(NOW);
    assertEquals("DAL1324", d.get(0).callsign);
    t.polled(d.get(0), NOW);
    assertTrue(t.due(NOW + 5 * MIN).isEmpty());
    assertEquals(1, t.due(NOW + 12 * MIN).size());
    t.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW + 12 * MIN);
    assertTrue(t.due(NOW + 13 * MIN).isEmpty()); // heard just now: no request
    d = t.due(NOW + 16 * MIN);
    assertEquals("aaaaaa", d.get(0).hex);
  }

  @Test
  void nothingIsAskedBeforeTheWindowOrAfterLanding() {
    TrackedFlights t = of("DL1324 · 2026-12-05");
    assertTrue(t.due(NOW).isEmpty());
    TrackedFlights u = of("DL1324");
    u.observe(List.of(ac("aaaaaa", "DAL1324", false, 10000, 40, -80)), NOW);
    u.observe(List.of(ac("aaaaaa", "DAL1324", true, Double.NaN, 40, -80)), NOW + MIN);
    assertTrue(u.due(NOW + 60 * MIN).isEmpty());
  }

  @Test
  void rankingPutsSoonestLandingFirstThenLostThenLandedThenWaiting() {
    TrackedFlights t = of("DL1\nDL2\nDL3\nDL4");
    t.observe(
        List.of(
            ac("a00001", "DAL1", false, 10000, 40, -80),
            ac("a00002", "DAL2", false, 10000, 40.5, -80),
            ac("a00003", "DAL3", true, Double.NaN, 40, -80)),
        NOW);
    // The second flight is closer to the same destination: lands sooner.
    t.setDestination(t.all().get(0), 41, -80);
    t.setDestination(t.all().get(1), 41, -80);
    t.observe(List.of(ac("a00003", "DAL3", false, 9000, 40, -80)), NOW);
    t.observe(List.of(ac("a00003", "DAL3", true, Double.NaN, 40, -80)), NOW + MIN);
    List<TrackedFlights.Flight> r = t.ranked();
    assertEquals("DAL2", r.get(0).entry.callsign);
    assertEquals("DAL1", r.get(1).entry.callsign);
    assertEquals("DAL3", r.get(2).entry.callsign);
    assertEquals(State.WAITING, r.get(3).state);
  }

  @Test
  void etaIsGreatCircleOverGroundSpeedAndHiddenWithoutOne() {
    Aircraft a = ac("a00001", "DAL1", false, 10000, 40, -80); // 230 m/s
    double s = Eta.seconds(a, 41, -80);
    assertEquals(111195 / 230.0, s, 5);
    assertTrue(Double.isNaN(Eta.seconds(a, Double.NaN, Double.NaN)));
    Aircraft slow = new Aircraft("x", "DAL1", null, null, null, 40, -80, 0, 10, 0, 0, 0, false);
    assertTrue(Double.isNaN(Eta.seconds(slow, 41, -80)));
  }
}

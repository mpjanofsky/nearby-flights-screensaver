package me.jxl.kiosk.plugins.flights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import me.jxl.kiosk.plugins.flights.enrich.Info;
import me.jxl.kiosk.plugins.flights.source.Aircraft;
import me.jxl.kiosk.plugins.flights.track.TrackEntries;
import me.jxl.kiosk.plugins.flights.track.TrackedFlights;
import org.junit.jupiter.api.Test;

class PayloadTrackedTest {
  static final long NOW = 1_796_310_000_000L;

  static TrackedFlights.Flight flight(String text) {
    return new TrackedFlights(TrackEntries.parse(text, NOW, 0).entries).all().get(0);
  }

  @Test
  void aWaitingFlightCarriesOnlyItsNameAndCallsign() {
    TrackedView v = new TrackedView(flight("DL1324 · Sam"), Info.EMPTY, false);
    assertEquals(
        "[{\"s\":\"w\",\"cs\":\"DAL1324\",\"nn\":\"Sam\"}]", PayloadEncoder.tf(List.of(v), NOW));
  }

  @Test
  void anAirborneFlightCarriesRouteDistanceProgressAndArrival() {
    TrackedFlights t = new TrackedFlights(TrackEntries.parse("DL1324", NOW, 0).entries);
    Aircraft a =
        new Aircraft("aaaaaa", "DAL1324", null, null, null, 40, -80, 10000, 230, 0, 0, 0, false);
    t.observe(List.of(a), NOW);
    TrackedFlights.Flight f = t.all().get(0);
    t.setDestination(f, 41, -80); // 111 km ahead
    Info info = new Info(null, null, null, null, "AAA", "BBB", 39, -80, 41, -80); // 222 km route
    String j = PayloadEncoder.tf(List.of(new TrackedView(f, info, true)), NOW);
    assertTrue(
        j.startsWith(
            "[{\"s\":\"a\",\"cs\":\"DAL1324\",\"id\":\"aaaaaa\",\"o\":\"AAA\",\"d\":\"BBB\""),
        j);
    assertTrue(
        j.contains("\"ta\":111195") && j.contains("\"pg\":0.5") && j.contains("\"ia\":true"), j);
    assertTrue(j.contains("\"te\":" + (NOW + Math.round(111195 / 230.0 * 1000))), j);
  }

  @Test
  void noTfKeyWhenNothingIsTracked() {
    String j =
        PayloadEncoder.encode(
            List.of(),
            PipelineTest.CFG,
            new PayloadEncoder.Health(1, false, "local"),
            NOW,
            NOW,
            null,
            List.of(),
            null,
            List.of());
    assertTrue(!j.contains("\"tf\""), j);
  }
}

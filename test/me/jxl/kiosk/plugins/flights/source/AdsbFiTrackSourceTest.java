package me.jxl.kiosk.plugins.flights.source;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AdsbFiTrackSourceTest {
  // Shape seen from adsb.fi on 2026-12-03; position far from any home.
  static final String BODY =
      "{\"now\":1796312298000,\"total\":1,\"aircraft\":[{\"hex\":\"aa73b9\",\"flight\":\"UAL224 "
          + " \",\"r\":\"N77261\",\"t\":\"B39M\",\"alt_baro\":36000,\"gs\":450.2,\"track\":270.0,"
          + "\"lat\":42.14,\"lon\":-89.63,\"seen_pos\":1.2}]}";

  @Test
  void parsesAnAircraftAnywhereInTheWorld() throws Exception {
    List<Aircraft> l = ReadsbJsonSource.parseAll(BODY);
    assertEquals(1, l.size());
    assertEquals("UAL224", l.get(0).callsign);
    assertEquals(36000 * 0.3048, l.get(0).altitudeM, 0.01);
    assertTrue(!l.get(0).onGround);
  }

  @Test
  void emptyAnswerIsAnEmptyList() throws Exception {
    assertTrue(ReadsbJsonSource.parseAll("{\"now\":1,\"total\":0,\"aircraft\":[]}").isEmpty());
  }

  @Test
  void badInputNeverReachesTheUrl() {
    AdsbFiTrackSource s = new AdsbFiTrackSource("test", new NetCooldown());
    assertThrows(SourceException.class, () -> s.byCallsign("../x"));
    assertThrows(SourceException.class, () -> s.byHex("zzzzzz"));
  }
}

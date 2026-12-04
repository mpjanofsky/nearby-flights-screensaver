// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.nativeview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

class TrackedTextTest {
  private static Model fixture() throws Exception {
    String json =
        new String(Files.readAllBytes(Paths.get("fixtures/payload/tracked.json")), "UTF-8");
    Model m = Model.parse(json, 0);
    m.clock = "24";
    return m;
  }

  @Test
  void parsesTf() throws Exception {
    Model m = fixture();
    assertEquals(2, m.tf.size());
    Model.Tracked a = m.tf.get(0);
    assertEquals('a', a.state);
    assertEquals("DAL1324", TrackedText.name(a));
    assertEquals("Sam", TrackedText.nickname(a));
    assertEquals("DTW → LAX", TrackedText.route(a));
    assertEquals(0.42, TrackedText.progress(a), 1e-9);
    assertEquals("DAL843", TrackedText.name(m.tf.get(1)));
    assertEquals(1.0, TrackedText.progress(m.tf.get(1)), 1e-9);
  }

  @Test
  void countdownFollowsTheWallClock() throws Exception {
    Model m = fixture();
    Model.Tracked a = m.tf.get(0);
    long te = a.te;
    assertEquals("Sam", TrackedText.main(a, m, te - 130 * 60000L).split(" · ")[0]);
    assertEquals("lands in 2h 10m", TrackedText.main(a, m, te - 130 * 60000L).split(" · ")[1]);
    assertEquals("lands in 45 min", TrackedText.main(a, m, te - 45 * 60000L).split(" · ")[1]);
    assertTrue(TrackedText.main(a, m, te).startsWith("Sam · Landing soon · "));
    assertTrue(TrackedText.main(a, m, te).endsWith("est."));
    assertEquals("lands in 5 min", TrackedText.main(a, m, te - 5 * 60000L).split(" · ")[1]);
    assertTrue(
        TrackedText.slim(a, m, te - 60000L).startsWith("DAL1324 · Sam · DTW → LAX · lands "));
  }

  @Test
  void statesAreLabelled() throws Exception {
    Model m = fixture();
    Model.Tracked x = m.tf.get(1);
    assertTrue(TrackedText.main(x, m, 0).startsWith("LANDED at DTW "));
    assertTrue(TrackedText.slim(x, m, 0).contains("DAL843 · MCO → DTW · LANDED"));
    Model.Tracked l = new Model.Tracked();
    l.state = 'l';
    l.ls = 600;
    assertEquals("Last seen 12 min ago", TrackedText.main(l, m, m.gen + 120000L));
    l.te = m.gen + 3600000L;
    assertTrue(TrackedText.main(l, m, m.gen).contains(" · est. "));
    assertFalse(TrackedText.main(l, m, m.gen).contains("lands in"));
    l.ls = -1;
    l.te = -1;
    assertEquals("Out of coverage", TrackedText.main(l, m, m.gen));
    Model.Tracked w = new Model.Tracked();
    w.cs = "DL1";
    assertEquals("Not seen yet", TrackedText.main(w, m, 0));
    assertNull(TrackedText.route(w));
    assertEquals("In the air", TrackedText.main(airborneNoEstimate(), m, 0));
  }

  @Test
  void aHalfKnownRouteIsWordedNotLeftHanging() throws Exception {
    Model m = fixture();
    Model.Tracked t = airborneNoEstimate();
    t.cs = "SWA3614";
    t.o = "PIT";
    assertEquals("From PIT", TrackedText.route(t));
    // the second flight's footer line says where it is even with no estimate
    assertEquals("SWA3614 · From PIT · in the air", TrackedText.slim(t, m, 0));
    t.o = null;
    t.d = "TPA";
    assertEquals("To TPA", TrackedText.route(t));
  }

  private static Model.Tracked airborneNoEstimate() {
    Model.Tracked t = new Model.Tracked();
    t.state = 'a';
    return t;
  }
}

// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.nativeview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

class SceneFeaturedTest {
  private static Model fixture() throws Exception {
    String json =
        new String(Files.readAllBytes(Paths.get("fixtures/payload/tracked.json")), "UTF-8");
    return Model.parse(json, 0);
  }

  @Test
  void aFollowedFlightOutOfRangeLeavesNoFeaturedAircraft() throws Exception {
    Model m = fixture();
    m.tf.get(0).id = null; // out of range: no aircraft in the list is the followed one
    assertNull(Scene.featuredFor(m));
  }

  @Test
  void aFollowedFlightInRangeKeepsTheRing() throws Exception {
    Model m = fixture();
    m.tf.get(0).id = m.featuredId().toUpperCase();
    assertEquals(m.featuredId(), Scene.featuredFor(m));
  }

  @Test
  void withNothingFollowedTheFeaturedAircraftIsUnchanged() throws Exception {
    Model m = fixture();
    m.tf.clear();
    assertEquals(m.featuredId(), Scene.featuredFor(m));
  }
}

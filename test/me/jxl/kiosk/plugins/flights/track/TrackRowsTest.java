// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TrackRowsTest {
  // 2026-12-04 15:00 UTC, device at UTC
  private static final long NOW = 1_796_396_400_000L;

  static Map<String, Object> row(String flight, String date, String name) {
    Map<String, Object> r = new HashMap<>();
    r.put("flight", flight);
    r.put("date", date);
    r.put("name", name);
    r.put("status", "");
    return r;
  }

  @Test
  void anEmptyDateIsPinnedToToday() {
    List<Map<String, Object>> in = new ArrayList<>();
    in.add(row("DL843", "", "Mia"));
    in.add(row("DL1324", "2026-12-06", ""));
    in.get(0).put("day", "Today"); // left over from an earlier build
    List<Map<String, Object>> out = TrackRows.resolve(in, NOW, 0);
    assertEquals("2026-12-04", out.get(0).get("date"));
    assertFalse(out.get(0).containsKey("day"));
    assertEquals("2026-12-06", out.get(1).get("date")); // a chosen date stays
    assertEquals("", in.get(0).get("date")); // the input is untouched
  }

  @Test
  void theDatePickerOffersFourteenDaysTodayFirst() {
    String[][] c = TrackRows.dayChoices(NOW, 0);
    assertEquals(14, c[0].length);
    assertEquals("2026-12-04", c[0][0]);
    assertEquals("Today", c[1][0]);
    assertEquals("Tomorrow", c[1][1]);
    assertEquals("Sun, Dec 6", c[1][2]);
    assertEquals("2026-12-17", c[0][13]);
  }

  @Test
  void rowsBecomeTheTextTheParserTakes() {
    List<Map<String, Object>> rows = new ArrayList<>();
    rows.add(row("DL843", "2026-12-05", "Mia"));
    rows.add(row("", "", "empty row"));
    rows.add(row("DL1324", "", ""));
    String text = TrackRows.toText(rows);
    assertEquals("DL843 · 2026-12-05 · Mia\nDL1324", text);
    TrackEntries.Result r = TrackEntries.parse(text, NOW, 0);
    assertEquals(2, r.entries.size());
    assertEquals("Mia", r.entries.get(0).nickname);
  }

  @Test
  void statusSaysCheckingWhenTheLookupFailedNotNotFound() {
    Map<String, Object> r = row("DL843", "2026-12-04", "Mia");
    TrackEntry e = TrackEntries.parse(TrackRows.line(r), NOW, 0).entries.get(0);
    assertEquals("Mia DL843: checking…", TrackRows.status(r, null, null, true, e));
    assertTrue(TrackRows.status(r, null, null, false, e).contains("no route on file"));
    assertTrue(TrackRows.status(r, null, null, false, e).contains("EDV5039"));
    assertEquals(
        "Mia DL843: ATL → LGA, waiting for it to fly",
        TrackRows.status(r, null, "ATL → LGA", false, e));
  }

  @Test
  void rowsExpireAfterLandingOrWhenTheirDayIsOver() {
    TrackEntry e = TrackEntries.parse("DL843 · 2026-12-04", NOW, 0).entries.get(0);
    long landed = NOW;
    TrackRows.Seen s = new TrackRows.Seen(TrackedFlights.State.LANDED, landed);
    assertFalse(TrackRows.expired(s, e, landed + 3_600_000L));
    assertTrue(TrackRows.expired(s, e, landed + 7 * 3_600_000L));
    // never seen: kept through its window (next day 06:00 local), then gone
    assertFalse(TrackRows.expired(null, e, e.windowEndMs - 1));
    assertTrue(TrackRows.expired(null, e, e.windowEndMs + 1));
    // in the air: never expires
    assertFalse(
        TrackRows.expired(
            new TrackRows.Seen(TrackedFlights.State.AIRBORNE, 0), e, e.windowEndMs + 1));
  }

  @Test
  void syncPinsDatesOnceAndSettlesWithASummary() {
    List<Map<String, Object>> writes = new ArrayList<>();
    RowSync sync = new RowSync(cs -> "ATL → LGA", v -> writes.add(v), () -> NOW, () -> 0L);
    List<Map<String, Object>> rows = new ArrayList<>();
    rows.add(row("DL843", "", "Mia"));
    sync.set(rows, null);
    sync.refresh();
    assertEquals(1, writes.size());
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> written =
        (List<Map<String, Object>>) writes.get(0).get("trackedList");
    assertEquals("2026-12-04", written.get(0).get("date"));
    assertFalse(written.get(0).containsKey("status"));
    assertEquals("Mia DL843: ATL → LGA, waiting for it to fly", sync.summary());
    // the settings echo of our own write: nothing more to say
    sync.set(written, null);
    sync.refresh();
    assertEquals(1, writes.size());
  }

  @Test
  void aFailedLookupIsNeverCalledNotFound() {
    List<Map<String, Object>> writes = new ArrayList<>();
    RowSync sync =
        new RowSync(
            cs -> {
              throw new IOException("offline");
            },
            v -> writes.add(v),
            () -> NOW,
            () -> 0L);
    List<Map<String, Object>> rows = new ArrayList<>();
    rows.add(row("DL843", "", "Mia"));
    sync.set(rows, null);
    sync.refresh();
    assertEquals("Mia DL843: checking…", sync.summary());
  }
}

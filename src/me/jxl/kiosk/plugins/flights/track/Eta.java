// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import me.jxl.kiosk.plugins.flights.Geo;
import me.jxl.kiosk.plugins.flights.source.Aircraft;

/** Time to land: remaining great circle to the destination over ground speed. An estimate. */
public final class Eta {
  /** Below this ground speed the aircraft is taxiing or hovering and a time would be nonsense. */
  static final double MIN_SPEED_MS = 60;

  private Eta() {}

  /** Seconds, or NaN when the destination, position or speed is missing (the row hides it). */
  public static double seconds(Aircraft a, double destLat, double destLon) {
    if (a == null || Double.isNaN(destLat) || Double.isNaN(destLon)) return Double.NaN;
    if (Double.isNaN(a.groundSpeedMs) || a.groundSpeedMs < MIN_SPEED_MS) return Double.NaN;
    return Geo.distanceM(a.lat, a.lon, destLat, destLon) / a.groundSpeedMs;
  }

  /** Metres left to the destination, or NaN. */
  public static double distanceM(Aircraft a, double destLat, double destLon) {
    if (a == null || Double.isNaN(destLat) || Double.isNaN(destLon)) return Double.NaN;
    return Geo.distanceM(a.lat, a.lon, destLat, destLon);
  }
}

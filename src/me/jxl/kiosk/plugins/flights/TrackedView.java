// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights;

import me.jxl.kiosk.plugins.flights.enrich.Info;
import me.jxl.kiosk.plugins.flights.track.TrackedFlights;

/**
 * A tracked flight as the payload shows it: its state, the route we know, and whether it is in
 * range.
 */
final class TrackedView {
  final TrackedFlights.Flight flight;
  final Info info;
  final boolean inRange;

  TrackedView(TrackedFlights.Flight flight, Info info, boolean inRange) {
    this.flight = flight;
    this.info = info;
    this.inRange = inRange;
  }
}

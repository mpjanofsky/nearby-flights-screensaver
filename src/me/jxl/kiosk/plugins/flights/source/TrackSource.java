// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.source;

import java.util.List;

/**
 * Finds a named aircraft anywhere, for tracked flights. Swappable by configuration and listed in
 * docs/DATA-SOURCES.md. Requests carry only a callsign or hex, never a location. An empty list
 * means "not seen transmitting"; failures throw.
 */
public interface TrackSource {
  String id();

  /** Aircraft currently using this callsign (the same number can repeat on a day). */
  List<Aircraft> byCallsign(String callsign) throws SourceException;

  /** The aircraft with this hex code, empty when it is not transmitting. */
  List<Aircraft> byHex(String hex) throws SourceException;
}

// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import java.util.HashMap;
import java.util.Map;

/**
 * IATA two-character airline designator to ICAO three-letter callsign prefix, for the airlines
 * already in {@code Airlines} only (a test keeps the two in step). Public designators, written by
 * us from public facts (docs/DATA-SOURCES.md); no data file, no network.
 *
 * <p>Known limit: a marketing flight number flown by a regional partner flies under the operator's
 * callsign (a DL number can fly as EDV or SKW). No table can map that, so the person enters the
 * operator's callsign instead.
 */
public final class IataCodes {
  private static final Map<String, String> TO_ICAO = new HashMap<>();
  private static final Map<String, String> TO_IATA = new HashMap<>();

  static {
    String[] t = {
      "DL", "DAL", "AA", "AAL", "UA", "UAL", "WN", "SWA", "B6", "JBU", "AS", "ASA", "NK", "NKS",
      "F9", "FFT", "G4", "AAY", "HA", "HAL", "OO", "SKW", "YX", "RPA", "MQ", "ENY", "OH", "PDT",
      "9E", "EDV", "YV", "ASH", "CP", "CPZ", "G7", "GJS", "QX", "QXE", "ZW", "AWI", "FX", "FDX",
      "5X", "UPS", "BA", "BAW", "LH", "DLH", "AF", "AFR", "KL", "KLM", "EK", "UAE", "QF", "QFA",
      "AC", "ACA", "WS", "WJA", "AM", "AMX", "Y4", "VOI", "JL", "JAL", "NH", "ANA", "SQ", "SIA",
      "CX", "CPA", "KE", "KAL", "TK", "THY", "AV", "AVA", "AD", "AZU", "G3", "GLO", "FI", "ICE",
      "SY", "SCX", "XP", "VXP", "MX", "MXY", "TS", "TSC", "EI", "EIN", "SK", "SAS", "IB", "IBE",
      "UX", "AEA", "TP", "TAP", "LX", "SWR", "OS", "AUA", "SN", "BEL", "AY", "FIN", "LO", "LOT",
      "DY", "NAX", "EY", "ETD", "QR", "QTR", "LY", "ELY", "ET", "ETH", "AR", "ARG", "WK", "EDW",
      "5Y", "GTI",
    };
    for (int i = 0; i < t.length; i += 2) {
      TO_ICAO.put(t[i], t[i + 1]);
      TO_IATA.put(t[i + 1], t[i]);
    }
  }

  private IataCodes() {}

  /** ICAO prefix for an IATA designator, or null when it is not in the table. */
  public static String icao(String iata) {
    return iata == null ? null : TO_ICAO.get(iata);
  }

  /** IATA designator for an ICAO prefix (for display), or null. */
  public static String iata(String icao) {
    return icao == null ? null : TO_IATA.get(icao);
  }

  static java.util.Set<String> icaoPrefixes() {
    return TO_IATA.keySet();
  }
}

// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.source;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * adsb.fi's open data API (https://github.com/adsbfi/opendata): personal, non-commercial use, 1
 * request per second, no daily cap (docs/DATA-SOURCES.md). Answers use the readsb shape, so they go
 * through the same parser as the position feeds. Two measured facts shape this class: single
 * callsign and hex lookups usually answer in well under a second, but a call can take 5 to 30 s, so
 * the timeout is long and the caller must run it off the main thread; and the batch
 * (`/v2/icao/h1,h2`) was the slowest, so each flight gets its own request.
 */
public final class AdsbFiTrackSource implements TrackSource {
  private static final String BASE = "https://opendata.adsb.fi/api/v2/";
  private static final int TIMEOUT_MS = 35_000, MAX_BODY_BYTES = 1024 * 1024;
  static final long MIN_GAP_MS = 1_100; // the public limit is 1 request per second
  private static final Pattern CALLSIGN = Pattern.compile("^[A-Z0-9]{3,8}$");
  private static final Pattern HEX = Pattern.compile("^[0-9a-fA-F]{6}$");

  private final String userAgent;
  private final NetCooldown cooldown;
  private long lastRequestMs;

  /** The cooldown is this service's own: an adsb.lol 429 says nothing about adsb.fi. */
  public AdsbFiTrackSource(String userAgent, NetCooldown cooldown) {
    this.userAgent = userAgent;
    this.cooldown = cooldown;
  }

  @Override
  public String id() {
    return "adsb.fi";
  }

  @Override
  public List<Aircraft> byCallsign(String callsign) throws SourceException {
    if (callsign == null || !CALLSIGN.matcher(callsign).matches()) {
      throw new SourceException("not a callsign");
    }
    return ReadsbJsonSource.parseAll(get(BASE + "callsign/" + callsign));
  }

  @Override
  public List<Aircraft> byHex(String hex) throws SourceException {
    if (hex == null || !HEX.matcher(hex).matches()) throw new SourceException("not a hex code");
    return ReadsbJsonSource.parseAll(get(BASE + "hex/" + hex.toLowerCase(java.util.Locale.ROOT)));
  }

  private synchronized String get(String url) throws SourceException {
    int left = cooldown.remainingS();
    if (left > 0) throw new SourceException("adsb.fi paused (rate limited)", null, left);
    long wait = lastRequestMs + MIN_GAP_MS - System.currentTimeMillis();
    if (wait > 0) {
      try {
        Thread.sleep(wait);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new SourceException("adsb.fi lookup interrupted");
      }
    }
    lastRequestMs = System.currentTimeMillis();
    HttpURLConnection c = null;
    try {
      c = (HttpURLConnection) new URL(url).openConnection();
      c.setConnectTimeout(TIMEOUT_MS);
      c.setReadTimeout(TIMEOUT_MS);
      c.setRequestProperty("User-Agent", userAgent);
      c.setRequestProperty("Accept", "application/json");
      int code = c.getResponseCode();
      if (code != 200) {
        int retry = ReadsbJsonSource.parseRetryAfter(c.getHeaderField("Retry-After"));
        if (code == 429 || code == 503) cooldown.trip(retry);
        throw new SourceException("adsb.fi answered HTTP " + code, null, retry);
      }
      try (InputStream in = c.getInputStream()) {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        for (int n; (n = in.read(chunk)) > 0; ) {
          buf.write(chunk, 0, n);
          if (buf.size() > MAX_BODY_BYTES) throw new SourceException("adsb.fi response too large");
        }
        cooldown.ok();
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
      }
    } catch (IOException e) {
      // Class name only, like the position sources: messages can embed the request URL.
      throw new SourceException(
          "adsb.fi unreachable (" + e.getClass().getSimpleName() + ")", null, 0);
    } finally {
      if (c != null) c.disconnect();
    }
  }
}

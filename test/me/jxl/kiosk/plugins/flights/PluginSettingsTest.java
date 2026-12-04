package me.jxl.kiosk.plugins.flights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PluginSettingsTest {
  static Map<String, Object> ok() {
    Map<String, Object> m = new HashMap<>();
    m.put("homeLat", "27.5");
    m.put("homeLon", "-82.5");
    m.put("primarySource", "adsb.lol");
    m.put("fallbackSource", "None");
    return m;
  }

  private static java.util.List<Tracked> oneRow() {
    return new Selector()
        .select(
            PipelineTest.fetch(1000, PipelineTest.ac("a", "DAL100", null, "A3", 0.01, 0, false)),
            PipelineTest.CFG);
  }

  @Test
  void defaultsAndUnits() {
    PluginSettings s = PluginSettings.parse(ok());
    assertNull(s.error);
    assertEquals(15 * 1852.0, s.config.radiusM, 1e-6);
    assertEquals("av", s.config.units);
    assertEquals(4, s.config.maxRows);
    assertEquals(10_000, s.refreshMs);
    Map<String, Object> m = ok();
    m.put("units", "Metric");
    m.put("radiusNm", 99.0);
    m.put("refreshSec", 1.0);
    s = PluginSettings.parse(m);
    assertEquals("met", s.config.units);
    assertEquals(50 * 1852.0, s.config.radiusM, 1e-6); // clamped
    assertEquals(5_000, s.refreshMs);
  }

  @Test
  void missingOrBadHomeIsAnErrorThatDoesNotEchoTheValue() {
    Map<String, Object> m = ok();
    m.put("homeLat", "27.5abc");
    assertNotNull(PluginSettings.parse(m).error);
    assertFalse(PluginSettings.parse(m).error.contains("27.5"));
    m.put("homeLat", "95");
    assertNotNull(PluginSettings.parse(m).error);
    m.put("homeLat", "0");
    m.put("homeLon", "0");
    assertNotNull(PluginSettings.parse(m).error); // unset default
    assertNotNull(PluginSettings.parse(new HashMap<String, Object>()).error);
  }

  @Test
  void localWithoutAUrlFallsBackToAdsbLolAloneOrErrors() {
    Map<String, Object> m = ok();
    m.put("primarySource", "Local feed");
    m.put("fallbackSource", "adsb.lol");
    PluginSettings s = PluginSettings.parse(m);
    assertNull(s.error);
    assertEquals("adsb.lol", s.primary);
    assertEquals("None", s.fallback);
    m.put("fallbackSource", "None");
    assertTrue(PluginSettings.parse(m).error.contains("local feed URL"));
    m.put("localUrl", "http://host:8080/data/aircraft.json");
    m.put("fallbackSource", "adsb.lol");
    s = PluginSettings.parse(m);
    assertEquals("Local feed", s.primary);
    assertEquals("adsb.lol", s.fallback);
  }

  @Test
  void mergedPrimaryHasNoFallbackAndNeedsALocalUrlElseRunsOnAdsbLol() {
    Map<String, Object> m = ok();
    m.put("primarySource", "Local + adsb.lol");
    m.put("fallbackSource", "adsb.lol");
    m.put("localUrl", "http://host:8080/data/aircraft.json");
    PluginSettings s = PluginSettings.parse(m);
    assertNull(s.error);
    assertEquals("Local + adsb.lol", s.primary);
    assertEquals("None", s.fallback);
    m.put("localUrl", "");
    s = PluginSettings.parse(m);
    assertNull(s.error);
    assertEquals("adsb.lol", s.primary);
    assertEquals("None", s.fallback);
  }

  @Test
  void identicalPrimaryAndFallbackCollapse() {
    Map<String, Object> m = ok();
    m.put("fallbackSource", "adsb.lol");
    assertEquals("None", PluginSettings.parse(m).fallback);
  }

  @Test
  void widenSettingsParseAndClamp() {
    Map<String, Object> m = ok();
    m.put("widenMode", "Soft");
    m.put("maxRadiusNm", 999.0);
    PluginSettings s = PluginSettings.parse(m);
    assertEquals(Config.Widen.SOFT, s.config.widen);
    assertEquals(250 * 1852.0, s.config.maxRadiusM, 1e-6);
    assertEquals(Config.Widen.HARD, PluginSettings.parse(ok()).config.widen);
  }

  @Test
  void aSettingsMessagePayloadMatchesTheGoldenFixture() throws Exception {
    org.json.JSONObject m =
        new org.json.JSONObject(PayloadEncoder.message("Set your home latitude and longitude", 1L));
    org.json.JSONObject g =
        new org.json.JSONObject(
            new String(
                java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("fixtures/payload/settings-error.json")),
                "UTF-8"));
    for (String k : new String[] {"v", "st", "src", "r", "u", "msg"}) {
      org.junit.jupiter.api.Assertions.assertEquals(g.get(k), m.get(k), k);
    }
    org.junit.jupiter.api.Assertions.assertEquals(0, m.getJSONArray("ac").length());
  }

  @Test
  void clockFormatReachesThePayloadAndSurvivesWidening() throws Exception {
    Map<String, Object> m = ok();
    for (String label : new String[] {"12 hour", "24 hour"}) {
      m.put("clockFormat", label);
      Config c = PluginSettings.parse(m).config.withRadius(60 * 1852.0);
      org.json.JSONObject p =
          new org.json.JSONObject(
              PayloadEncoder.encode(
                  java.util.Collections.emptyList(),
                  c,
                  new PayloadEncoder.Health(0, false, "local"),
                  1,
                  1));
      assertEquals(label.substring(0, 2), p.getString("clock"));
    }
    for (String label : new String[] {"Device default", "unknown"}) {
      m.put("clockFormat", label);
      Config c = PluginSettings.parse(m).config;
      assertFalse(
          new org.json.JSONObject(
                  PayloadEncoder.encode(
                      java.util.Collections.emptyList(),
                      c,
                      new PayloadEncoder.Health(0, false, "local"),
                      1,
                      1))
              .has("clock"));
    }
  }

  @Test
  void textSizeAndFeatureHoldAreClampedAndTextSizeReachesThePayload() throws Exception {
    Map<String, Object> m = ok();
    assertEquals(100, PluginSettings.parse(m).config.textPercent);
    assertEquals(90, PluginSettings.parse(m).config.featureHoldSec);
    m.put("textSize", 500);
    m.put("featureHoldSec", 1);
    Config c = PluginSettings.parse(m).config;
    assertEquals(125, c.textPercent);
    assertEquals(10, c.featureHoldSec);
    m.put("textSize", 115);
    Config w = PluginSettings.parse(m).config.withRadius(60 * 1852.0);
    assertEquals(115, w.textPercent);
    String json =
        PayloadEncoder.encode(
            java.util.Collections.emptyList(),
            w,
            new PayloadEncoder.Health(0, false, "local"),
            1,
            1);
    assertEquals(115, new org.json.JSONObject(json).getInt("ts"));
    m.put("maxRows", 2);
    assertEquals(
        2,
        new org.json.JSONObject(
                PayloadEncoder.encode(
                    java.util.Collections.emptyList(),
                    PluginSettings.parse(m).config,
                    new PayloadEncoder.Health(0, false, "local"),
                    1,
                    1))
            .getInt("mr"));
    m.put("textSize", 100);
    assertFalse(
        new org.json.JSONObject(
                PayloadEncoder.encode(
                    java.util.Collections.emptyList(),
                    PluginSettings.parse(m).config,
                    new PayloadEncoder.Health(0, false, "local"),
                    1,
                    1))
            .has("ts"));
  }

  @Test
  void radarPositionDefaultsToUnderTheBandAndOnlyBottomReachesThePayload() throws Exception {
    Map<String, Object> m = ok();
    assertFalse(PluginSettings.parse(m).config.radarBottom);
    assertFalse(encode(PluginSettings.parse(m).config).has("rp"));
    m.put("radarPosition", "Bottom");
    Config c = PluginSettings.parse(m).config.withRadius(60 * 1852.0);
    assertTrue(c.radarBottom);
    assertEquals("b", encode(c).getString("rp"));
    m.put("radarPosition", "nonsense");
    assertFalse(PluginSettings.parse(m).config.radarBottom);
  }

  @Test
  void cityNamesDefaultToOffAndOnlyTheOnSettingSendsThem() throws Exception {
    Map<String, Object> m = ok();
    assertFalse(PluginSettings.parse(m).config.cityNames);
    m.put("cityNames", true);
    Config c = PluginSettings.parse(m).config;
    assertTrue(c.cityNames);
    assertTrue(c.withRadius(60 * 1852.0).cityNames);
    java.util.List<Tracked> rows = oneRow();
    Tracked t =
        rows.get(0)
            .withInfo(
                new me.jxl.kiosk.plugins.flights.enrich.Info(null, null, null, null, "LGW", "AGP"));
    String on = payload(c, t), off = payload(PluginSettings.parse(ok()).config, t);
    org.json.JSONObject a = new org.json.JSONObject(on).getJSONArray("ac").getJSONObject(0);
    assertEquals("London", a.getString("oc"));
    assertEquals("M\u00e1laga", a.getString("dc"));
    assertEquals("LGW", a.getString("o")); // the codes stay: the renderer falls back to them
    assertFalse(new org.json.JSONObject(off).getJSONArray("ac").getJSONObject(0).has("oc"));
  }

  private static String payload(Config c, Tracked t) {
    return PayloadEncoder.encode(
        java.util.Collections.singletonList(t),
        c,
        new PayloadEncoder.Health(0, false, "local"),
        1,
        1,
        null);
  }

  private static org.json.JSONObject encode(Config c) {
    return new org.json.JSONObject(
        PayloadEncoder.encode(
            java.util.Collections.emptyList(),
            c,
            new PayloadEncoder.Health(0, false, "local"),
            1,
            1));
  }

  @Test
  void weatherIsOffUnlessSwitchedOnWithAWeatherEntity() {
    assertEquals("", PluginSettings.parse(ok()).weatherEntity);
    Map<String, Object> m = ok();
    m.put("weatherEntity", "weather.openweathermap"); // chosen, but the switch is off
    assertEquals("", PluginSettings.parse(m).weatherEntity);
    assertNull(PluginSettings.parse(m).weatherProblem);
    m.put("showWeather", true);
    assertEquals("weather.openweathermap", PluginSettings.parse(m).weatherEntity);
    assertNull(PluginSettings.parse(m).weatherProblem);
  }

  @Test
  void weatherPiecesDefaultToTemperatureAndIconWithWordAndEachCanBeChanged() {
    Map<String, Object> m = ok();
    m.put("showWeather", true);
    m.put("weatherEntity", "weather.home");
    assertEquals("tci", PluginSettings.parse(m).weatherShow);
    m.put("weatherConditions", "Word only");
    assertEquals("tc", PluginSettings.parse(m).weatherShow);
    m.put("weatherConditions", "Icon only");
    m.put("weatherTemp", false);
    assertEquals("i", PluginSettings.parse(m).weatherShow);
    m.put("weatherConditions", "Something from another version");
    assertEquals("ci", PluginSettings.parse(m).weatherShow);
  }

  @Test
  void windIsOffByDefaultAndTheSelectAddsSpeedAndDirection() {
    Map<String, Object> m = ok();
    m.put("showWeather", true);
    m.put("weatherEntity", "weather.home");
    assertEquals("tci", PluginSettings.parse(m).weatherShow);
    m.put("weatherWind", "Speed");
    assertEquals("tciw", PluginSettings.parse(m).weatherShow);
    m.put("weatherWind", "Speed and direction");
    assertEquals("tciwd", PluginSettings.parse(m).weatherShow);
    m.put("weatherTemp", false);
    m.put("weatherConditions", "Off");
    assertEquals("wd", PluginSettings.parse(m).weatherShow); // wind alone is a line
    assertEquals("weather.home", PluginSettings.parse(m).weatherEntity);
  }

  @Test
  void weatherWithEveryPieceOffIsReportedNotFollowed() {
    Map<String, Object> m = ok();
    m.put("showWeather", true);
    m.put("weatherEntity", "weather.home");
    m.put("weatherTemp", false);
    m.put("weatherConditions", "Off");
    PluginSettings s = PluginSettings.parse(m);
    assertEquals("", s.weatherEntity);
    assertNotNull(s.weatherProblem);
    assertNull(s.error);
  }

  @Test
  void weatherOnWithoutAUsableEntityIsReportedNotFollowed() {
    Map<String, Object> m = ok();
    m.put("showWeather", true);
    PluginSettings s = PluginSettings.parse(m);
    assertEquals("", s.weatherEntity);
    assertNotNull(s.weatherProblem);
    m.put("weatherEntity", "sensor.outdoor_temperature");
    s = PluginSettings.parse(m);
    assertEquals("", s.weatherEntity);
    assertNotNull(s.weatherProblem);
    assertNull(s.error); // the flights still run
  }

  @Test
  void weatherEditsKeepTheEngineKey() {
    Map<String, Object> a = ok(), b = ok();
    b.put("showWeather", true);
    b.put("weatherEntity", "weather.home");
    b.put("weatherTemp", false);
    b.put("weatherConditions", "Off");
    b.put("weatherWind", "Speed");
    assertEquals(PluginSettings.engineKey(a), PluginSettings.engineKey(b));
    b.put("radiusNm", 20);
    assertFalse(PluginSettings.engineKey(a).equals(PluginSettings.engineKey(b)));
  }

  @Test
  void trackedListNeverNeedsANewEngine() {
    java.util.Map<String, Object> a = new java.util.HashMap<>(), b = new java.util.HashMap<>();
    a.put("homeLat", "40");
    b.putAll(a);
    java.util.Map<String, Object> row = new java.util.HashMap<>();
    row.put("flight", "DL1324");
    row.put("name", "Sam");
    b.put("trackedList", java.util.Collections.singletonList(row));
    assertEquals(PluginSettings.engineKey(a), PluginSettings.engineKey(b));
    assertEquals("Sam", PluginSettings.parse(b).trackedRows.get(0).get("name"));
  }
}

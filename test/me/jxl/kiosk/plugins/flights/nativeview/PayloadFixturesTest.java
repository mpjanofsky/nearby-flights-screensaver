package me.jxl.kiosk.plugins.flights.nativeview;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** The shared golden payloads (fixtures/payload) all parse in the view's model. */
class PayloadFixturesTest {
  @Test
  void everyGoldenFixtureParses() throws Exception {
    int n = 0;
    try (DirectoryStream<Path> files =
        Files.newDirectoryStream(Paths.get("fixtures/payload"), "*.json")) {
      for (Path f : files) {
        if (f.getFileName().toString().equals("index.json")) continue;
        String json = new String(Files.readAllBytes(f), "UTF-8");
        Model.parse(json, new JSONObject(json).getLong("gen"));
        n++;
      }
    }
    assertTrue(n > 10, "fixtures found");
  }
}

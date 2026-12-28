package com.horrortricks.peripheralfigure;

import static org.junit.jupiter.api.Assertions.*;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import org.junit.jupiter.api.Test;

class PeripheralFigureConfigUpgradeTest {
   @Test
   void configFilesFromOlderVersionsKeepTheirValues() {
      CommentedConfig config = TomlFormat.instance()
         .createParser()
         .parse("config_schema_version = 2\nenabled = false\nspawn_cooldown_ticks = 777\nmin_distance = 12.5\nhead_tilt_enabled = false\n");
      PeripheralFigureConfig.SPEC.correct(config);

      assertEquals(Boolean.FALSE, config.get("enabled"));
      assertEquals(777L, config.<Number>get("spawn_cooldown_ticks").longValue());
      assertEquals(12.5, config.<Double>get("min_distance"));
      assertEquals(Boolean.FALSE, config.get("head_tilt_enabled"));
      assertEquals(Boolean.TRUE, config.get("behind_you_enabled"));
      assertEquals(0.3, config.<Double>get("behind_you_chance"));
      assertEquals(Boolean.TRUE, config.get("your_face_enabled"));
      assertEquals(40, config.<Number>get("your_face_look_ticks").intValue());
      assertTrue(PeripheralFigureConfig.SPEC.isCorrect(config));
   }
}

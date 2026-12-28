package com.horrortricks.peripheralfigure;

import static org.junit.jupiter.api.Assertions.*;

import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import java.lang.reflect.Field;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class PeripheralFigureCoreTest {
   @Test
   void defaultsAcceptMoonlitNightLightLevelFour() {
      assertEquals(2, PeripheralFigureConfig.DEFAULT_MIN_LIGHT_LEVEL);
      assertEquals(1.5E-4, PeripheralFigureConfig.DEFAULT_SPAWN_CHANCE_PER_TICK, 1.0E-9);
      assertEquals(4800L, PeripheralFigureConfig.DEFAULT_SPAWN_COOLDOWN_TICKS);
      assertEquals(1.6, PeripheralFigureConfig.DEFAULT_ALONE_SPAWN_CHANCE_MULTIPLIER, 1.0E-9);

      assertTrue(PeripheralFigureEvents.isLightLevelAcceptable(4, PeripheralFigureConfig.DEFAULT_MIN_LIGHT_LEVEL));
      assertTrue(PeripheralFigureEvents.isLightLevelAcceptable(2, PeripheralFigureConfig.DEFAULT_MIN_LIGHT_LEVEL));
      assertFalse(PeripheralFigureEvents.isLightLevelAcceptable(1, PeripheralFigureConfig.DEFAULT_MIN_LIGHT_LEVEL));
   }

   @Test
   void failedSpawnUsesShortRetryNeverLongCooldown() {
      RandomSource random = RandomSource.create(777L);
      for (int i = 0; i < 200; i++) {
         long failedDelay = PeripheralFigureEvents.computeNextCooldownTicks(false, 4800L, random);
         assertTrue(
            failedDelay >= PeripheralFigureEvents.FAILED_SPAWN_RETRY_MIN_TICKS
               && failedDelay <= PeripheralFigureEvents.FAILED_SPAWN_RETRY_MAX_TICKS,
            "Unexpected failed-spawn retry delay: " + failedDelay
         );
      }

      long successDelay = PeripheralFigureEvents.computeNextCooldownTicks(true, 4800L, random);
      assertEquals(4800L, successDelay);
   }

   @Test
   void lightningSilhouetteUsesSynchedEntityDataAccessor() throws Exception {
      Field field = PeripheralFigureEntity.class.getField("DATA_LIGHTNING_SILHOUETTE");
      assertEquals(EntityDataAccessor.class, field.getType());
   }
}

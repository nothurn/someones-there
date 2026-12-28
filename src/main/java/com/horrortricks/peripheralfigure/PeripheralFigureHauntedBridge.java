package com.horrortricks.peripheralfigure;

import java.lang.reflect.Method;
import net.neoforged.fml.ModList;

public final class PeripheralFigureHauntedBridge {
   private static volatile boolean resolved;
   private static Method autoTriggerAllowedMethod;
   private static Method globalIntensityMethod;
   private static Method scaleIntervalTicksMethod;

   private PeripheralFigureHauntedBridge() {
   }

   public static boolean isAutoTriggerAllowed() {
      resolveIfNeeded();
      if (autoTriggerAllowedMethod == null) {
         return true;
      }

      try {
         Object result = autoTriggerAllowedMethod.invoke(null);
         return result instanceof Boolean bool ? bool : true;
      } catch (ReflectiveOperationException ignored) {
         return true;
      }
   }

   public static double getGlobalIntensity() {
      resolveIfNeeded();
      if (globalIntensityMethod == null) {
         return 1.0;
      }

      try {
         Object result = globalIntensityMethod.invoke(null);
         return result instanceof Number num ? Math.max(0.0, num.doubleValue()) : 1.0;
      } catch (ReflectiveOperationException ignored) {
         return 1.0;
      }
   }

   public static int scaleIntervalTicks(int baseTicks) {
      resolveIfNeeded();
      if (scaleIntervalTicksMethod == null) {
         return baseTicks;
      }

      try {
         Object result = scaleIntervalTicksMethod.invoke(null, baseTicks);
         return result instanceof Number num ? num.intValue() : baseTicks;
      } catch (ReflectiveOperationException ignored) {
         return baseTicks;
      }
   }

   private static void resolveIfNeeded() {
      if (resolved) {
         return;
      }

      resolved = true;
      if (!ModList.get().isLoaded("hauntedcore")) {
         return;
      }

      try {
         Class<?> configClass = Class.forName("com.horrortricks.hauntedcore.HauntedCoreConfig");
         autoTriggerAllowedMethod = configClass.getMethod("isAutoTriggerAllowed");
         globalIntensityMethod = configClass.getMethod("getGlobalIntensity");
         scaleIntervalTicksMethod = configClass.getMethod("scaleIntervalTicks", int.class);
      } catch (ReflectiveOperationException ignored) {
         autoTriggerAllowedMethod = null;
         globalIntensityMethod = null;
         scaleIntervalTicksMethod = null;
      }
   }
}

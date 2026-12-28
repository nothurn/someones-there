package com.horrortricks.peripheralfigure;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Answers like an installed Haunted Core would. */
public final class HauntedCoreStandIn {
   private static boolean allowed;
   private static double intensity;

   private HauntedCoreStandIn() {
   }

   public static boolean isAutoTriggerAllowed() {
      return allowed;
   }

   public static double getGlobalIntensity() {
      return intensity;
   }

   static void install(boolean allowed, double intensity) throws ReflectiveOperationException {
      HauntedCoreStandIn.allowed = allowed;
      HauntedCoreStandIn.intensity = intensity;
      set("autoTriggerAllowedMethod", HauntedCoreStandIn.class.getMethod("isAutoTriggerAllowed"));
      set("globalIntensityMethod", HauntedCoreStandIn.class.getMethod("getGlobalIntensity"));
   }

   static void remove() throws ReflectiveOperationException {
      set("autoTriggerAllowedMethod", null);
      set("globalIntensityMethod", null);
   }

   private static void set(String name, Method method) throws ReflectiveOperationException {
      Field field = PeripheralFigureHauntedBridge.class.getDeclaredField(name);
      field.setAccessible(true);
      field.set(null, method);
   }
}

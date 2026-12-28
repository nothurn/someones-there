package com.horrortricks.peripheralfigure;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;

/**
 * For other mods that want to announce him, such as the mine shaft of CraftBound OneBlock. They look this class and its methods up by name, so
 * neither may change.
 */
public final class PeripheralFigureApi {
   private static final double[] DISTANCES = {3.0, 2.5, 3.5, 2.0, 4.0};
   private static final int[] ANGLES = {0, 15, -15, 30, -30, 45, -45, 60, -60, 75, -75, 90, -90};

   private PeripheralFigureApi() {
   }

   /** Whether he could come to this player at all right now. */
   public static boolean mayCome(ServerPlayer player) {
      return PeripheralFigureConfig.ENABLED.get()
         && PeripheralFigureHauntedBridge.isAutoTriggerAllowed()
         && player.isAlive()
         && !player.isSpectator()
         && !isThere(player);
   }

   /** Whether he is with this player right now. */
   public static boolean isThere(ServerPlayer player) {
      return PeripheralFigureEvents.hasActiveFigure(player.serverLevel(), player.getUUID());
   }

   /** Puts him right behind the player, where he waits until the player turns around. Returns false if there is no room. */
   public static boolean standBehind(ServerPlayer player) {
      if (!mayCome(player)) {
         return false;
      }

      ServerLevel level = player.serverLevel();
      BlockPos place = findBehind(level, player);
      if (place == null || !PeripheralFigureEvents.spawnFigureAt(level, player, place, false, true, false, false)) {
         return false;
      }

      PeripheralFigureEvents.waitForPlayer(level, player.getUUID());
      return true;
   }

   /** A pause in ticks, longer or shorter depending on how much horror is wanted in Haunted Core. */
   public static int scalePause(int ticks) {
      return PeripheralFigureHauntedBridge.scaleIntervalTicks(ticks);
   }

   @Nullable
   private static BlockPos findBehind(ServerLevel level, ServerPlayer player) {
      // As straight behind the player as possible, the distance matters less.
      for (int angle : ANGLES) {
         for (double distance : DISTANCES) {
            double back = Math.toRadians(Mth.wrapDegrees(player.getYRot() + 180.0F + angle));
            double x = player.getX() - Math.sin(back) * distance;
            double z = player.getZ() + Math.cos(back) * distance;
            BlockPos place = PeripheralFigureEvents.findGroundedPos(level, BlockPos.containing(x, player.getY() + 0.5, z));
            if (place != null && Math.abs(place.getY() - player.getY()) <= 1.5 && PeripheralFigureEvents.hasLineOfSight(level, player.getEyePosition(), eyesAt(place))) {
               return place;
            }
         }
      }
      return null;
   }

   private static Vec3 eyesAt(BlockPos place) {
      return new Vec3(place.getX() + 0.5, place.getY() + PeripheralFigureEvents.FIGURE_EYE_HEIGHT, place.getZ() + 0.5);
   }
}

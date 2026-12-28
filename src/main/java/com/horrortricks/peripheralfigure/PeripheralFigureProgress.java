package com.horrortricks.peripheralfigure;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** What he remembers about each player. Saved with the player in the world and kept after death. */
final class PeripheralFigureProgress {
   static final String BEHIND_YOU_NEXT = "BehindYouNext";
   static final String YOUR_FACE_NEXT = "YourFaceNext";
   static final long LONG_PAUSE_FACTOR = 3L;
   private static final String ROOT_KEY = "peripheralfigure_progress";
   private static final String BEHIND_YOU_STEP = "BehindYouStep";

   private PeripheralFigureProgress() {
   }

   static int getBehindYouStep(ServerPlayer player) {
      return read(player).getInt(BEHIND_YOU_STEP);
   }

   static void setBehindYouStep(ServerPlayer player, int step) {
      CompoundTag data = read(player);
      data.putInt(BEHIND_YOU_STEP, step);
      write(player, data);
   }

   /** Whether the pause stored under this key is over. New players start with half a pause. */
   static boolean isPauseOver(ServerPlayer player, String key, long gameTime, long pause) {
      CompoundTag data = read(player);
      if (!data.contains(key)) {
         startPause(player, key, gameTime, pause / 2L);
      } else if (data.getLong(key) > PeripheralFigureEvents.safeFutureTick(gameTime, longPause(pause))) {
         // The pause was shortened in the config, so a longer one from before no longer counts.
         startPause(player, key, gameTime, pause);
      }

      return gameTime >= read(player).getLong(key);
   }

   static void startPause(ServerPlayer player, String key, long gameTime, long pause) {
      CompoundTag data = read(player);
      data.putLong(key, PeripheralFigureEvents.safeFutureTick(gameTime, pause));
      write(player, data);
   }

   static long longPause(long pause) {
      return pause > Long.MAX_VALUE / LONG_PAUSE_FACTOR ? Long.MAX_VALUE : pause * LONG_PAUSE_FACTOR;
   }

   private static CompoundTag read(ServerPlayer player) {
      return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(ROOT_KEY);
   }

   private static void write(ServerPlayer player, CompoundTag data) {
      CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
      persisted.put(ROOT_KEY, data);
      player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
   }
}

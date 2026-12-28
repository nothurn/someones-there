package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.network.BehindYouOfferPayload;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Behind You: in third person he sometimes stands behind the player, and nowhere else. The server decides when he may
 * and how close he is by now, the player's own game does the rest (see BehindYouClient).
 */
@EventBusSubscriber(modid = "peripheralfigure")
public final class PeripheralFigureBehindYou {
   /** How many times he comes closer until he stands right behind the player. */
   public static final int STEPS = 6;
   private static final int CHECK_INTERVAL_TICKS = 20;
   private static final Map<UUID, BehindYouOfferPayload> SENT_OFFERS = new HashMap<>();
   private static final Set<UUID> FORCED = new HashSet<>();

   private PeripheralFigureBehindYou() {
   }

   @SubscribeEvent
   public static void onServerTick(ServerTickEvent.Post event) {
      if (event.getServer().getTickCount() % CHECK_INTERVAL_TICKS == 0) {
         for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            update(player);
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerLoggedOut(PlayerLoggedOutEvent event) {
      UUID id = event.getEntity().getUUID();
      SENT_OFFERS.remove(id);
      FORCED.remove(id);
   }

   @SubscribeEvent
   public static void onServerStopped(ServerStoppedEvent event) {
      SENT_OFFERS.clear();
      FORCED.clear();
   }

   /** Only talks to the player's game when something changed. */
   static void update(ServerPlayer player) {
      if (PeripheralFigureNetwork.canReceive(player, BehindYouOfferPayload.TYPE)) {
         BehindYouOfferPayload offer = currentOffer(player);
         if (!offer.equals(SENT_OFFERS.getOrDefault(player.getUUID(), BehindYouOfferPayload.NONE))) {
            send(player, offer);
         }
      }
   }

   static BehindYouOfferPayload currentOffer(ServerPlayer player) {
      float distance = (float)distanceAt(PeripheralFigureProgress.getBehindYouStep(player));
      if (FORCED.contains(player.getUUID())) {
         return new BehindYouOfferPayload(distance, 1.0F, true);
      }

      if (!PeripheralFigureConfig.ENABLED.get()
         || !PeripheralFigureConfig.BEHIND_YOU_ENABLED.get()
         || !PeripheralFigureHauntedBridge.isAutoTriggerAllowed()) {
         return BehindYouOfferPayload.NONE;
      }

      float chance = (float)Mth.clamp(
         PeripheralFigureConfig.BEHIND_YOU_CHANCE.get() * PeripheralFigureHauntedBridge.getGlobalIntensity(), 0.0, 1.0
      );
      boolean free = player.isAlive() && !player.isSpectator() && !PeripheralFigureEvents.hasActiveFigure(player.serverLevel(), player.getUUID());
      if (chance <= 0.0F
         || !PeripheralFigureProgress.isPauseOver(
            player, PeripheralFigureProgress.BEHIND_YOU_NEXT, player.level().getGameTime(), PeripheralFigureConfig.BEHIND_YOU_COOLDOWN_TICKS.get()
         )
         || !free) {
         return BehindYouOfferPayload.NONE;
      }

      return new BehindYouOfferPayload(distance, chance, false);
   }

   /** Distance for a step counted from 0: the first one is the farthest, the last one the closest. */
   public static double distanceAt(int step) {
      double first = PeripheralFigureConfig.BEHIND_YOU_FIRST_DISTANCE.get();
      double closest = Math.min(first, PeripheralFigureConfig.BEHIND_YOU_CLOSEST_DISTANCE.get());
      return Mth.lerp(Mth.clamp(step, 0, STEPS - 1) / (double)(STEPS - 1), first, closest);
   }

   /** The player had him in view. Next time he is one step closer, and after the closest one he stays away for longer. */
   public static void onSeen(ServerPlayer player) {
      if (SENT_OFFERS.getOrDefault(player.getUUID(), BehindYouOfferPayload.NONE).isNone()) {
         return;
      }

      FORCED.remove(player.getUUID());
      int next = PeripheralFigureProgress.getBehindYouStep(player) + 1;
      long pause = PeripheralFigureConfig.BEHIND_YOU_COOLDOWN_TICKS.get();
      if (next >= STEPS) {
         next = 0;
         pause = PeripheralFigureProgress.longPause(pause);
      }

      PeripheralFigureProgress.setBehindYouStep(player, next);
      PeripheralFigureProgress.startPause(player, PeripheralFigureProgress.BEHIND_YOU_NEXT, player.level().getGameTime(), pause);
      send(player, BehindYouOfferPayload.NONE);
   }

   /** For the command: he comes the next time this player changes the camera. Step 0 keeps the current distance. */
   static boolean force(ServerPlayer player, int step) {
      if (!PeripheralFigureNetwork.canReceive(player, BehindYouOfferPayload.TYPE)) {
         return false;
      }

      if (step > 0) {
         PeripheralFigureProgress.setBehindYouStep(player, Math.min(step, STEPS) - 1);
      }

      FORCED.add(player.getUUID());
      update(player);
      return true;
   }

   private static void send(ServerPlayer player, BehindYouOfferPayload offer) {
      SENT_OFFERS.put(player.getUUID(), offer);
      PacketDistributor.sendToPlayer(player, offer);
   }
}

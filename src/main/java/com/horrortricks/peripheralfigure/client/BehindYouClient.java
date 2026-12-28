package com.horrortricks.peripheralfigure.client;

import com.horrortricks.peripheralfigure.BehindYouPlacement;
import com.horrortricks.peripheralfigure.BehindYouSession;
import com.horrortricks.peripheralfigure.PeripheralFigureConfig;
import com.horrortricks.peripheralfigure.PeripheralFigureEvents;
import com.horrortricks.peripheralfigure.PeripheralFigureHauntedBridge;
import com.horrortricks.peripheralfigure.network.BehindYouOfferPayload;
import com.horrortricks.peripheralfigure.network.BehindYouSeenPayload;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Puts him behind the player when they switch to third person, and takes him away again. */
@EventBusSubscriber(modid = "peripheralfigure", value = Dist.CLIENT)
public final class BehindYouClient {
   private static final double MIN_PLAYER_DISTANCE = 1.0;
   private static final double MAX_PLAYER_DISTANCE = 14.0;
   private static final double SAME_SPOT_DISTANCE = 1.0;
   private static final float SAME_SPOT_DEGREES = 25.0F;
   private static final double FACE_SIZE = 0.3;
   private static BehindYouSession session = new BehindYouSession();
   @Nullable
   private static BehindYouFigure figure;
   private static Vec3 playerPosWhenPlaced = Vec3.ZERO;
   private static float playerYawWhenPlaced;

   private BehindYouClient() {
   }

   public static void receiveOffer(BehindYouOfferPayload offer) {
      session.setOffer(offer);
   }

   @SubscribeEvent
   public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
      reset();
   }

   @SubscribeEvent
   public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
      reset();
   }

   private static void reset() {
      session = new BehindYouSession();
      figure = null;
   }

   /** Runs after the key presses of this tick and before the next frame, so nobody sees him come or go. */
   @SubscribeEvent
   public static void onClientTick(ClientTickEvent.Post event) {
      Minecraft minecraft = Minecraft.getInstance();
      LocalPlayer player = minecraft.player;
      if (player == null || minecraft.level == null || minecraft.isPaused()) {
         return;
      }

      if (figure != null && (figure.isRemoved() || figure.level() != minecraft.level)) {
         figure = null;
      }

      boolean standing = figure != null;
      switch (session.tick(currentView(minecraft), standing, standing && isInView(minecraft, player), player.getRandom())) {
         case APPEAR -> appear(minecraft, player);
         case NOTICED -> {
            if (player.connection.hasChannel(BehindYouSeenPayload.TYPE)) {
               PacketDistributor.sendToServer(new BehindYouSeenPayload());
            }
         }
         case LEAVE -> leave();
         case NOTHING -> {
            if (standing && !canStay(player)) {
               leave();
            }
         }
      }
   }

   private static BehindYouSession.View currentView(Minecraft minecraft) {
      CameraType camera = minecraft.options.getCameraType();
      if (camera.isFirstPerson()) {
         return BehindYouSession.View.FIRST_PERSON;
      }
      return camera.isMirrored() ? BehindYouSession.View.FRONT : BehindYouSession.View.BACK;
   }

   private static void appear(Minecraft minecraft, LocalPlayer player) {
      if (figure != null && canStay(player) && isSameSpot(player)) {
         return;
      }

      leave();
      BehindYouOfferPayload offer = session.getOffer();
      if (!offer.forced() && !isSwitchedOn() || !canBeWatched(minecraft, player)) {
         return;
      }

      Vec3 pos = BehindYouPlacement.find(
         player.level(), player.position(), player.getEyeHeight(), player.getYRot(), offer.distance(), player.getRandom()
      );
      if (pos != null) {
         figure = new BehindYouFigure(minecraft.level, player, pos);
         playerPosWhenPlaced = player.position();
         playerYawWhenPlaced = player.getYRot();
         minecraft.level.addEntity(figure);
         if (minecraft.level.getEntity(figure.getId()) != figure) {
            // Another mod refused him.
            figure = null;
         }
      }
   }

   private static void leave() {
      if (figure != null) {
         figure.remove(RemovalReason.DISCARDED);
         figure = null;
      }
   }

   private static boolean isSwitchedOn() {
      return PeripheralFigureConfig.ENABLED.get()
         && PeripheralFigureConfig.BEHIND_YOU_ENABLED.get()
         && PeripheralFigureHauntedBridge.isAutoTriggerAllowed();
   }

   private static boolean canBeWatched(Minecraft minecraft, LocalPlayer player) {
      return minecraft.getCameraEntity() == player
         && player.isAlive()
         && !player.isSpectator()
         && !player.isSleeping()
         && !player.isPassenger()
         && !player.isFallFlying()
         && !player.isUnderWater();
   }

   private static boolean isSameSpot(LocalPlayer player) {
      return player.position().distanceTo(playerPosWhenPlaced) < SAME_SPOT_DISTANCE
         && Math.abs(Mth.degreesDifference(player.getYRot(), playerYawWhenPlaced)) < SAME_SPOT_DEGREES;
   }

   private static boolean canStay(LocalPlayer player) {
      double distance = player.position().distanceTo(figure.position());
      return player.isAlive()
         && distance > MIN_PLAYER_DISTANCE
         && distance < MAX_PLAYER_DISTANCE
         && BehindYouPlacement.isFree(player.level(), figure.position(), figure);
   }

   private static boolean isInView(Minecraft minecraft, LocalPlayer player) {
      Camera camera = minecraft.gameRenderer.getMainCamera();
      Vec3 face = figure.getEyePosition();
      return camera.isInitialized()
         && camera.isDetached()
         && minecraft.levelRenderer.getFrustum().isVisible(AABB.ofSize(face, FACE_SIZE, FACE_SIZE, FACE_SIZE))
         && !BehindYouPlacement.isHiddenByPlayer(camera.getPosition(), player.position(), face)
         && PeripheralFigureEvents.hasLineOfSight(player.level(), camera.getPosition(), face);
   }
}

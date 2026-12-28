package com.horrortricks.peripheralfigure.client.renderer;

import com.google.common.collect.MapMaker;
import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;

/** Draws a figure as one of the players. */
@EventBusSubscriber(modid = "peripheralfigure", value = Dist.CLIENT)
public final class YourFaceRenderer {
   private static final Map<PeripheralFigureEntity, YourFaceDouble> DOUBLES = new MapMaker().weakKeys().makeMap();

   private YourFaceRenderer() {
   }

   /** Returns false if nothing is known about that player, then the figure looks as always. */
   static boolean render(PeripheralFigureEntity figure, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
      UUID playerId = figure.getYourFacePlayer();
      if (playerId == null || !(figure.level() instanceof ClientLevel level)) {
         return false;
      }

      Player original = level.getPlayerByUUID(playerId);
      YourFaceDouble twin = DOUBLES.get(figure);
      if (twin == null) {
         GameProfile profile = original != null ? original.getGameProfile() : findProfile(playerId);
         if (profile == null) {
            return false;
         }

         twin = new YourFaceDouble(level, profile);
         DOUBLES.put(figure, twin);
      }

      twin.follow(figure, original, partialTick);
      Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(twin).render(twin, twin.getYRot(), partialTick, poseStack, buffer, packedLight);
      return true;
   }

   @Nullable
   private static GameProfile findProfile(UUID playerId) {
      ClientPacketListener connection = Minecraft.getInstance().getConnection();
      PlayerInfo info = connection == null ? null : connection.getPlayerInfo(playerId);
      return info == null ? null : info.getProfile();
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onRenderNameTag(RenderNameTagEvent event) {
      if (event.getEntity() instanceof YourFaceDouble) {
         event.setCanRender(TriState.FALSE);
      }
   }
}

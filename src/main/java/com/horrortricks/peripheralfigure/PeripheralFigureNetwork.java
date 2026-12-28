package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.client.BehindYouClient;
import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.horrortricks.peripheralfigure.network.BehindYouOfferPayload;
import com.horrortricks.peripheralfigure.network.BehindYouSeenPayload;
import com.horrortricks.peripheralfigure.network.YourFacePayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class PeripheralFigureNetwork {
   private PeripheralFigureNetwork() {
   }

   public static void register(RegisterPayloadHandlersEvent event) {
      // Optional: older versions of the mod, and servers or players without it, can still connect.
      PayloadRegistrar registrar = event.registrar("1").optional();
      registrar.playToClient(
         BehindYouOfferPayload.TYPE, BehindYouOfferPayload.STREAM_CODEC, (payload, context) -> BehindYouClient.receiveOffer(payload)
      );
      registrar.playToClient(YourFacePayload.TYPE, YourFacePayload.STREAM_CODEC, (payload, context) -> {
         if (PeripheralFigureConfig.YOUR_FACE_ENABLED.get()
            && context.player().level().getEntity(payload.figureId()) instanceof PeripheralFigureEntity figure) {
            figure.showFaceOf(payload.player());
         }
      });
      registrar.playToServer(BehindYouSeenPayload.TYPE, BehindYouSeenPayload.STREAM_CODEC, (payload, context) -> {
         if (context.player() instanceof ServerPlayer player) {
            PeripheralFigureBehindYou.onSeen(player);
         }
      });
   }

   public static boolean canReceive(ServerPlayer player, CustomPacketPayload.Type<?> type) {
      return !(player instanceof FakePlayer) && player.connection != null && player.connection.hasChannel(type);
   }
}

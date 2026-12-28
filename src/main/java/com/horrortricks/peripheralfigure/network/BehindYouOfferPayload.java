package com.horrortricks.peripheralfigure.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Tells one player's game that he may stand behind them the next time they switch to third person.
 * The server never learns which camera a player uses, so the game itself has to pick the moment.
 */
public record BehindYouOfferPayload(float distance, float chance, boolean forced) implements CustomPacketPayload {
   public static final Type<BehindYouOfferPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("peripheralfigure", "behind_you_offer"));
   public static final StreamCodec<ByteBuf, BehindYouOfferPayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.FLOAT,
      BehindYouOfferPayload::distance,
      ByteBufCodecs.FLOAT,
      BehindYouOfferPayload::chance,
      ByteBufCodecs.BOOL,
      BehindYouOfferPayload::forced,
      BehindYouOfferPayload::new
   );
   public static final BehindYouOfferPayload NONE = new BehindYouOfferPayload(0.0F, 0.0F, false);

   public boolean isNone() {
      return this.chance <= 0.0F;
   }

   @Override
   public Type<BehindYouOfferPayload> type() {
      return TYPE;
   }
}

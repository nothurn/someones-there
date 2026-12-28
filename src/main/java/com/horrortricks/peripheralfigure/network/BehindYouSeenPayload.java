package com.horrortricks.peripheralfigure.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Sent once the player really had him in view, so the server can start the pause and remember the next step. */
public record BehindYouSeenPayload() implements CustomPacketPayload {
   public static final Type<BehindYouSeenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("peripheralfigure", "behind_you_seen"));
   public static final StreamCodec<ByteBuf, BehindYouSeenPayload> STREAM_CODEC = StreamCodec.unit(new BehindYouSeenPayload());

   @Override
   public Type<BehindYouSeenPayload> type() {
      return TYPE;
   }
}

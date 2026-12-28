package com.horrortricks.peripheralfigure.network;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Sent together with a figure that looks like one of the players. Without it the figure looks as always. */
public record YourFacePayload(int figureId, UUID player) implements CustomPacketPayload {
   public static final Type<YourFacePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("peripheralfigure", "your_face"));
   public static final StreamCodec<ByteBuf, YourFacePayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, YourFacePayload::figureId, UUIDUtil.STREAM_CODEC, YourFacePayload::player, YourFacePayload::new
   );

   @Override
   public Type<YourFacePayload> type() {
      return TYPE;
   }
}

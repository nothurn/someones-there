package com.horrortricks.peripheralfigure;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Players without a real game behind them. Everything the server sends them can be read back. */
final class TestPlayers {
   private TestPlayers() {
   }

   static ServerPlayer join(ServerLevel level, Vec3 pos, boolean hasMod) {
      UUID id = UUID.randomUUID();
      CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "t" + id.toString().substring(0, 8)), false);
      ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
      Connection connection = new Connection(PacketFlow.SERVERBOUND);
      new EmbeddedChannel(connection);
      if (hasMod) {
         NetworkRegistry.configureMockConnection(connection);
      }

      level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
      player.setGameMode(GameType.SURVIVAL);
      player.teleportTo(level, pos.x, pos.y, pos.z, 0.0F, 0.0F);
      // Normally caused by the movement packets of a real game. Needed so that the server tracks entities for this player.
      level.getChunkSource().move(player);
      return player;
   }

   static void leave(ServerPlayer player) {
      player.getServer().getPlayerList().remove(player);
   }

   /** All payloads of this kind since the last call. */
   static <T extends CustomPacketPayload> List<T> received(ServerPlayer player, Class<T> kind) {
      List<T> found = new ArrayList<>();
      EmbeddedChannel channel = (EmbeddedChannel)player.connection.getConnection().channel();
      Object message;
      while ((message = channel.outboundMessages().poll()) != null) {
         collect(message, kind, found);
      }
      return found;
   }

   private static <T extends CustomPacketPayload> void collect(Object message, Class<T> kind, List<T> found) {
      if (message instanceof BundlePacket<?> bundle) {
         for (Packet<?> packet : bundle.subPackets()) {
            collect(packet, kind, found);
         }
      } else if (message instanceof ClientboundCustomPayloadPacket packet && kind.isInstance(packet.payload())) {
         found.add(kind.cast(packet.payload()));
      }
   }
}

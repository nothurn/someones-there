package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.horrortricks.peripheralfigure.entity.YourFacePose;
import com.horrortricks.peripheralfigure.network.YourFacePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("peripheralfigure")
@PrefixGameTestTemplate(false)
public final class YourFaceGameTests {
   private static final String NEXT = PeripheralFigureProgress.YOUR_FACE_NEXT;
   private static final int LOOK_TICKS = 40;

   private static ServerPlayer join(GameTestHelper helper, boolean hasMod) {
      return TestPlayers.join(helper.getLevel(), helper.absoluteVec(new Vec3(9.5, 1.0, 9.5)), hasMod);
   }

   private static List<PeripheralFigureEntity> figures(GameTestHelper helper) {
      AABB room = AABB.encapsulatingFullBlocks(helper.absolutePos(new BlockPos(-3, -3, -3)), helper.absolutePos(new BlockPos(21, 9, 21)));
      return helper.getLevel().getEntitiesOfClass(PeripheralFigureEntity.class, room);
   }

   /** Straight ahead of a player who looks south, or behind them for a negative distance. */
   private static PeripheralFigureEntity place(GameTestHelper helper, ServerPlayer player, int distance, boolean yourFace) {
      // Two figures in a hundred linger for half a second when they are seen. Not what these tests are about.
      boolean linger = PeripheralFigureConfig.LINGER_VARIANT_ENABLED.get();
      PeripheralFigureConfig.LINGER_VARIANT_ENABLED.set(false);
      try {
         helper.assertTrue(
            PeripheralFigureEvents.spawnFigureAt(helper.getLevel(), player, player.blockPosition().south(distance), true, false, false, yourFace),
            "Could not place the figure"
         );
      } finally {
         PeripheralFigureConfig.LINGER_VARIANT_ENABLED.set(linger);
      }
      List<PeripheralFigureEntity> figures = figures(helper);
      helper.assertTrue(figures.size() == 1, "Expected one figure but found " + figures.size());
      return figures.get(0);
   }

   private static long pauseLeft(ServerPlayer player) {
      CompoundTag data = player.getPersistentData().getCompound("PlayerPersisted").getCompound("peripheralfigure_progress");
      return data.contains(NEXT) ? data.getLong(NEXT) - player.level().getGameTime() : -1L;
   }

   private static List<CustomPacketPayload> pairing(PeripheralFigureEntity figure, ServerPlayer viewer) {
      List<CustomPacketPayload> payloads = new ArrayList<>();
      figure.sendPairingData(viewer, payloads::add);
      return payloads;
   }

   @GameTest(template = "empty_room")
   public static void staysTwoSecondsAfterTheFirstLook(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureEntity figure = place(helper, player, 7, true);
      helper.runAfterDelay(5L, () -> {
         helper.assertTrue(pauseLeft(player) > 71000L && pauseLeft(player) <= 72000L, "The pause did not start with the look: " + pauseLeft(player));
         // Looking away does not stop the clock.
         player.setYRot(120.0F);
         player.setYHeadRot(120.0F);
      });
      helper.runAfterDelay(LOOK_TICKS - 5L, () -> helper.assertTrue(figure.isAlive(), "Gone too early"));
      helper.runAfterDelay(LOOK_TICKS + 5L, () -> {
         helper.assertFalse(figure.isAlive(), "Still there after more than two seconds");
         TestPlayers.leave(player);
         helper.succeed();
      });
   }

   @GameTest(template = "empty_room")
   public static void theNormalFigureStillVanishesAtOnce(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureEntity figure = place(helper, player, 7, false);
      helper.assertTrue(pairing(figure, player).isEmpty(), "The normal figure looks like the player");
      helper.runAfterDelay(3L, () -> {
         helper.assertFalse(figure.isAlive(), "The normal figure did not vanish, it has lived " + figure.tickCount + " ticks");
         helper.assertTrue(pauseLeft(player) == -1L, "The normal figure used up the visit of the double");
         TestPlayers.leave(player);
         helper.succeed();
      });
   }

   @GameTest(template = "empty_room", timeoutTicks = 260)
   public static void aVisitNobodyLookedAtIsNotUsedUp(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureEntity figure = place(helper, player, -7, true);
      helper.runAfterDelay(100L, () -> helper.assertTrue(figure.isAlive(), "Gone although nobody looked"));
      helper.runAfterDelay(210L, () -> {
         helper.assertFalse(figure.isAlive(), "Never leaves");
         helper.assertTrue(pauseLeft(player) == -1L, "The pause started without a look");
         TestPlayers.leave(player);
         helper.succeed();
      });
   }

   @GameTest(template = "empty_room")
   public static void nobodyCanWalkUpToIt(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureEntity figure = place(helper, player, 7, true);
      Vec3 close = figure.position().add(0.0, 0.0, -2.0);
      player.teleportTo(helper.getLevel(), close.x, close.y, close.z, 0.0F, 0.0F);
      helper.runAfterDelay(3L, () -> {
         helper.assertFalse(figure.isAlive(), "The player can stand right in front of it");
         TestPlayers.leave(player);
         helper.succeed();
      });
   }

   /** The whole way through the tracker of the server, with one player who has the mod and one who has not. */
   @GameTest(template = "empty_room", timeoutTicks = 200)
   public static void onlyPlayersWithTheModAreTold(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      ServerPlayer other = join(helper, true);
      ServerPlayer without = join(helper, false);
      helper.runAfterDelay(40L, () -> {
         TestPlayers.received(player, YourFacePayload.class);
         TestPlayers.received(other, YourFacePayload.class);
         PeripheralFigureEntity figure = place(helper, player, -7, true);
         List<YourFacePayload> expected = List.of(new YourFacePayload(figure.getId(), player.getUUID()));
         helper.assertTrue(pairing(figure, without).isEmpty(), "Something is sent to a player without the mod");
         helper.runAfterDelay(20L, () -> {
            helper.assertTrue(figure.isAlive(), "The figure is gone too early");
            helper.assertTrue(TestPlayers.received(player, YourFacePayload.class).equals(expected), "The player does not get their own look");
            helper.assertTrue(TestPlayers.received(other, YourFacePayload.class).equals(expected), "Another player does not see the same double");
            TestPlayers.leave(player);
            TestPlayers.leave(other);
            TestPlayers.leave(without);
            helper.succeed();
         });
      });
   }

   @GameTest(template = "empty_room")
   public static void copiesTheHeadWithADelay(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureEntity figure = place(helper, player, 7, true);
      figure.showFaceOf(player.getUUID());
      YourFacePose pose = figure.getYourFacePose();
      helper.runAfterDelay(3L, () -> {
         helper.assertTrue(pose.isReady(), "It does not watch the player");
         float before = pose.headYaw(0.0F, 180.0F, 1.0F);
         player.setYRot(30.0F);
         player.setYHeadRot(30.0F);
         helper.runAfterDelay(YourFacePose.DELAY_TICKS / 2, () -> helper.assertTrue(
            pose.headYaw(0.0F, 180.0F, 1.0F) == before, "It copies without a delay"
         ));
         helper.runAfterDelay(YourFacePose.DELAY_TICKS + 3, () -> {
            helper.assertTrue(Math.abs(pose.headYaw(0.0F, 180.0F, 1.0F) - 150.0F) < 0.01F, "It does not copy the head: " + pose.headYaw(0.0F, 180.0F, 1.0F));
            TestPlayers.leave(player);
            helper.succeed();
         });
      });
   }

   @GameTest(template = "empty_room")
   public static void staysTheSameAfterReload(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureEntity figure = place(helper, player, 7, true);
      CompoundTag saved = figure.saveWithoutId(new CompoundTag());
      PeripheralFigureEntity loaded = new PeripheralFigureEntity(
         com.horrortricks.peripheralfigure.registry.PeripheralFigureEntities.PERIPHERAL_FIGURE.get(), helper.getLevel()
      );
      loaded.load(saved);
      helper.assertTrue(loaded.isYourFace() && pairing(loaded, player).size() == 1, "It turns into the normal figure after a reload");
      figure.discard();

      PeripheralFigureProgress.startPause(player, NEXT, player.level().getGameTime(), 4321L);
      ServerPlayer rejoined = join(helper, true);
      rejoined.load(player.saveWithoutId(new CompoundTag()));
      helper.assertTrue(pauseLeft(rejoined) == 4321L, "The pause is lost after a restart");
      TestPlayers.leave(player);
      TestPlayers.leave(rejoined);
      helper.succeed();
   }

   /** Changes the config and needs the ground around the room, so it runs in a batch of its own. */
   @GameTest(template = "empty_room", batch = "yourFaceChoice")
   public static void isChosenOnlyWhenEverythingFits(GameTestHelper helper) throws Exception {
      ServerPlayer player = join(helper, true);
      ServerPlayer without = join(helper, false);
      try {
         PeripheralFigureConfig.YOUR_FACE_CHANCE.set(1.0);
         helper.assertFalse(spawnsDouble(helper, player), "A new player meets their double right away");
         PeripheralFigureProgress.startPause(player, NEXT, helper.getLevel().getGameTime(), 0L);
         helper.assertTrue(spawnsDouble(helper, player), "The double never comes");

         PeripheralFigureProgress.startPause(without, NEXT, helper.getLevel().getGameTime(), 0L);
         helper.assertFalse(spawnsDouble(helper, without), "A player without the mod gets a double they cannot see");

         player.setGameMode(GameType.SPECTATOR);
         helper.assertFalse(spawnsDouble(helper, player), "A spectator gets a double");
         player.setGameMode(GameType.SURVIVAL);

         PeripheralFigureConfig.YOUR_FACE_ENABLED.set(false);
         helper.assertFalse(spawnsDouble(helper, player), "Comes although it is switched off");
         PeripheralFigureConfig.YOUR_FACE_ENABLED.set(true);

         HauntedCoreStandIn.install(true, 0.0);
         helper.assertFalse(spawnsDouble(helper, player), "Ignores the intensity of Haunted Core");
      } finally {
         HauntedCoreStandIn.remove();
         PeripheralFigureConfig.YOUR_FACE_ENABLED.set(true);
         PeripheralFigureConfig.YOUR_FACE_CHANCE.set(0.1);
      }
      TestPlayers.leave(player);
      TestPlayers.leave(without);
      helper.succeed();
   }

   private static boolean spawnsDouble(GameTestHelper helper, ServerPlayer player) {
      RandomSource random = RandomSource.create(3L);
      for (int i = 0; i < 40; i++) {
         if (PeripheralFigureEvents.trySpawn(helper.getLevel(), player, random, false, false)) {
            List<PeripheralFigureEntity> figures = helper.getLevel()
               .getEntitiesOfClass(PeripheralFigureEntity.class, player.getBoundingBox().inflate(40.0));
            helper.assertTrue(figures.size() == 1, "Expected one figure but found " + figures.size());
            PeripheralFigureEntity figure = figures.get(0);
            double distance = figure.position().distanceTo(player.position());
            helper.assertTrue(!figure.isYourFace() || distance > 5.0 && distance < 11.0, "The double is " + distance + " blocks away");
            figure.discard();
            return figure.isYourFace();
         }
      }
      helper.fail("No figure at all, the test proves nothing");
      return false;
   }

   @GameTest(template = "empty_room")
   public static void noDoubleInTheVoid(GameTestHelper helper) {
      ServerLevel level = helper.getLevel();
      ServerPlayer player = join(helper, true);
      BlockPos island = helper.absolutePos(new BlockPos(9, 0, 9)).above(60);
      level.setBlockAndUpdate(island, Blocks.GRASS_BLOCK.defaultBlockState());
      player.teleportTo(level, island.getX() + 0.5, island.getY() + 1.0, island.getZ() + 0.5, 0.0F, 0.0F);
      for (int i = 0; i < 40; i++) {
         helper.assertFalse(PeripheralFigureEvents.trySpawnYourFace(level, player, RandomSource.create(i)), "The double floats in the void");
      }
      TestPlayers.leave(player);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void commandBringsTheDouble(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      helper.getLevel()
         .getServer()
         .getCommands()
         .performPrefixedCommand(
            helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput(),
            "peripheralfigure debug face " + player.getScoreboardName()
         );
      List<PeripheralFigureEntity> figures = figures(helper);
      helper.assertTrue(figures.size() == 1 && figures.get(0).isYourFace(), "The command did not bring a double");
      figures.get(0).discard();
      TestPlayers.leave(player);
      helper.succeed();
   }
}

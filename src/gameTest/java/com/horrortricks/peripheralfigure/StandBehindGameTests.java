package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What CraftBound OneBlock uses when he has climbed up the shaft. */
@GameTestHolder("peripheralfigure")
@PrefixGameTestTemplate(false)
public final class StandBehindGameTests {
   private static ServerPlayer join(GameTestHelper helper) {
      return TestPlayers.join(helper.getLevel(), helper.absoluteVec(new Vec3(9.5, 1.0, 9.5)), true);
   }

   private static List<PeripheralFigureEntity> figures(ServerPlayer player) {
      return player.serverLevel().getEntitiesOfClass(PeripheralFigureEntity.class, player.getBoundingBox().inflate(8.0));
   }

   @GameTest(template = "empty_room", timeoutTicks = 700)
   public static void waitsBehindThePlayerUntilSeen(GameTestHelper helper) {
      ServerPlayer player = join(helper);
      helper.assertTrue(PeripheralFigureApi.mayCome(player), "He may not come at all");
      helper.assertTrue(PeripheralFigureApi.standBehind(player), "He found no place in an empty room");
      helper.assertTrue(PeripheralFigureApi.isThere(player), "He is not counted as being there");
      helper.assertTrue(!PeripheralFigureApi.mayCome(player) && !PeripheralFigureApi.standBehind(player), "A second one could come");
      List<PeripheralFigureEntity> there = figures(player);
      helper.assertTrue(there.size() == 1, "Expected one figure but found " + there.size());
      Vec3 way = there.get(0).position().subtract(player.position());
      helper.assertTrue(way.horizontalDistance() > 1.8 && way.horizontalDistance() < 4.8, "He stands " + way.horizontalDistance() + " blocks away");
      helper.assertTrue(way.normalize().dot(player.getLookAngle()) < -0.4, "He does not stand behind the player");

      // Longer than he usually stays when nobody looks.
      helper.runAfterDelay(500L, () -> {
         helper.assertTrue(PeripheralFigureApi.isThere(player), "He left although nobody turned around");
         // Straight into his face, not at the middle of his body.
         player.lookAt(EntityAnchorArgument.Anchor.EYES, there.get(0).getEyePosition());
         player.setYHeadRot(player.getYRot());
         helper.runAfterDelay(60L, () -> {
            List<PeripheralFigureEntity> left = figures(player);
            helper.assertTrue(
               !there.get(0).isAlive() && left.isEmpty(), // another one may already be far away
               "He is still there after being looked at: player " + player.position() + " looks to " + player.getViewVector(1.0F)
                  + (left.isEmpty() ? ", but only in the list" : ", he stands at " + left.get(0).position() + ", age " + left.get(0).tickCount)
            );
            TestPlayers.leave(player);
            helper.succeed();
         });
      });
   }

   @GameTest(template = "empty_room", timeoutTicks = 200)
   public static void waitsWhenAWallComesInBetween(GameTestHelper helper) {
      ServerPlayer player = join(helper);
      helper.assertTrue(PeripheralFigureApi.standBehind(player), "He found no place in an empty room");
      PeripheralFigureEntity figure = figures(player).get(0);
      BlockPos middle = BlockPos.containing(player.position().add(figure.position()).scale(0.5));
      Iterable<BlockPos> wall = BlockPos.betweenClosed(middle, middle.above(2));
      wall.forEach(pos -> helper.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
      // Looks at him, but sees nothing except the wall.
      player.lookAt(EntityAnchorArgument.Anchor.EYES, figure.getEyePosition());
      player.setYHeadRot(player.getYRot());
      helper.runAfterDelay(60L, () -> {
         helper.assertTrue(figure.isAlive() && PeripheralFigureApi.isThere(player), "He left although the player saw only the wall");
         wall.forEach(pos -> helper.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
         helper.runAfterDelay(60L, () -> {
            helper.assertTrue(!figure.isAlive(), "He is still there after being looked at");
            TestPlayers.leave(player);
            helper.succeed();
         });
      });
   }

   @GameTest(template = "empty_room", timeoutTicks = 200)
   public static void doesNotWaitForADeadPlayer(GameTestHelper helper) {
      ServerPlayer player = join(helper);
      helper.assertTrue(PeripheralFigureApi.standBehind(player), "He found no place in an empty room");
      PeripheralFigureEntity figure = figures(player).get(0);
      helper.runAfterDelay(20L, () -> {
         helper.assertTrue(figure.isAlive(), "He left although the player lives");
         player.setHealth(0.0F);
         helper.runAfterDelay(5L, () -> {
            boolean gone = !figure.isAlive();
            player.setHealth(20.0F);
            TestPlayers.leave(player);
            helper.assertTrue(gone, "He still stands where the player died");
            helper.succeed();
         });
      });
   }

   @GameTest(template = "empty_room")
   public static void isNotSavedWhileWaiting(GameTestHelper helper) {
      ServerPlayer player = join(helper);
      helper.assertTrue(PeripheralFigureApi.standBehind(player), "He found no place in an empty room");
      boolean saved = figures(player).get(0).shouldBeSaved();
      TestPlayers.leave(player);
      helper.assertTrue(!saved, "The world is saved with him in it, and after loading it nobody knows whom he waits for");
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void needsRoomBehindThePlayer(GameTestHelper helper) {
      ServerPlayer player = join(helper);
      BlockPos feet = player.blockPosition();
      for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 2, 1))) {
         if (pos.getX() != feet.getX() || pos.getZ() != feet.getZ()) {
            helper.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
         }
      }
      helper.assertTrue(!PeripheralFigureApi.standBehind(player), "He stands where the player could never see him");
      helper.assertTrue(figures(player).isEmpty(), "There is a figure anyway");
      TestPlayers.leave(player);
      helper.succeed();
   }

   @GameTest(template = "empty_room", batch = "standBehindDisabled")
   public static void staysAwayWhenTurnedOff(GameTestHelper helper) {
      ServerPlayer player = join(helper);
      boolean before = PeripheralFigureConfig.ENABLED.get();
      PeripheralFigureConfig.ENABLED.set(false);
      try {
         helper.assertTrue(!PeripheralFigureApi.mayCome(player) && !PeripheralFigureApi.standBehind(player), "He comes although he is turned off");
      } finally {
         PeripheralFigureConfig.ENABLED.set(before);
      }
      TestPlayers.leave(player);
      helper.succeed();
   }
}

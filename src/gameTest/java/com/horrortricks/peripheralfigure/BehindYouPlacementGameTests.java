package com.horrortricks.peripheralfigure;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("peripheralfigure")
@PrefixGameTestTemplate(false)
public final class BehindYouPlacementGameTests {
   private static final int FLOOR = 4;
   private static final int CENTER = 9;
   private static final double EYES = 1.62;

   private static void floor(GameTestHelper helper, int radius, int y, Block block) {
      for (int x = -radius; x <= radius; x++) {
         for (int z = -radius; z <= radius; z++) {
            helper.setBlock(new BlockPos(CENTER + x, y, CENTER + z), block);
         }
      }
   }

   private static Vec3 feet(GameTestHelper helper) {
      return helper.absoluteVec(new Vec3(CENTER + 0.5, FLOOR + 1, CENTER + 0.5));
   }

   private static Vec3 find(GameTestHelper helper, Vec3 feet, float yaw, double distance) {
      return BehindYouPlacement.find(helper.getLevel(), feet, EYES, yaw, distance, RandomSource.create((long)(yaw * 31.0F + distance * 1000.0)));
   }

   private static double degreesBeside(Vec3 feet, float yaw, Vec3 pos) {
      Vec3 look = Vec3.directionFromRotation(0.0F, yaw);
      Vec3 camera = feet.add(look.scale(4.0));
      Vec3 toFigure = new Vec3(pos.x - camera.x, 0.0, pos.z - camera.z).normalize();
      return Math.toDegrees(Math.acos(Mth.clamp(toFigure.dot(look.reverse()), -1.0, 1.0)));
   }

   private static void assertNotInBlocks(GameTestHelper helper, Vec3 pos) {
      AABB body = new AABB(pos.x - 0.35, pos.y + 0.05, pos.z - 0.35, pos.x + 0.35, pos.y + 1.85, pos.z + 0.35);
      helper.assertTrue(helper.getLevel().noBlockCollision(null, body), "He stands inside a block at " + helper.relativeVec(pos));
   }

   @GameTest(template = "empty_room")
   public static void standsBehindThePlayerAndNextToTheirOutline(GameTestHelper helper) {
      floor(helper, 9, FLOOR, Blocks.STONE);
      Vec3 feet = feet(helper);
      for (int step = 0; step < PeripheralFigureBehindYou.STEPS; step++) {
         double distance = PeripheralFigureBehindYou.distanceAt(step);
         for (float yaw = -180.0F; yaw < 180.0F; yaw += 15.0F) {
            Vec3 pos = find(helper, feet, yaw, distance);
            helper.assertTrue(pos != null, "Nobody on open ground, step " + step + ", yaw " + yaw);
            helper.assertTrue(Math.abs(pos.distanceTo(feet) - distance) < 0.01, "Wrong distance " + pos.distanceTo(feet) + " instead of " + distance);
            helper.assertTrue(pos.subtract(feet).dot(Vec3.directionFromRotation(0.0F, yaw)) < -0.5, "Not behind the player, step " + step);
            double beside = degreesBeside(feet, yaw, pos);
            helper.assertTrue(beside > 9.9 && beside < 25.0, "Covered by the player or out of view: " + beside + " degrees");
            helper.assertTrue(pos.y == feet.y, "Not on the ground: " + pos.y);
            assertNotInBlocks(helper, pos);
         }
      }
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void everyVisitIsCloser(GameTestHelper helper) {
      helper.assertTrue(PeripheralFigureBehindYou.distanceAt(0) == 6.0, "First visit is not 6 blocks away");
      for (int step = 1; step < PeripheralFigureBehindYou.STEPS; step++) {
         helper.assertTrue(
            PeripheralFigureBehindYou.distanceAt(step) < PeripheralFigureBehindYou.distanceAt(step - 1) - 0.5, "Step " + step + " is not closer"
         );
      }
      helper.assertTrue(PeripheralFigureBehindYou.distanceAt(PeripheralFigureBehindYou.STEPS - 1) == 1.5, "Last visit is not 1.5 blocks away");
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void neverInOrBehindWalls(GameTestHelper helper) {
      floor(helper, 9, FLOOR, Blocks.STONE);
      for (int i = -3; i <= 3; i++) {
         for (int y = 1; y <= 3; y++) {
            for (int[] wall : new int[][]{{i, -3}, {i, 3}, {-3, i}, {3, i}}) {
               helper.setBlock(new BlockPos(CENTER + wall[0], FLOOR + y, CENTER + wall[1]), Blocks.STONE);
            }
         }
      }

      int inside = 0;
      for (double x = -2.0; x <= 2.0; x += 1.0) {
         for (double z = -2.0; z <= 2.0; z += 1.0) {
            Vec3 feet = feet(helper).add(x, 0.0, z);
            for (float yaw = -180.0F; yaw < 180.0F; yaw += 30.0F) {
               for (int step = 0; step < PeripheralFigureBehindYou.STEPS; step++) {
                  Vec3 pos = find(helper, feet, yaw, PeripheralFigureBehindYou.distanceAt(step));
                  if (pos != null) {
                     inside++;
                     assertNotInBlocks(helper, pos);
                     Vec3 fromCenter = pos.subtract(feet(helper));
                     helper.assertTrue(
                        Math.abs(fromCenter.x) < 2.2 && Math.abs(fromCenter.z) < 2.2, "He stands behind the wall at " + helper.relativeVec(pos)
                     );
                  }
               }
            }
         }
      }
      helper.assertTrue(inside > 0, "Nobody ever stands in the room, the test proves nothing");
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void staysAwayFromAnIslandInTheVoid(GameTestHelper helper) {
      helper.setBlock(new BlockPos(CENTER, FLOOR, CENTER), Blocks.GRASS_BLOCK);
      for (float yaw = -180.0F; yaw < 180.0F; yaw += 15.0F) {
         for (int step = 0; step < PeripheralFigureBehindYou.STEPS; step++) {
            Vec3 pos = find(helper, feet(helper), yaw, PeripheralFigureBehindYou.distanceAt(step));
            helper.assertTrue(pos == null, "He floats beside a single block");
         }
      }

      floor(helper, 2, FLOOR, Blocks.GRASS_BLOCK);
      int close = 0;
      for (float yaw = -180.0F; yaw < 180.0F; yaw += 15.0F) {
         helper.assertTrue(find(helper, feet(helper), yaw, 6.0) == null, "He floats beside a small island");
         close += find(helper, feet(helper), yaw, 1.5) != null ? 1 : 0;
      }
      helper.assertTrue(close > 0, "There is room for the closest visit on a small island");
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void standsOnTheRealGround(GameTestHelper helper) {
      floor(helper, 9, FLOOR, Blocks.STONE);
      Vec3 feet = feet(helper);
      floor(helper, 9, FLOOR + 1, Blocks.STONE_SLAB);
      Vec3 onSlabs = find(helper, feet.add(0.0, 0.5, 0.0), 0.0F, 6.0);
      helper.assertTrue(onSlabs != null && Math.abs(onSlabs.y - feet.y - 0.5) < 1.0E-6, "Wrong height on slabs: " + onSlabs);

      floor(helper, 9, FLOOR + 1, Blocks.AIR);
      for (int x = -9; x <= 9; x++) {
         for (int z = -9; z < 0; z++) {
            helper.setBlock(new BlockPos(CENTER + x, FLOOR + 1, CENTER + z), Blocks.DIRT);
         }
      }
      Vec3 uphill = find(helper, feet, 0.0F, 6.0);
      helper.assertTrue(uphill != null && uphill.y == feet.y + 1.0, "Wrong height one block up: " + uphill);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void neverOnWaterTreesOrFurniture(GameTestHelper helper) {
      for (Block block : new Block[]{Blocks.WATER, Blocks.LAVA, Blocks.OAK_LEAVES, Blocks.CHEST, Blocks.OAK_FENCE, Blocks.POWDER_SNOW}) {
         floor(helper, 9, FLOOR - 1, Blocks.STONE);
         floor(helper, 9, FLOOR, block);
         for (float yaw = -180.0F; yaw < 180.0F; yaw += 45.0F) {
            Vec3 pos = find(helper, feet(helper), yaw, 5.0);
            helper.assertTrue(pos == null, "He stands on or in " + block + " at " + pos);
         }
         floor(helper, 9, FLOOR, Blocks.AIR);
      }

      floor(helper, 9, FLOOR, Blocks.STONE);
      helper.assertTrue(find(helper, feet(helper), 0.0F, 5.0) != null, "Nobody on stone, the test proves nothing");
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void neverInsideAnAnimal(GameTestHelper helper) {
      floor(helper, 9, FLOOR, Blocks.STONE);
      Vec3 pos = find(helper, feet(helper), 0.0F, 4.0);
      helper.assertTrue(pos != null, "Nobody on open ground");
      Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, helper.relativeVec(pos));
      Vec3 other = find(helper, feet(helper), 0.0F, 4.0);
      helper.assertTrue(other == null || !pig.getBoundingBox().inflate(0.3).contains(other), "He stands inside a pig");
      helper.assertFalse(BehindYouPlacement.isFree(helper.getLevel(), pos, null), "A spot with a pig in it counts as free");
      helper.assertTrue(BehindYouPlacement.isFree(helper.getLevel(), pos, pig), "He counts as an obstacle for himself");
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void neverLoadsChunks(GameTestHelper helper) {
      ServerLevel level = helper.getLevel();
      BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(30000, 0, 30000);
      Vec3 pos = BehindYouPlacement.find(level, Vec3.atBottomCenterOf(far), EYES, 0.0F, 6.0, RandomSource.create(1L));
      helper.assertTrue(pos == null, "He stands in a chunk that is not loaded");
      helper.assertTrue(level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) == null, "Looking for a spot loaded a chunk");
      helper.succeed();
   }
}

package com.horrortricks.peripheralfigure;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Looks for a believable place behind a player: on real ground, with room around him, and not covered by the player. */
public final class BehindYouPlacement {
   public static final double FIGURE_HEIGHT = 1.9;
   /** Wide enough for the arms of the model, so they never stick in a wall. */
   public static final double FIGURE_HALF_WIDTH = 0.4;
   private static final double FIGURE_EYE_HEIGHT = 1.62;
   private static final double CAMERA_DISTANCE = 4.0;
   private static final double PLAYER_HALF_WIDTH = 0.35;
   private static final double NEAR = 3.0;
   private static final double MAX_STEP_NEAR = 1.1;
   private static final double MAX_STEP_FAR = 1.9;
   private static final double FOOT_OFFSET = 0.25;
   private static final double UNEVEN_GROUND = 0.13;
   /** Degrees beside the player as seen from the front camera. The last two only matter where there is no room, like in a tunnel. */
   private static final double[] VIEW_ANGLES = {12.0, 15.0, 18.0, 10.0, 6.0, 2.0};
   private static final double[] DISTANCE_SHIFTS = {0.0, -0.4, 0.4};

   private BehindYouPlacement() {
   }

   @Nullable
   public static Vec3 find(Level level, Vec3 feet, double eyeHeight, float yaw, double distance, RandomSource random) {
      double firstSide = random.nextBoolean() ? 1.0 : -1.0;

      for (double viewAngle : VIEW_ANGLES) {
         for (double shift : DISTANCE_SHIFTS) {
            for (double side = firstSide; Math.abs(side) <= 1.0; side -= 2.0 * firstSide) {
               Vec3 spot = spotBehind(feet, yaw, distance + shift, viewAngle * side);
               Vec3 ground = standAt(level, spot.x, spot.z, feet.y, distance <= NEAR ? MAX_STEP_NEAR : MAX_STEP_FAR);
               if (ground != null
                  && PeripheralFigureEvents.hasLineOfSight(level, feet.add(0.0, eyeHeight, 0.0), ground.add(0.0, FIGURE_EYE_HEIGHT, 0.0))) {
                  return ground;
               }
            }
         }
      }

      return null;
   }

   /** The point behind the player that the front camera sees at the given angle beside them. */
   static Vec3 spotBehind(Vec3 feet, float yaw, double distance, double viewAngle) {
      double beside = Math.toRadians(viewAngle);
      double turn = beside + Math.asin(Mth.clamp(CAMERA_DISTANCE * Math.sin(beside) / distance, -1.0, 1.0));
      double direction = Math.toRadians(yaw + 180.0F) + turn;
      return feet.add(-Math.sin(direction) * distance, 0.0, Math.cos(direction) * distance);
   }

   /** Exact ground position at this column, or null if he could not stand there. */
   @Nullable
   static Vec3 standAt(Level level, double x, double z, double feetY, double maxStep) {
      BlockPos low = BlockPos.containing(x - 1.0, feetY - maxStep, z - 1.0);
      BlockPos high = BlockPos.containing(x + 1.0, feetY + maxStep, z + 1.0);
      if (!level.hasChunksAt(low, high)) {
         return null;
      }

      BlockHitResult floor = clipDown(level, x, z, feetY + maxStep, feetY - maxStep);
      if (floor == null || !isGround(level, floor.getBlockPos())) {
         return null;
      }

      Vec3 pos = floor.getLocation();
      for (Direction side : Direction.Plane.HORIZONTAL) {
         Direction next = side.getClockWise();
         BlockHitResult foot = clipDown(
            level,
            x + (side.getStepX() + next.getStepX()) * FOOT_OFFSET,
            z + (side.getStepZ() + next.getStepZ()) * FOOT_OFFSET,
            pos.y + UNEVEN_GROUND,
            pos.y - UNEVEN_GROUND
         );
         if (foot == null) {
            return null;
         }
      }

      return isFree(level, pos, null) ? pos : null;
   }

   /** Room for the whole body, without a block or anybody else in it. */
   public static boolean isFree(Level level, Vec3 pos, @Nullable Entity himself) {
      AABB body = new AABB(
         pos.x - FIGURE_HALF_WIDTH,
         pos.y + UNEVEN_GROUND,
         pos.z - FIGURE_HALF_WIDTH,
         pos.x + FIGURE_HALF_WIDTH,
         pos.y + FIGURE_HEIGHT,
         pos.z + FIGURE_HALF_WIDTH
      );
      return level.noCollision(body)
         && isClear(level, BlockPos.containing(pos.x, pos.y + UNEVEN_GROUND, pos.z))
         && isClear(level, BlockPos.containing(pos.x, pos.y + FIGURE_EYE_HEIGHT, pos.z))
         && level.getEntitiesOfClass(LivingEntity.class, body, other -> other != himself).isEmpty();
   }

   /** Whether the player's own body hides this point from the camera. */
   public static boolean isHiddenByPlayer(Vec3 camera, Vec3 player, Vec3 point) {
      double dx = point.x - camera.x;
      double dz = point.z - camera.z;
      double length = dx * dx + dz * dz;
      if (length < 1.0E-6) {
         return false;
      }

      double along = ((player.x - camera.x) * dx + (player.z - camera.z) * dz) / length;
      if (along <= 0.0 || along >= 1.0) {
         return false;
      }

      double offX = camera.x + dx * along - player.x;
      double offZ = camera.z + dz * along - player.z;
      return offX * offX + offZ * offZ < PLAYER_HALF_WIDTH * PLAYER_HALF_WIDTH;
   }

   @Nullable
   private static BlockHitResult clipDown(Level level, double x, double z, double from, double to) {
      BlockHitResult hit = level.clip(
         new ClipContext(new Vec3(x, from, z), new Vec3(x, to, z), Block.COLLIDER, Fluid.ANY, CollisionContext.empty())
      );
      return hit.getType() == Type.BLOCK && !hit.isInside() && hit.getDirection() == Direction.UP ? hit : null;
   }

   /** No water, no treetops, and nothing like chests or beds that nobody would stand on. */
   private static boolean isGround(Level level, BlockPos pos) {
      BlockState state = level.getBlockState(pos);
      return state.getFluidState().isEmpty() && !state.is(BlockTags.LEAVES) && !state.hasBlockEntity();
   }

   private static boolean isClear(Level level, BlockPos pos) {
      BlockState state = level.getBlockState(pos);
      return state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE) && !state.is(Blocks.POWDER_SNOW);
   }
}

package com.horrortricks.peripheralfigure.entity;

import net.minecraft.util.Mth;

/** Remembers how a player moved their head and repeats it a moment later, like a mirror that is not quite in time. */
public final class YourFacePose {
   public static final int DELAY_TICKS = 6;
   private static final float MAX_HEAD_TURN = 50.0F;
   private static final float MAX_HEAD_PITCH = 60.0F;
   /** Newest first. */
   private final float[] yaws = new float[DELAY_TICKS + 2];
   private final float[] pitches = new float[DELAY_TICKS + 2];
   private boolean ready;

   public void record(float yaw, float pitch) {
      for (int i = this.yaws.length - 1; i > 0; i--) {
         this.yaws[i] = this.ready ? this.yaws[i - 1] : yaw;
         this.pitches[i] = this.ready ? this.pitches[i - 1] : pitch;
      }

      this.yaws[0] = yaw;
      this.pitches[0] = pitch;
      this.ready = true;
   }

   public boolean isReady() {
      return this.ready;
   }

   /**
    * @param yawToFigure the direction in which the player would look straight at the figure
    * @param bodyYaw where the body of the figure points, the head cannot turn further than a real one
    */
   public float headYaw(float yawToFigure, float bodyYaw, float partialTick) {
      float playerYaw = Mth.rotLerp(partialTick, this.yaws[DELAY_TICKS + 1], this.yaws[DELAY_TICKS]);
      float mirrored = Mth.wrapDegrees(yawToFigure + 180.0F - Mth.degreesDifference(yawToFigure, playerYaw));
      return Mth.rotateIfNecessary(mirrored, bodyYaw, MAX_HEAD_TURN);
   }

   /** @param pitchToFigure the pitch at which the player would look straight at the figure */
   public float headPitch(float pitchToFigure, float partialTick) {
      float playerPitch = Mth.lerp(partialTick, this.pitches[DELAY_TICKS + 1], this.pitches[DELAY_TICKS]);
      return Mth.clamp(playerPitch - 2.0F * pitchToFigure, -MAX_HEAD_PITCH, MAX_HEAD_PITCH);
   }
}

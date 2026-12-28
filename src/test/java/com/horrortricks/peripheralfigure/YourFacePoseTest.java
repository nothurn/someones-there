package com.horrortricks.peripheralfigure;

import static org.junit.jupiter.api.Assertions.*;

import com.horrortricks.peripheralfigure.entity.YourFacePose;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

class YourFacePoseTest {
   /** The figure stands to the south (yaw 0) of the player, so its body points north. */
   private static final float TO_FIGURE = 0.0F;
   private static final float BODY = 180.0F;

   private static YourFacePose steady(float yaw, float pitch) {
      YourFacePose pose = new YourFacePose();
      pose.record(yaw, pitch);
      return pose;
   }

   private static void assertYaw(float expected, float actual) {
      assertEquals(0.0F, Mth.degreesDifference(expected, actual), 0.001F, "Expected yaw " + expected + " but was " + actual);
   }

   @Test
   void looksBackWhenThePlayerLooksAtIt() {
      assertYaw(180.0F, steady(TO_FIGURE, 0.0F).headYaw(TO_FIGURE, BODY, 0.5F));
      assertEquals(0.0F, steady(TO_FIGURE, 0.0F).headPitch(0.0F, 0.5F), 0.001F);
      // The figure stands lower: the player looks down at it, so it has to look up at the player.
      assertEquals(-20.0F, steady(TO_FIGURE, 20.0F).headPitch(20.0F, 0.5F), 0.001F);
   }

   @Test
   void turnsLikeAMirror() {
      // The player turns 30 degrees towards the west. A mirror image looks towards the west too, which is yaw 150 when facing north.
      assertYaw(150.0F, steady(30.0F, 0.0F).headYaw(TO_FIGURE, BODY, 0.0F));
      assertYaw(-150.0F, steady(-30.0F, 0.0F).headYaw(TO_FIGURE, BODY, 0.0F));
      assertEquals(-15.0F, steady(0.0F, -15.0F).headPitch(0.0F, 0.0F), 0.001F);
   }

   @Test
   void neverTurnsTheHeadFurtherThanARealPlayer() {
      assertYaw(130.0F, steady(120.0F, 0.0F).headYaw(TO_FIGURE, BODY, 0.0F));
      assertEquals(60.0F, steady(0.0F, 90.0F).headPitch(0.0F, 0.0F), 0.001F);
   }

   @Test
   void followsWithASmallDelay() {
      YourFacePose pose = steady(0.0F, 0.0F);
      for (int tick = 0; tick < YourFacePose.DELAY_TICKS; tick++) {
         pose.record(40.0F, 10.0F);
         assertYaw(180.0F, pose.headYaw(TO_FIGURE, BODY, 0.0F));
      }
      pose.record(40.0F, 10.0F);
      assertYaw(180.0F, pose.headYaw(TO_FIGURE, BODY, 0.0F));
      assertYaw(160.0F, pose.headYaw(TO_FIGURE, BODY, 0.5F));
      assertEquals(5.0F, pose.headPitch(0.0F, 0.5F), 0.001F);
      pose.record(40.0F, 10.0F);
      assertYaw(140.0F, pose.headYaw(TO_FIGURE, BODY, 0.0F));
   }
}

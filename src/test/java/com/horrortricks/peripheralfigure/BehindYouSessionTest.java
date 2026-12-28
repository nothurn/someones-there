package com.horrortricks.peripheralfigure;

import static com.horrortricks.peripheralfigure.BehindYouSession.Step.APPEAR;
import static com.horrortricks.peripheralfigure.BehindYouSession.Step.LEAVE;
import static com.horrortricks.peripheralfigure.BehindYouSession.Step.NOTHING;
import static com.horrortricks.peripheralfigure.BehindYouSession.Step.NOTICED;
import static com.horrortricks.peripheralfigure.BehindYouSession.View.BACK;
import static com.horrortricks.peripheralfigure.BehindYouSession.View.FIRST_PERSON;
import static com.horrortricks.peripheralfigure.BehindYouSession.View.FRONT;
import static org.junit.jupiter.api.Assertions.*;

import com.horrortricks.peripheralfigure.network.BehindYouOfferPayload;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BehindYouSessionTest {
   private static final BehindYouOfferPayload ALWAYS = new BehindYouOfferPayload(6.0F, 1.0F, false);
   private final RandomSource random = RandomSource.create(5L);
   private final BehindYouSession session = new BehindYouSession();

   @Test
   void nobodyIsThereInFirstPerson() {
      this.session.setOffer(new BehindYouOfferPayload(6.0F, 1.0F, true));
      for (int i = 0; i < 500; i++) {
         assertEquals(NOTHING, this.session.tick(FIRST_PERSON, false, false, this.random));
      }
      assertEquals(APPEAR, this.session.tick(BACK, false, false, this.random));
   }

   @Test
   void goneInTheSameTickThePlayerSwitchesBack() {
      this.session.setOffer(ALWAYS);
      assertEquals(APPEAR, this.session.tick(BACK, false, false, this.random));
      assertEquals(APPEAR, this.session.tick(FRONT, true, false, this.random), "Not noticed yet, so he has to be behind the player for this view too");
      assertEquals(LEAVE, this.session.tick(FIRST_PERSON, true, true, this.random));

      assertEquals(APPEAR, this.session.tick(BACK, false, false, this.random), "Nobody saw him, so he may try again");
      this.notice(BACK);
      assertEquals(LEAVE, this.session.tick(FIRST_PERSON, true, true, this.random));
   }

   @Test
   void onlyOnceUntilTheServerAllowsItAgain() {
      this.session.setOffer(ALWAYS);
      assertEquals(APPEAR, this.session.tick(FRONT, false, false, this.random));
      this.notice(FRONT);
      assertTrue(this.session.getOffer().isNone());
      this.session.tick(FIRST_PERSON, true, false, this.random);
      for (int i = 0; i < 20; i++) {
         assertEquals(NOTHING, this.session.tick(BACK, false, false, this.random));
         assertEquals(NOTHING, this.session.tick(FRONT, false, false, this.random));
         assertEquals(NOTHING, this.session.tick(FIRST_PERSON, false, false, this.random));
      }
   }

   @Test
   void aShortGlimpseDoesNotCount() {
      this.session.setOffer(ALWAYS);
      this.session.tick(FRONT, false, false, this.random);
      for (int i = 0; i < 20; i++) {
         assertEquals(NOTHING, this.session.tick(FRONT, true, i % BehindYouSession.TICKS_UNTIL_NOTICED != 0, this.random));
      }
      assertFalse(this.session.getOffer().isNone());
   }

   @Test
   void leavesWhenNobodyLooks() {
      this.session.setOffer(ALWAYS);
      this.session.tick(BACK, false, false, this.random);
      assertEquals(BehindYouSession.MAX_UNNOTICED_TICKS, this.ticksUntilLeave(BACK, false));
      assertFalse(this.session.getOffer().isNone(), "He was never seen, so the visit is not used up");

      assertEquals(APPEAR, this.session.tick(FRONT, false, false, this.random));
      this.notice(FRONT);
      assertEquals(BehindYouSession.MIN_NOTICED_TICKS, this.ticksUntilLeave(FRONT, false));
   }

   @Test
   void doesNotTurnIntoAStatue() {
      this.session.setOffer(ALWAYS);
      this.session.tick(FRONT, false, false, this.random);
      this.notice(FRONT);
      assertEquals(BehindYouSession.MAX_NOTICED_TICKS, this.ticksUntilLeave(FRONT, true));
   }

   @Test
   void leavesWhenTheServerTakesItBack() {
      this.session.setOffer(ALWAYS);
      this.session.tick(BACK, false, false, this.random);
      this.session.setOffer(BehindYouOfferPayload.NONE);
      assertEquals(LEAVE, this.session.tick(BACK, true, false, this.random));
      assertEquals(NOTHING, this.session.tick(FRONT, false, false, this.random));
   }

   @Test
   void theChanceIsRolledOncePerSwitchToThirdPerson() {
      this.session.setOffer(new BehindYouOfferPayload(6.0F, 0.3F, false));
      int visits = 0;
      for (int i = 0; i < 2000; i++) {
         boolean back = this.session.tick(BACK, false, false, this.random) == APPEAR;
         boolean front = this.session.tick(FRONT, false, false, this.random) == APPEAR;
         assertEquals(back, front, "Rolled again for the second camera");
         this.session.tick(FIRST_PERSON, false, false, this.random);
         visits += back ? 1 : 0;
      }
      assertTrue(visits > 500 && visits < 700, "Visits: " + visits);
   }

   @Test
   void theCommandWorksWhileAlreadyInThirdPerson() {
      this.session.tick(BACK, false, false, this.random);
      this.session.setOffer(new BehindYouOfferPayload(6.0F, 1.0F, true));
      assertEquals(APPEAR, this.session.tick(FRONT, false, false, this.random));
   }

   @Test
   void theSpotIsBesideThePlayerForTheFrontCamera() {
      for (double distance : new double[]{6.0, 4.2, 2.4, 1.5}) {
         for (double viewAngle : new double[]{-15.0, 10.0, 12.0}) {
            Vec3 spot = BehindYouPlacement.spotBehind(Vec3.ZERO, 0.0F, distance, viewAngle);
            assertEquals(distance, spot.length(), 1.0E-9);
            assertTrue(spot.z < 0.0, "In front of the player");
            assertEquals(Math.abs(viewAngle), Math.toDegrees(Math.atan2(Math.abs(spot.x), 4.0 - spot.z)), 1.0E-6);
         }
      }
   }

   @Test
   void thePlayersBodyCanHideHim() {
      Vec3 camera = new Vec3(0.0, 1.6, 4.0);
      assertTrue(BehindYouPlacement.isHiddenByPlayer(camera, Vec3.ZERO, new Vec3(0.2, 1.6, -5.0)));
      assertFalse(BehindYouPlacement.isHiddenByPlayer(camera, Vec3.ZERO, new Vec3(2.0, 1.6, -5.0)));
      assertFalse(BehindYouPlacement.isHiddenByPlayer(camera, Vec3.ZERO, new Vec3(0.0, 1.6, 2.0)), "He is between the camera and the player");
   }

   private void notice(BehindYouSession.View view) {
      for (int i = 1; i < BehindYouSession.TICKS_UNTIL_NOTICED; i++) {
         assertEquals(NOTHING, this.session.tick(view, true, true, this.random));
      }
      assertEquals(NOTICED, this.session.tick(view, true, true, this.random));
   }

   private int ticksUntilLeave(BehindYouSession.View view, boolean inView) {
      for (int i = 1; i < 1000; i++) {
         if (this.session.tick(view, true, inView, this.random) == LEAVE) {
            return i;
         }
      }
      return -1;
   }
}

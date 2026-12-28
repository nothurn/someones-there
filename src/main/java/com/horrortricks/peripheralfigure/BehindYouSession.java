package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.network.BehindYouOfferPayload;
import net.minecraft.util.RandomSource;

/** Follows the camera of one player and says when he appears behind them and when he is gone again. */
public final class BehindYouSession {
   /** In view for less than this does not count, he may have been a trick of the eye. */
   public static final int TICKS_UNTIL_NOTICED = 5;
   public static final int MAX_UNNOTICED_TICKS = 100;
   public static final int MIN_NOTICED_TICKS = 20;
   public static final int MAX_NOTICED_TICKS = 200;
   private BehindYouOfferPayload offer = BehindYouOfferPayload.NONE;
   private View view = View.FIRST_PERSON;
   private boolean hisTurn;
   private boolean noticed;
   private int inViewTicks;
   private int standingTicks;

   public void setOffer(BehindYouOfferPayload offer) {
      this.offer = offer;
      if (offer.isNone()) {
         this.hisTurn = false;
      }
   }

   public BehindYouOfferPayload getOffer() {
      return this.offer;
   }

   /**
    * Called once per tick.
    *
    * @param standing whether he is there at the moment
    * @param inView whether the camera can really see him
    */
   public Step tick(View now, boolean standing, boolean inView, RandomSource random) {
      View before = this.view;
      this.view = now;
      if (now == View.FIRST_PERSON) {
         this.hisTurn = false;
         this.noticed = false;
         return standing ? Step.LEAVE : Step.NOTHING;
      }

      boolean changed = now != before;
      if (before == View.FIRST_PERSON || changed && this.offer.forced()) {
         this.hisTurn = !this.offer.isNone() && (this.offer.forced() || random.nextFloat() < this.offer.chance());
         this.noticed &= !this.hisTurn;
      }

      if (changed && this.hisTurn) {
         this.inViewTicks = 0;
         this.standingTicks = 0;
         return Step.APPEAR;
      }

      if (!standing) {
         return Step.NOTHING;
      }

      this.standingTicks++;
      if (this.noticed) {
         return this.standingTicks >= MAX_NOTICED_TICKS || !inView && this.standingTicks >= MIN_NOTICED_TICKS ? Step.LEAVE : Step.NOTHING;
      }

      if (!this.hisTurn) {
         return Step.LEAVE;
      }

      this.inViewTicks = inView ? this.inViewTicks + 1 : 0;
      if (this.inViewTicks >= TICKS_UNTIL_NOTICED) {
         this.noticed = true;
         this.hisTurn = false;
         this.standingTicks = 0;
         this.offer = BehindYouOfferPayload.NONE;
         return Step.NOTICED;
      }

      return !inView && this.standingTicks >= MAX_UNNOTICED_TICKS ? Step.LEAVE : Step.NOTHING;
   }

   public enum View {
      FIRST_PERSON,
      BACK,
      FRONT
   }

   public enum Step {
      NOTHING,
      APPEAR,
      NOTICED,
      LEAVE
   }
}

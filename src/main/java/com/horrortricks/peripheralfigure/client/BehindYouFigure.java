package com.horrortricks.peripheralfigure.client;

import com.horrortricks.peripheralfigure.PeripheralFigureConfig;
import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.horrortricks.peripheralfigure.registry.PeripheralFigureEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Exists only in this player's game, never on the server, and is never drawn in first person. */
final class BehindYouFigure extends PeripheralFigureEntity {
   private static final double TOO_CLOSE_TO_CAMERA = 0.8;
   /** Real entities count up from 0, so numbers far below can never replace one of them. */
   private static int nextId = -1_500_000_000;
   private final LocalPlayer player;

   BehindYouFigure(ClientLevel level, LocalPlayer player, Vec3 pos) {
      super(PeripheralFigureEntities.PERIPHERAL_FIGURE.get(), level);
      while (level.getEntity(nextId) != null) {
         nextId--;
      }

      this.setId(nextId);
      this.player = player;
      this.setPos(pos);
      this.anchorHere();
      this.lookAtPlayer();
      if (PeripheralFigureConfig.HEAD_TILT_ENABLED.get() && this.random.nextBoolean()) {
         float tilt = PeripheralFigureConfig.HEAD_TILT_DEGREES.get().floatValue();
         this.setHeadTiltDegrees(this.random.nextBoolean() ? tilt : -tilt);
      }
   }

   private void lookAtPlayer() {
      Vec3 toPlayer = this.player.getEyePosition().subtract(this.getEyePosition());
      float yaw = (float)Math.toDegrees(Mth.atan2(-toPlayer.x, toPlayer.z));
      this.setYRot(yaw);
      this.setYBodyRot(yaw);
      this.setYHeadRot(yaw);
      this.setXRot((float)Mth.clamp(-Math.toDegrees(Mth.atan2(toPlayer.y, toPlayer.horizontalDistance())), -50.0, 50.0));
      this.setOldPosAndRot();
      this.yBodyRotO = yaw;
      this.yHeadRotO = yaw;
   }

   @Override
   public void tick() {
      super.tick();
      this.updateHeadTracking(this.player);
   }

   @Override
   public boolean shouldRender(double cameraX, double cameraY, double cameraZ) {
      double dx = cameraX - this.getX();
      double dz = cameraZ - this.getZ();
      return !Minecraft.getInstance().options.getCameraType().isFirstPerson()
         && dx * dx + dz * dz > TOO_CLOSE_TO_CAMERA * TOO_CLOSE_TO_CAMERA
         && super.shouldRender(cameraX, cameraY, cameraZ);
   }
}

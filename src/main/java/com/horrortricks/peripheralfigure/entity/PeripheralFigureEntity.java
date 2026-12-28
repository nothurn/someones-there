package com.horrortricks.peripheralfigure.entity;

import com.horrortricks.peripheralfigure.PeripheralFigureConfig;
import com.horrortricks.peripheralfigure.PeripheralFigureEvents;
import com.horrortricks.peripheralfigure.PeripheralFigureNetwork;
import com.horrortricks.peripheralfigure.network.YourFacePayload;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class PeripheralFigureEntity extends LivingEntity {
   public static final EntityDataAccessor<Boolean> DATA_LIGHTNING_SILHOUETTE = SynchedEntityData.defineId(
      PeripheralFigureEntity.class, EntityDataSerializers.BOOLEAN
   );
   public static final EntityDataAccessor<Float> DATA_HEAD_TILT_DEG = SynchedEntityData.defineId(
      PeripheralFigureEntity.class, EntityDataSerializers.FLOAT
   );
   private static final float MAX_HEAD_YAW_OFFSET_DEGREES = 50.0F;
   private static final float MAX_HEAD_PITCH_DEGREES = 50.0F;
   private static final float HEAD_TURN_SPEED_DEGREES_PER_TICK = 10.0F;
   private static final float BODY_TURN_SPEED_DEGREES_PER_TICK = 4.0F;
   private static final double YOUR_FACE_MIN_DISTANCE = 3.0;
   private static final long WAITING_TICKS = 1200L;
   private long ageInTicks;
   @Nullable
   private UUID targetPlayerUuid;
   private double anchorX;
   private double anchorY;
   private double anchorZ;
   private boolean anchorSet;
   private int lightningLifetimeTicks;
   private boolean lingerVariant;
   private boolean waiting;
   private int lingerTicksElapsed;
   private boolean yourFace;
   private boolean yourFaceSeen;
   private int yourFaceTicksElapsed;
   /** Only set in the game of a player, see showFaceOf. */
   @Nullable
   private UUID yourFacePlayer;
   @Nullable
   private YourFacePose yourFacePose;

   public PeripheralFigureEntity(EntityType<? extends PeripheralFigureEntity> type, Level level) {
      super(type, level);
      this.setNoGravity(true);
      this.noPhysics = true;
      this.blocksBuilding = false;
      this.setSilent(true);
   }

   public void anchorHere() {
      this.anchorX = this.getX();
      this.anchorY = this.getY();
      this.anchorZ = this.getZ();
      this.anchorSet = true;
   }

   public void setTargetPlayer(UUID uuid) {
      this.targetPlayerUuid = uuid;
   }

   public void markAsLightningSilhouette(int lifetimeTicks) {
      this.entityData.set(DATA_LIGHTNING_SILHOUETTE, true);
      this.lightningLifetimeTicks = lifetimeTicks;
   }

   public boolean isLightningSilhouette() {
      return this.entityData.get(DATA_LIGHTNING_SILHOUETTE);
   }

   public void markAsLingerVariant() {
      this.lingerVariant = true;
   }

   /**
    * The point of the figure that has to be looked at. Usually the middle of the body. One that waits stands so close that the middle and the
    * face are far apart, so there any height counts.
    */
   private Vec3 lookedAtPoint(Vec3 eyes, Vec3 view) {
      double height = this.getEyeHeight() * 0.5;
      if (this.waiting) {
         double distance = Math.sqrt(Mth.square(this.getX() - eyes.x) + Mth.square(this.getZ() - eyes.z));
         double flat = Math.max(0.05, Math.sqrt(view.x * view.x + view.z * view.z));
         height = Mth.clamp(eyes.y + view.y / flat * distance - this.getY(), 0.0, this.getEyeHeight());
      }
      return this.position().add(0.0, height, 0.0);
   }

   /** Something has already told the player that somebody is coming, so there is more time to turn around. */
   public void waitForPlayer() {
      this.waiting = true;
   }

   /** After loading a world nobody would know any more whom he waits for. */
   @Override
   public boolean shouldBeSaved() {
      return !this.waiting && super.shouldBeSaved();
   }

   /** Has to be called before the figure is added to the world. */
   public void markAsYourFace() {
      this.yourFace = true;
   }

   public boolean isYourFace() {
      return this.yourFace;
   }

   /** Called in the game of a player when the server says whom this figure looks like. */
   public void showFaceOf(UUID player) {
      this.yourFacePlayer = player;
      this.yourFacePose = new YourFacePose();
   }

   @Nullable
   public UUID getYourFacePlayer() {
      return this.yourFacePlayer;
   }

   @Nullable
   public YourFacePose getYourFacePose() {
      return this.yourFacePose;
   }

   /** Goes out together with the figure itself, so nobody sees it change. Older versions of the mod just show the normal figure. */
   @Override
   public void sendPairingData(ServerPlayer player, Consumer<CustomPacketPayload> bundleBuilder) {
      super.sendPairingData(player, bundleBuilder);
      if (this.yourFace && this.targetPlayerUuid != null && PeripheralFigureNetwork.canReceive(player, YourFacePayload.TYPE)) {
         bundleBuilder.accept(new YourFacePayload(this.getId(), this.targetPlayerUuid));
      }
   }

   public void setHeadTiltDegrees(float degrees) {
      this.entityData.set(DATA_HEAD_TILT_DEG, Mth.clamp(degrees, -35.0F, 35.0F));
   }

   public float getHeadTiltDegrees() {
      return this.entityData.get(DATA_HEAD_TILT_DEG);
   }

   public void tick() {
      super.tick();
      if (!this.getDeltaMovement().equals(Vec3.ZERO)) {
         this.setDeltaMovement(Vec3.ZERO);
      }

      if (this.anchorSet && (this.getX() != this.anchorX || this.getY() != this.anchorY || this.getZ() != this.anchorZ)) {
         super.setPos(this.anchorX, this.anchorY, this.anchorZ);
      }

      if (this.yourFacePose != null) {
         Player original = this.level().getPlayerByUUID(this.yourFacePlayer);
         if (original != null) {
            this.yourFacePose.record(original.getYHeadRot(), original.getXRot());
         }
      }

      if (!this.level().isClientSide()) {
         this.ageInTicks++;
         if (this.isLightningSilhouette()) {
            if (this.ageInTicks >= this.lightningLifetimeTicks) {
               this.discard();
            }
         } else {
            Player target = this.targetPlayerUuid != null ? this.level().getPlayerByUUID(this.targetPlayerUuid) : null;
            boolean inSight = target != null && PeripheralFigureEvents.hasLineOfSight(this.level(), target.getEyePosition(), this.getEyePosition());
            // Somebody who is waiting does not mind a wall in between for a moment.
            if (target == null || (this.waiting ? !target.isAlive() : !inSight)) {
               this.discard();
            } else if (this.yourFace && this.distanceToSqr(target) < YOUR_FACE_MIN_DISTANCE * YOUR_FACE_MIN_DISTANCE) {
               this.discard();
            } else {
               this.updateHeadTracking(target);
               Vec3 viewVector = target.getViewVector(1.0F);
               Vec3 toFigure = this.lookedAtPoint(target.getEyePosition(), viewVector).subtract(target.getEyePosition()).normalize();
               double cosAngle = Mth.clamp(toFigure.dot(viewVector), -1.0, 1.0);
               double angleDegrees = inSight ? Math.toDegrees(Math.acos(cosAngle)) : 180.0;
               if (this.yourFace && !this.yourFaceSeen && angleDegrees <= (Double)PeripheralFigureConfig.DISAPPEAR_ANGLE_DEGREES.get()) {
                  this.yourFaceSeen = true;
                  PeripheralFigureEvents.onYourFaceSeen(target);
               }

               if (this.yourFaceSeen) {
                  // Copying the head movement makes the player look around, so the time keeps running.
                  if (++this.yourFaceTicksElapsed >= (Integer)PeripheralFigureConfig.YOUR_FACE_LOOK_TICKS.get()) {
                     this.discard();
                  }
               } else if (angleDegrees <= (Double)PeripheralFigureConfig.DISAPPEAR_ANGLE_DEGREES.get()) {
                  if (this.lingerVariant) {
                     this.lingerTicksElapsed++;
                     if (this.lingerTicksElapsed >= (Integer)PeripheralFigureConfig.LINGER_VARIANT_DELAY_TICKS.get()) {
                        this.discard();
                     }
                  } else {
                     this.discard();
                  }
               } else {
                  if (this.lingerVariant) {
                     this.lingerTicksElapsed = 0;
                  }

                  if (this.ageInTicks >= (this.waiting ? WAITING_TICKS : (Long)PeripheralFigureConfig.LOOK_AWAY_TIMEOUT_TICKS.get())) {
                     if (this.targetPlayerUuid != null) {
                        PeripheralFigureEvents.onTimeoutDespawn(this.level(), this.targetPlayerUuid, this.random);
                     }

                     this.discard();
                  }
               }
            }
         }
      }
   }

   protected void updateHeadTracking(Player target) {
      double dx = target.getX() - this.getX();
      double dz = target.getZ() - this.getZ();
      double dy = target.getEyeY() - this.getEyeY();
      double horizontalDist = Math.sqrt(dx * dx + dz * dz);
      float targetYHeadRot = (float)(Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
      float targetXRot = Mth.clamp((float)(-(Mth.atan2(dy, horizontalDist) * (180.0 / Math.PI))), -50.0F, 50.0F);
      float bodyRot = this.yBodyRot;
      float headOffset = Mth.degreesDifference(bodyRot, targetYHeadRot);
      if (Math.abs(headOffset) > 50.0F) {
         bodyRot = rotateTowards(bodyRot, targetYHeadRot, 4.0F);
         this.setYBodyRot(bodyRot);
         this.setYRot(bodyRot);
      }

      float newHeadRot = rotateTowards(this.getYHeadRot(), targetYHeadRot, 10.0F);
      newHeadRot = Mth.rotateIfNecessary(newHeadRot, bodyRot, 50.0F);
      this.setYHeadRot(newHeadRot);
      this.setXRot(rotateTowards(this.getXRot(), targetXRot, 10.0F));
   }

   private static float rotateTowards(float from, float to, float maxDelta) {
      float diff = Mth.clamp(Mth.degreesDifference(from, to), -maxDelta, maxDelta);
      return from + diff;
   }

   public boolean isInvulnerableTo(DamageSource damageSource) {
      return true;
   }

   public void knockback(double strength, double x, double z) {
   }

   public boolean isPushedByFluid() {
      return false;
   }

   public boolean isPickable() {
      return false;
   }

   public boolean isPushable() {
      return false;
   }

   protected void doPush(Entity entity) {
   }

   public InteractionResult interact(Player player, InteractionHand hand) {
      return InteractionResult.PASS;
   }

   @Nullable
   protected SoundEvent getHurtSound(DamageSource damageSource) {
      return null;
   }

   @Nullable
   protected SoundEvent getDeathSound() {
      return null;
   }

   public Iterable<ItemStack> getArmorSlots() {
      return List.of();
   }

   public ItemStack getItemBySlot(EquipmentSlot slot) {
      return ItemStack.EMPTY;
   }

   public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
   }

   public HumanoidArm getMainArm() {
      return HumanoidArm.RIGHT;
   }

   protected void defineSynchedData(Builder builder) {
      super.defineSynchedData(builder);
      builder.define(DATA_LIGHTNING_SILHOUETTE, false);
      builder.define(DATA_HEAD_TILT_DEG, 0.0F);
   }

   public void addAdditionalSaveData(CompoundTag compound) {
      compound.putLong("AgeInTicks", this.ageInTicks);
      compound.putBoolean("LightningSilhouette", this.isLightningSilhouette());
      compound.putFloat("HeadTiltDeg", this.getHeadTiltDegrees());
      compound.putBoolean("YourFace", this.yourFace);
      compound.putBoolean("AnchorSet", this.anchorSet);
      if (this.anchorSet) {
         compound.putDouble("AnchorX", this.anchorX);
         compound.putDouble("AnchorY", this.anchorY);
         compound.putDouble("AnchorZ", this.anchorZ);
      }
      if (this.targetPlayerUuid != null) {
         compound.putUUID("TargetPlayer", this.targetPlayerUuid);
      }
   }

   public void readAdditionalSaveData(CompoundTag compound) {
      this.ageInTicks = compound.getLong("AgeInTicks");
      this.entityData.set(DATA_LIGHTNING_SILHOUETTE, compound.getBoolean("LightningSilhouette"));
      this.entityData.set(DATA_HEAD_TILT_DEG, compound.contains("HeadTiltDeg") ? compound.getFloat("HeadTiltDeg") : 0.0F);
      this.yourFace = compound.getBoolean("YourFace");
      this.anchorSet = compound.getBoolean("AnchorSet");
      if (this.anchorSet) {
         this.anchorX = compound.getDouble("AnchorX");
         this.anchorY = compound.getDouble("AnchorY");
         this.anchorZ = compound.getDouble("AnchorZ");
      }
      if (compound.hasUUID("TargetPlayer")) {
         this.targetPlayerUuid = compound.getUUID("TargetPlayer");
      }
   }
}

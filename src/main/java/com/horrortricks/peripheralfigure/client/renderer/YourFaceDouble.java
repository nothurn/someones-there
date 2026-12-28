package com.horrortricks.peripheralfigure.client.renderer;

import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.horrortricks.peripheralfigure.entity.YourFacePose;
import com.mojang.authlib.GameProfile;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * A player that is only drawn and never added to the world. The game draws it like the real one, with the same skin,
 * arms, outer layer, armor and items, and falls back to the default skin of that player when there is no other.
 */
final class YourFaceDouble extends RemotePlayer {
   YourFaceDouble(ClientLevel level, GameProfile profile) {
      super(level, profile);
   }

   void follow(PeripheralFigureEntity figure, @Nullable Player original, float partialTick) {
      this.setPos(figure.position());
      this.xCloak = this.xCloakO = this.getX();
      this.yCloak = this.yCloakO = this.getY();
      this.zCloak = this.zCloakO = this.getZ();
      this.tickCount = figure.tickCount;
      if (original != null) {
         this.copyLooks(original);
      }

      float body = Mth.rotLerp(partialTick, figure.yBodyRotO, figure.yBodyRot);
      float yaw = Mth.rotLerp(partialTick, figure.yHeadRotO, figure.yHeadRot);
      float pitch = Mth.lerp(partialTick, figure.xRotO, figure.getXRot());
      YourFacePose pose = figure.getYourFacePose();
      if (original != null && pose != null && pose.isReady()) {
         Vec3 toFigure = figure.getEyePosition(partialTick).subtract(original.getEyePosition(partialTick));
         yaw = pose.headYaw((float)Math.toDegrees(Mth.atan2(-toFigure.x, toFigure.z)), body, partialTick);
         pitch = pose.headPitch((float)-Math.toDegrees(Mth.atan2(toFigure.y, toFigure.horizontalDistance())), partialTick);
      }

      this.setYRot(yaw);
      this.setXRot(pitch);
      this.setYBodyRot(body);
      this.setYHeadRot(yaw);
      this.setOldPosAndRot();
      this.yBodyRotO = body;
      this.yHeadRotO = yaw;
   }

   private void copyLooks(Player original) {
      this.getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, original.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
      this.setMainArm(original.getMainArm());
      for (EquipmentSlot slot : EquipmentSlot.values()) {
         if (slot != EquipmentSlot.BODY) {
            ItemStack worn = original.getItemBySlot(slot);
            if (!ItemStack.matches(worn, this.getItemBySlot(slot))) {
               this.setItemSlot(slot, worn.copy());
            }
         }
      }

      if (original instanceof AbstractClientPlayer player) {
         this.elytraRotX = player.elytraRotX;
         this.elytraRotY = player.elytraRotY;
         this.elytraRotZ = player.elytraRotZ;
      }
   }
}

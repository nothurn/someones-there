package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.horrortricks.peripheralfigure.network.BehindYouOfferPayload;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("peripheralfigure")
@PrefixGameTestTemplate(false)
public final class BehindYouGameTests {
   private static final String NEXT = PeripheralFigureProgress.BEHIND_YOU_NEXT;

   private static ServerPlayer join(GameTestHelper helper, boolean hasMod) {
      return TestPlayers.join(helper.getLevel(), helper.absoluteVec(new Vec3(9.5, 1.0, 9.5)), hasMod);
   }

   private static void endPause(ServerPlayer player) {
      PeripheralFigureProgress.startPause(player, NEXT, player.level().getGameTime(), 0L);
   }

   private static long pauseLeft(ServerPlayer player) {
      CompoundTag data = player.getPersistentData().getCompound("PlayerPersisted").getCompound("peripheralfigure_progress");
      return data.getLong(NEXT) - player.level().getGameTime();
   }

   private static List<BehindYouOfferPayload> offers(ServerPlayer player) {
      return TestPlayers.received(player, BehindYouOfferPayload.class);
   }

   @GameTest(template = "empty_room")
   public static void waitsBeforeTheFirstVisit(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureBehindYou.update(player);
      helper.assertTrue(offers(player).isEmpty(), "He is there right after the first join");
      helper.assertTrue(pauseLeft(player) == 18000L, "First pause is " + pauseLeft(player));
      TestPlayers.leave(player);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void comesCloserEveryTimeAndThenStaysAway(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      float last = 100.0F;
      for (int step = 0; step < PeripheralFigureBehindYou.STEPS; step++) {
         endPause(player);
         PeripheralFigureBehindYou.update(player);
         PeripheralFigureBehindYou.update(player);
         List<BehindYouOfferPayload> offers = offers(player);
         helper.assertTrue(offers.size() == 1, "Expected one message on step " + step + " but got " + offers);
         BehindYouOfferPayload offer = offers.get(0);
         helper.assertTrue(offer.distance() < last && offer.chance() == 0.3F && !offer.forced(), "Wrong offer on step " + step + ": " + offer);
         last = offer.distance();
         PeripheralFigureBehindYou.onSeen(player);
         helper.assertTrue(offers(player).equals(List.of(BehindYouOfferPayload.NONE)), "The offer is not taken back after step " + step);
         long pause = step == PeripheralFigureBehindYou.STEPS - 1 ? 108000L : 36000L;
         helper.assertTrue(pauseLeft(player) == pause, "Pause after step " + step + " is " + pauseLeft(player));
         PeripheralFigureBehindYou.update(player);
         helper.assertTrue(offers(player).isEmpty(), "He comes back without a pause");
      }
      helper.assertTrue(last == 1.5F, "Closest visit is at " + last);
      helper.assertTrue(PeripheralFigureProgress.getBehindYouStep(player) == 0, "He does not start from afar again");
      TestPlayers.leave(player);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void everyPlayerHasTheirOwnProgress(GameTestHelper helper) {
      ServerPlayer first = join(helper, true);
      ServerPlayer second = join(helper, true);
      endPause(first);
      endPause(second);
      PeripheralFigureBehindYou.update(first);
      PeripheralFigureBehindYou.update(second);
      offers(first);
      offers(second);
      PeripheralFigureBehindYou.onSeen(first);
      helper.assertTrue(PeripheralFigureProgress.getBehindYouStep(first) == 1, "No progress for the player who saw him");
      helper.assertTrue(PeripheralFigureProgress.getBehindYouStep(second) == 0, "Progress for a player who did not see him");
      helper.assertTrue(offers(second).isEmpty(), "The other player was told about it");
      TestPlayers.leave(first);
      TestPlayers.leave(second);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void playersWithoutTheModAreLeftAlone(GameTestHelper helper) {
      ServerPlayer player = join(helper, false);
      endPause(player);
      PeripheralFigureBehindYou.update(player);
      helper.assertFalse(PeripheralFigureBehindYou.force(player, 1), "The command claims to work without the mod");
      PeripheralFigureBehindYou.onSeen(player);
      helper.assertTrue(offers(player).isEmpty(), "Something was sent to a player without the mod");
      helper.assertTrue(PeripheralFigureProgress.getBehindYouStep(player) == 0, "Progress without an offer");
      TestPlayers.leave(player);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void progressSurvivesRestartAndDeath(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      PeripheralFigureProgress.setBehindYouStep(player, 4);
      PeripheralFigureProgress.startPause(player, NEXT, player.level().getGameTime(), 1234L);
      CompoundTag saved = player.saveWithoutId(new CompoundTag());

      ServerPlayer loaded = join(helper, true);
      loaded.load(saved);
      helper.assertTrue(PeripheralFigureProgress.getBehindYouStep(loaded) == 4 && pauseLeft(loaded) == 1234L, "Lost after a restart");

      ServerPlayer respawned = join(helper, true);
      respawned.restoreFrom(player, false);
      helper.assertTrue(PeripheralFigureProgress.getBehindYouStep(respawned) == 4 && pauseLeft(respawned) == 1234L, "Lost after death");
      TestPlayers.leave(player);
      TestPlayers.leave(loaded);
      TestPlayers.leave(respawned);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void notWhileTheOtherOneIsThere(GameTestHelper helper) throws Exception {
      ServerPlayer player = join(helper, true);
      endPause(player);
      helper.assertFalse(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Nothing offered, the test proves nothing");
      PeripheralFigureEntity figure = new PeripheralFigureEntity(
         com.horrortricks.peripheralfigure.registry.PeripheralFigureEntities.PERIPHERAL_FIGURE.get(), helper.getLevel()
      );
      figure.setPos(player.position().add(5.0, 0.0, 0.0));
      figure.setTargetPlayer(player.getUUID());
      helper.getLevel().addFreshEntity(figure);
      activeFigures().put(player.getUUID(), figure.getId());
      helper.assertTrue(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Two of them at the same time");
      figure.discard();
      helper.assertFalse(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Still blocked after the other one left");
      TestPlayers.leave(player);
      helper.succeed();
   }

   @GameTest(template = "empty_room")
   public static void commandPreparesTheChosenStep(GameTestHelper helper) {
      ServerPlayer player = join(helper, true);
      CommandSourceStack operator = helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput();
      String command = "peripheralfigure debug behind " + player.getScoreboardName() + " 6";
      helper.getLevel().getServer().getCommands().performPrefixedCommand(operator.withPermission(1), command);
      helper.assertTrue(offers(player).isEmpty(), "The command works without operator rights");
      helper.getLevel().getServer().getCommands().performPrefixedCommand(operator, command);
      helper.assertTrue(offers(player).equals(List.of(new BehindYouOfferPayload(1.5F, 1.0F, true))), "The command did not prepare step 6");
      PeripheralFigureBehindYou.onSeen(player);
      PeripheralFigureBehindYou.update(player);
      helper.assertTrue(offers(player).equals(List.of(BehindYouOfferPayload.NONE)), "The command keeps going after one visit");
      TestPlayers.leave(player);
      helper.succeed();
   }

   /** Changes the config, so it runs in a batch of its own. */
   @GameTest(template = "empty_room", batch = "behindYouSwitches")
   public static void switchesAndHauntedCoreAreRespected(GameTestHelper helper) throws Exception {
      ServerPlayer player = join(helper, true);
      try {
         endPause(player);
         PeripheralFigureBehindYou.update(player);
         helper.assertTrue(offers(player).size() == 1, "Nothing offered, the test proves nothing");

         PeripheralFigureConfig.BEHIND_YOU_ENABLED.set(false);
         PeripheralFigureBehindYou.update(player);
         helper.assertTrue(offers(player).equals(List.of(BehindYouOfferPayload.NONE)), "Still allowed although it is switched off");
         PeripheralFigureConfig.BEHIND_YOU_ENABLED.set(true);
         helper.assertFalse(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Not allowed although it is switched on again");

         PeripheralFigureConfig.ENABLED.set(false);
         helper.assertTrue(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Ignores the main switch");
         PeripheralFigureConfig.ENABLED.set(true);

         PeripheralFigureHauntedBridge.isAutoTriggerAllowed();
         HauntedCoreStandIn.install(false, 1.0);
         helper.assertTrue(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Ignores the switch of Haunted Core");
         HauntedCoreStandIn.install(true, 0.0);
         helper.assertTrue(PeripheralFigureBehindYou.currentOffer(player).isNone(), "Ignores an intensity of 0");
         HauntedCoreStandIn.install(true, 2.0);
         helper.assertTrue(PeripheralFigureBehindYou.currentOffer(player).chance() == 0.6F, "Ignores the intensity of Haunted Core");
      } finally {
         HauntedCoreStandIn.remove();
         PeripheralFigureConfig.ENABLED.set(true);
         PeripheralFigureConfig.BEHIND_YOU_ENABLED.set(true);
      }
      TestPlayers.leave(player);
      helper.succeed();
   }

   @SuppressWarnings("unchecked")
   private static java.util.Map<UUID, Integer> activeFigures() throws ReflectiveOperationException {
      Field field = PeripheralFigureEvents.class.getDeclaredField("ACTIVE_FIGURE_ENTITY_ID");
      field.setAccessible(true);
      return (java.util.Map<UUID, Integer>)field.get(null);
   }
}

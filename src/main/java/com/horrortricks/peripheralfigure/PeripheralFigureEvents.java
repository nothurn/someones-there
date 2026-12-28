package com.horrortricks.peripheralfigure;

import com.horrortricks.peripheralfigure.entity.PeripheralFigureEntity;
import com.horrortricks.peripheralfigure.network.YourFacePayload;
import com.horrortricks.peripheralfigure.registry.PeripheralFigureEntities;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent.Post;
import org.slf4j.Logger;

@EventBusSubscriber(modid = "peripheralfigure")
public final class PeripheralFigureEvents {
   private static final int DEBUG_COMMAND_PERMISSION_LEVEL = 2;
   private static final int MAX_GROUND_SEARCH = 8;
   public static final int PRIMARY_CANDIDATE_ATTEMPTS = 8;
   public static final int FALLBACK_CANDIDATE_ATTEMPTS = 4;
   public static final long FAILED_SPAWN_RETRY_MIN_TICKS = 200L;
   public static final long FAILED_SPAWN_RETRY_MAX_TICKS = 400L;
   static final double FIGURE_EYE_HEIGHT = 1.62;
   private static final double YOUR_FACE_MIN_DISTANCE = 6.0;
   private static final double YOUR_FACE_MAX_DISTANCE = 10.0;
   private static final double OPPOSITE_SIDE_WEIGHT_BONUS = 8.0;
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final Map<UUID, Long> NEXT_ALLOWED_SPAWN_GAME_TIME = new HashMap<>();
   private static final Map<UUID, Integer> ACTIVE_FIGURE_ENTITY_ID = new HashMap<>();
   private static final Map<UUID, Long> SCHEDULED_SECOND_APPEARANCE_GAME_TIME = new HashMap<>();
   private static final Map<UUID, Long> NEXT_ALLOWED_LINGER_GAME_TIME = new HashMap<>();

   private PeripheralFigureEvents() {
   }

   @SubscribeEvent
   public static void onLevelTick(Post event) {
      if (event.getLevel() instanceof ServerLevel level && (Boolean)PeripheralFigureConfig.ENABLED.get()) {
         PeripheralFigureConfig.migrateLegacyDefaultsIfNeeded();
         if (!PeripheralFigureHauntedBridge.isAutoTriggerAllowed()) {
            return;
         }

         long gameTime = level.getGameTime();
         double globalIntensity = PeripheralFigureHauntedBridge.getGlobalIntensity();
         if (globalIntensity <= 0.0) {
            return;
         }

         for (ServerPlayer player : level.players()) {
            UUID id = player.getUUID();
            if (!hasActiveFigure(level, id)) {
               Long scheduledSecond = SCHEDULED_SECOND_APPEARANCE_GAME_TIME.get(id);
               if (scheduledSecond != null) {
                  if (gameTime >= scheduledSecond) {
                     SCHEDULED_SECOND_APPEARANCE_GAME_TIME.remove(id);
                     boolean spawned = trySpawn(level, player, player.getRandom(), false, false);
                     long delay = computeNextCooldownTicks(spawned, cooldownTicksFor(player), player.getRandom());
                     NEXT_ALLOWED_SPAWN_GAME_TIME.put(id, safeFutureTick(gameTime, delay));
                  }
               } else {
                  Long nextAllowed = NEXT_ALLOWED_SPAWN_GAME_TIME.get(id);
                  if (nextAllowed == null || gameTime >= nextAllowed) {
                     double chance = (Double)PeripheralFigureConfig.SPAWN_CHANCE_PER_TICK.get() * globalIntensity;
                     if (PeripheralFigureAloneCheck.isAlone(player)) {
                        chance *= PeripheralFigureConfig.ALONE_SPAWN_CHANCE_MULTIPLIER.get();
                     }

                     chance = Mth.clamp(chance, 0.0, 1.0);
                     if (player.getRandom().nextDouble() < chance) {
                        boolean spawned = trySpawn(level, player, player.getRandom(), false, false);
                        long delay = computeNextCooldownTicks(spawned, cooldownTicksFor(player), player.getRandom());
                        NEXT_ALLOWED_SPAWN_GAME_TIME.put(id, safeFutureTick(gameTime, delay));
                     }
                  }
               }
            }
         }
      }
   }

   public static long computeNextCooldownTicks(boolean spawned, long successCooldownTicks, RandomSource random) {
      if (spawned) {
         return Math.max(0L, successCooldownTicks);
      }
      return randomInclusive(random, FAILED_SPAWN_RETRY_MIN_TICKS, FAILED_SPAWN_RETRY_MAX_TICKS);
   }

   public static boolean isLightLevelAcceptable(int lightLevel, int minLightLevel) {
      return lightLevel >= minLightLevel;
   }

   private static long cooldownTicksFor(ServerPlayer player) {
      long cooldown = (Long)PeripheralFigureConfig.SPAWN_COOLDOWN_TICKS.get();
      if (PeripheralFigureAloneCheck.isAlone(player)) {
         cooldown = Math.round(cooldown * (Double)PeripheralFigureConfig.ALONE_COOLDOWN_MULTIPLIER.get());
      }

      return cooldown;
   }

   @SubscribeEvent
   public static void onPlayerLoggedOut(PlayerLoggedOutEvent event) {
      UUID id = event.getEntity().getUUID();
      NEXT_ALLOWED_SPAWN_GAME_TIME.remove(id);
      ACTIVE_FIGURE_ENTITY_ID.remove(id);
      SCHEDULED_SECOND_APPEARANCE_GAME_TIME.remove(id);
      NEXT_ALLOWED_LINGER_GAME_TIME.remove(id);
   }

   @SubscribeEvent
   public static void onServerStopped(ServerStoppedEvent event) {
      NEXT_ALLOWED_SPAWN_GAME_TIME.clear();
      ACTIVE_FIGURE_ENTITY_ID.clear();
      SCHEDULED_SECOND_APPEARANCE_GAME_TIME.clear();
      NEXT_ALLOWED_LINGER_GAME_TIME.clear();
   }

   @SubscribeEvent
   public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
      if (event.getEntity() instanceof LightningBolt bolt && event.getLevel() instanceof ServerLevel level) {
         if ((Boolean)PeripheralFigureConfig.ENABLED.get()
            && (Boolean)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_ENABLED.get()
            && PeripheralFigureHauntedBridge.isAutoTriggerAllowed()) {
            double detectionRadius = (Double)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_DETECTION_RADIUS.get();
            double chance = Mth.clamp(
               (Double)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_CHANCE.get() * PeripheralFigureHauntedBridge.getGlobalIntensity(), 0.0, 1.0
            );

            for (ServerPlayer player : level.players()) {
               if (!hasActiveFigure(level, player.getUUID())
                  && !(player.position().distanceTo(bolt.position()) > detectionRadius)
                  && player.getRandom().nextDouble() < chance) {
                  trySpawnLightningSilhouette(level, player, player.getRandom());
               }
            }
         }
      }
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      register(event.getDispatcher());
   }

   private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)Commands.literal("peripheralfigure")
            .requires(source -> source.hasPermission(DEBUG_COMMAND_PERMISSION_LEVEL))
            .then(
               Commands.literal("debug")
                  .then(
                     Commands.literal("spawn")
                        .executes(context -> debugSpawn(context.getSource(), null))
                        .then(
                           Commands.argument("targets", EntityArgument.players())
                              .executes(context -> debugSpawn(context.getSource(), EntityArgument.getPlayers(context, "targets")))
                        )
                  )
                  .then(
                     Commands.literal("lightning")
                        .executes(context -> debugLightning(context.getSource(), null))
                        .then(
                           Commands.argument("targets", EntityArgument.players())
                              .executes(context -> debugLightning(context.getSource(), EntityArgument.getPlayers(context, "targets")))
                        )
                  )
                  .then(
                     Commands.literal("linger")
                        .executes(context -> debugLinger(context.getSource(), null))
                        .then(
                           Commands.argument("targets", EntityArgument.players())
                              .executes(context -> debugLinger(context.getSource(), EntityArgument.getPlayers(context, "targets")))
                        )
                  )
                  .then(
                     Commands.literal("window")
                        .executes(context -> debugWindow(context.getSource(), null))
                        .then(
                           Commands.argument("targets", EntityArgument.players())
                              .executes(context -> debugWindow(context.getSource(), EntityArgument.getPlayers(context, "targets")))
                        )
                  )
                  .then(
                     Commands.literal("face")
                        .executes(context -> debugFace(context.getSource(), null))
                        .then(
                           Commands.argument("targets", EntityArgument.players())
                              .executes(context -> debugFace(context.getSource(), EntityArgument.getPlayers(context, "targets")))
                        )
                  )
                  .then(
                     Commands.literal("behind")
                        .executes(context -> debugBehind(context.getSource(), null, 0))
                        .then(
                           Commands.argument("targets", EntityArgument.players())
                              .executes(context -> debugBehind(context.getSource(), EntityArgument.getPlayers(context, "targets"), 0))
                              .then(
                                 Commands.argument("step", IntegerArgumentType.integer(1, PeripheralFigureBehindYou.STEPS))
                                    .executes(
                                       context -> debugBehind(
                                          context.getSource(),
                                          EntityArgument.getPlayers(context, "targets"),
                                          IntegerArgumentType.getInteger(context, "step")
                                       )
                                    )
                              )
                        )
                  )
            )
      );
   }

   private static Collection<ServerPlayer> resolveTargets(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets) {
      if (explicitTargets != null && !explicitTargets.isEmpty()) {
         return explicitTargets;
      }
      if (source.getEntity() instanceof ServerPlayer player) {
         return List.of(player);
      }
      return List.of();
   }

   private static int debugSpawn(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets) {
      Collection<ServerPlayer> targets = resolveTargets(source, explicitTargets);
      if (targets.isEmpty()) {
         source.sendFailure(Component.literal("Specify <targets> when running /peripheralfigure debug spawn from console."));
         return 0;
      }

      int spawned = 0;
      for (ServerPlayer player : targets) {
         if (trySpawn(player.serverLevel(), player, player.getRandom(), true, false)) {
            spawned++;
         }
      }

      if (spawned > 0) {
         int finalSpawned = spawned;
         source.sendSuccess(
            () -> Component.literal("Spawned peripheral figure for " + finalSpawned + " / " + targets.size() + " player(s)."),
            false
         );
         return spawned;
      }

      source.sendFailure(Component.literal("No valid standable ground found for peripheral figure spawn."));
      return 0;
   }

   private static int debugLightning(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets) {
      Collection<ServerPlayer> targets = resolveTargets(source, explicitTargets);
      if (targets.isEmpty()) {
         source.sendFailure(Component.literal("Specify <targets> when running /peripheralfigure debug lightning from console."));
         return 0;
      }

      int spawned = 0;
      for (ServerPlayer player : targets) {
         if (trySpawnLightningSilhouette(player.serverLevel(), player, player.getRandom())) {
            spawned++;
         }
      }

      if (spawned > 0) {
         int finalSpawned = spawned;
         source.sendSuccess(
            () -> Component.literal("Spawned lightning silhouette for " + finalSpawned + " / " + targets.size() + " player(s)."),
            false
         );
         return spawned;
      }

      source.sendFailure(Component.literal("No valid standable ground found for lightning silhouette spawn."));
      return 0;
   }

   private static int debugLinger(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets) {
      Collection<ServerPlayer> targets = resolveTargets(source, explicitTargets);
      if (targets.isEmpty()) {
         source.sendFailure(Component.literal("Specify <targets> when running /peripheralfigure debug linger from console."));
         return 0;
      }

      int spawned = 0;
      for (ServerPlayer player : targets) {
         if (trySpawn(player.serverLevel(), player, player.getRandom(), true, true)) {
            spawned++;
         }
      }

      if (spawned > 0) {
         int finalSpawned = spawned;
         source.sendSuccess(
            () -> Component.literal("Spawned linger peripheral figure for " + finalSpawned + " / " + targets.size() + " player(s)."),
            false
         );
         return spawned;
      }

      source.sendFailure(Component.literal("No valid standable ground found for linger peripheral figure spawn."));
      return 0;
   }

   private static int debugWindow(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets) {
      Collection<ServerPlayer> targets = resolveTargets(source, explicitTargets);
      if (targets.isEmpty()) {
         source.sendFailure(Component.literal("Specify <targets> when running /peripheralfigure debug window from console."));
         return 0;
      }

      int spawned = 0;
      for (ServerPlayer player : targets) {
         Candidate win = findWindowWatcherCandidate(player.serverLevel(), player, player.getRandom(), true);
         if (win != null && spawnFigureAt(player.serverLevel(), player, win.groundPos, win.rightSide, false, true, false)) {
            spawned++;
         }
      }

      if (spawned > 0) {
         int finalSpawned = spawned;
         source.sendSuccess(
            () -> Component.literal("Spawned window watcher for " + finalSpawned + " / " + targets.size() + " player(s)."),
            false
         );
         return spawned;
      }

      source.sendFailure(Component.literal("No glass window with exterior standable ground found nearby."));
      return 0;
   }

   private static int debugBehind(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets, int step) {
      Collection<ServerPlayer> targets = resolveTargets(source, explicitTargets);
      if (targets.isEmpty()) {
         source.sendFailure(message("no_targets", "Say which players when you run this from the console."));
         return 0;
      }

      int ready = 0;
      for (ServerPlayer player : targets) {
         if (PeripheralFigureBehindYou.force(player, step)) {
            ready++;
         }
      }

      if (ready > 0) {
         int finalReady = ready;
         source.sendSuccess(
            () -> message(
               "behind.ready", "Press F5. He stands behind %s of %s player(s) if there is room for him.", finalReady, targets.size()
            ),
            false
         );
         return ready;
      }

      source.sendFailure(message("no_client", "This only works for players who have He's Watching 1.2.0 or newer installed."));
      return 0;
   }

   private static int debugFace(CommandSourceStack source, @Nullable Collection<ServerPlayer> explicitTargets) {
      Collection<ServerPlayer> targets = resolveTargets(source, explicitTargets);
      if (targets.isEmpty()) {
         source.sendFailure(message("no_targets", "Say which players when you run this from the console."));
         return 0;
      }

      int withMod = 0;
      int spawned = 0;
      for (ServerPlayer player : targets) {
         if (PeripheralFigureNetwork.canReceive(player, YourFacePayload.TYPE)) {
            withMod++;
            if (trySpawnYourFace(player.serverLevel(), player, player.getRandom())) {
               spawned++;
            }
         }
      }

      if (spawned > 0) {
         int finalSpawned = spawned;
         source.sendSuccess(
            () -> message("face.spawned", "%s of %s player(s) can see themselves now. Look to the side.", finalSpawned, targets.size()), false
         );
         return spawned;
      }

      if (withMod == 0) {
         source.sendFailure(message("no_client", "This only works for players who have He's Watching 1.2.0 or newer installed."));
      } else {
         source.sendFailure(message("face.no_room", "No room for a double. It needs ground 6 to 10 blocks away and some light."));
      }
      return 0;
   }

   /** Players without the mod see the English text instead of a key. */
   private static Component message(String key, String english, Object... args) {
      return Component.translatableWithFallback("commands.peripheralfigure." + key, english, args);
   }

   public static void onTimeoutDespawn(Level level, UUID playerUuid, RandomSource random) {
      if (!(random.nextDouble() >= (Double)PeripheralFigureConfig.SECOND_APPEARANCE_CHANCE.get())) {
         long min = (Long)PeripheralFigureConfig.SECOND_APPEARANCE_DELAY_MIN_TICKS.get();
         long max = Math.max(min, (Long)PeripheralFigureConfig.SECOND_APPEARANCE_DELAY_MAX_TICKS.get());
         long delay = randomInclusive(random, min, max);
         SCHEDULED_SECOND_APPEARANCE_GAME_TIME.put(playerUuid, safeFutureTick(level.getGameTime(), delay));
      }
   }

   private static long randomInclusive(RandomSource random, long min, long max) {
      long range = max - min + 1L;
      return min + Math.floorMod(random.nextLong(), range);
   }

   static long safeFutureTick(long gameTime, long delay) {
      return delay > Long.MAX_VALUE - gameTime ? Long.MAX_VALUE : gameTime + delay;
   }

   static boolean hasActiveFigure(ServerLevel level, UUID playerId) {
      Integer entityId = ACTIVE_FIGURE_ENTITY_ID.get(playerId);
      if (entityId == null) {
         return false;
      }

      Entity entity = level.getEntity(entityId);
      if (entity instanceof PeripheralFigureEntity && entity.isAlive()) {
         return true;
      }

      ACTIVE_FIGURE_ENTITY_ID.remove(playerId);
      return false;
   }

   /** The figure that has just come to this player stays until it is looked at, at most a minute. */
   static void waitForPlayer(ServerLevel level, UUID playerId) {
      Integer entityId = ACTIVE_FIGURE_ENTITY_ID.get(playerId);
      if (entityId != null && level.getEntity(entityId) instanceof PeripheralFigureEntity figure) {
         figure.waitForPlayer();
      }
   }

   static boolean trySpawn(ServerLevel level, ServerPlayer player, RandomSource random, boolean bypassVisibilityChecks, boolean forceLinger) {
      if (!bypassVisibilityChecks && !forceLinger && isYourFaceReady(player) && random.nextDouble() < yourFaceChance()) {
         if (trySpawnYourFace(level, player, random)) {
            return true;
         }
      }

      // 7A: Window Watcher — when player is indoors at night, prefer standing outside a nearby glass window peering in!
      if (PeripheralFigureConfig.WINDOW_WATCHER_ENABLED.get()
         && !level.canSeeSky(player.blockPosition())
         && (level.isNight() || bypassVisibilityChecks)) {
         Candidate winCand = findWindowWatcherCandidate(level, player, random, bypassVisibilityChecks);
         if (winCand != null) {
            return spawnFigureAt(level, player, winCand.groundPos, winCand.rightSide, forceLinger, true, false);
         }
      }

      boolean alone = PeripheralFigureAloneCheck.isAlone(player);
      double minDistance = (Double)PeripheralFigureConfig.MIN_DISTANCE.get();
      double maxDistance = (Double)PeripheralFigureConfig.MAX_DISTANCE.get();
      double minDistanceFromLast = (Double)PeripheralFigureConfig.MIN_DISTANCE_FROM_LAST_SPAWN.get();
      if (alone) {
         minDistance *= PeripheralFigureConfig.ALONE_DISTANCE_MULTIPLIER.get();
         maxDistance *= PeripheralFigureConfig.ALONE_DISTANCE_MULTIPLIER.get();
         minDistanceFromLast *= PeripheralFigureConfig.ALONE_DISTANCE_MULTIPLIER.get();
      }

      Vec3 lastSpawnPos = PeripheralFigureSpawnMemory.getLastSpawnPos(player);
      List<PeripheralFigureEvents.Candidate> candidates = new ArrayList<>();

      collectCandidates(
         level,
         player,
         random,
         bypassVisibilityChecks,
         minDistance,
         maxDistance,
         minDistanceFromLast,
         lastSpawnPos,
         PRIMARY_CANDIDATE_ATTEMPTS,
         candidates
      );

      if (candidates.isEmpty()) {
         double compactMin = Math.min(5.0, minDistance);
         double compactMax = Math.max(compactMin + 0.5, Math.min(10.0, maxDistance));
         double compactLastDist = Math.min(minDistanceFromLast, 4.0);
         collectCandidates(
            level,
            player,
            random,
            bypassVisibilityChecks,
            compactMin,
            compactMax,
            compactLastDist,
            lastSpawnPos,
            FALLBACK_CANDIDATE_ATTEMPTS,
            candidates
         );
      }

      if (candidates.isEmpty()) {
         return false;
      }

      Boolean lastRightSide = PeripheralFigureSpawnMemory.getLastSpawnRightSide(player);
      PeripheralFigureEvents.Candidate chosen = pickWeighted(candidates, random, lastRightSide);
      return spawnFigureAt(level, player, chosen.groundPos, chosen.rightSide, forceLinger, chosen.cornerPeek, false);
   }

   private static boolean isYourFaceReady(ServerPlayer player) {
      return PeripheralFigureConfig.YOUR_FACE_ENABLED.get()
         && !player.isSpectator()
         && PeripheralFigureNetwork.canReceive(player, YourFacePayload.TYPE)
         && PeripheralFigureProgress.isPauseOver(
            player, PeripheralFigureProgress.YOUR_FACE_NEXT, player.level().getGameTime(), PeripheralFigureConfig.YOUR_FACE_COOLDOWN_TICKS.get()
         );
   }

   private static double yourFaceChance() {
      return Mth.clamp(PeripheralFigureConfig.YOUR_FACE_CHANCE.get() * PeripheralFigureHauntedBridge.getGlobalIntensity(), 0.0, 1.0);
   }

   /** Closer than usual, so the player can recognize themselves. */
   static boolean trySpawnYourFace(ServerLevel level, ServerPlayer player, RandomSource random) {
      if (PeripheralFigureConfig.WINDOW_WATCHER_ENABLED.get() && !level.canSeeSky(player.blockPosition()) && level.isNight()) {
         Candidate window = findWindowWatcherCandidate(level, player, random, false);
         if (window != null) {
            return spawnFigureAt(level, player, window.groundPos, window.rightSide, false, false, true);
         }
      }

      List<PeripheralFigureEvents.Candidate> candidates = new ArrayList<>();
      collectCandidates(
         level,
         player,
         random,
         false,
         YOUR_FACE_MIN_DISTANCE,
         YOUR_FACE_MAX_DISTANCE,
         0.0,
         null,
         PRIMARY_CANDIDATE_ATTEMPTS + FALLBACK_CANDIDATE_ATTEMPTS,
         candidates
      );
      if (candidates.isEmpty()) {
         return false;
      }

      PeripheralFigureEvents.Candidate chosen = pickWeighted(candidates, random, PeripheralFigureSpawnMemory.getLastSpawnRightSide(player));
      return spawnFigureAt(level, player, chosen.groundPos, chosen.rightSide, false, false, true);
   }

   /** The pause only starts once the player really looked at it. */
   public static void onYourFaceSeen(Player player) {
      if (player instanceof ServerPlayer serverPlayer) {
         PeripheralFigureProgress.startPause(
            serverPlayer,
            PeripheralFigureProgress.YOUR_FACE_NEXT,
            serverPlayer.level().getGameTime(),
            PeripheralFigureConfig.YOUR_FACE_COOLDOWN_TICKS.get()
         );
      }
   }

   private static void collectCandidates(
      ServerLevel level,
      ServerPlayer player,
      RandomSource random,
      boolean bypassVisibilityChecks,
      double minDistance,
      double maxDistance,
      double minDistanceFromLast,
      @Nullable Vec3 lastSpawnPos,
      int attempts,
      List<PeripheralFigureEvents.Candidate> candidates
   ) {
      double minAngle = (Double)PeripheralFigureConfig.PERIPHERAL_ANGLE_MIN.get();
      double maxAngle = Math.max(minAngle, (Double)PeripheralFigureConfig.PERIPHERAL_ANGLE_MAX.get());
      int minLightLevel = (Integer)PeripheralFigureConfig.MIN_LIGHT_LEVEL.get();

      for (int attempt = 0; attempt < attempts; attempt++) {
         double band = minAngle + random.nextDouble() * (maxAngle - minAngle);
         boolean rightSide = random.nextBoolean();
         double angleDegrees = rightSide ? band : -band;
         double distance = minDistance + random.nextDouble() * Math.max(0.0, maxDistance - minDistance);
         double placementYaw = player.getYRot() + angleDegrees;
         double rad = Math.toRadians(placementYaw);
         double targetX = player.getX() - Math.sin(rad) * distance;
         double targetZ = player.getZ() + Math.cos(rad) * distance;
         BlockPos groundPos = findGroundedPos(level, BlockPos.containing(targetX, player.getY(), targetZ));
         if (groundPos == null) {
            LOGGER.debug(
               "[peripheralfigure] attempt {}: REJECTED, no standable ground found near ({}, ~{}, {})",
               attempt,
               (int)targetX,
               player.getY(),
               (int)targetZ
            );
         } else if (lastSpawnPos != null && Vec3.atBottomCenterOf(groundPos).distanceTo(lastSpawnPos) < minDistanceFromLast) {
            LOGGER.debug(
               "[peripheralfigure] attempt {}: REJECTED, {} is within {} blocks of last spawn position",
               attempt,
               groundPos,
               minDistanceFromLast
            );
         } else {
            int lightLevel = level.getMaxLocalRawBrightness(groundPos);
            Vec3 candidateEyePos = new Vec3(groundPos.getX() + 0.5, groundPos.getY() + FIGURE_EYE_HEIGHT, groundPos.getZ() + 0.5);
            boolean losOk = hasLineOfSight(level, player.getEyePosition(), candidateEyePos);
            if (!bypassVisibilityChecks) {
               if (!losOk) {
                  LOGGER.debug("[peripheralfigure] attempt {}: REJECTED, line of sight to {} is blocked", attempt, groundPos);
                  continue;
               }

               if (!isLightLevelAcceptable(lightLevel, minLightLevel)) {
                  LOGGER.debug(
                     "[peripheralfigure] attempt {}: REJECTED, light level {} at {} is below min_light_level {}",
                     attempt,
                     lightLevel,
                     groundPos,
                     minLightLevel
                  );
                  continue;
               }
            }

            boolean cornerPeek = isCornerPeekPos(level, groundPos);
            candidates.add(new PeripheralFigureEvents.Candidate(groundPos, rightSide, lightLevel, cornerPeek));
         }
      }
   }

   private static PeripheralFigureEvents.Candidate pickWeighted(
      List<PeripheralFigureEvents.Candidate> candidates, RandomSource random, @Nullable Boolean lastRightSide
   ) {
      double[] weights = new double[candidates.size()];
      double total = 0.0;

      for (int i = 0; i < candidates.size(); i++) {
         PeripheralFigureEvents.Candidate candidate = candidates.get(i);
         double weight = 16.0 - candidate.lightLevel();
         if (lastRightSide != null && candidate.rightSide() != lastRightSide) {
            weight += 8.0;
         }
         if (candidate.cornerPeek()) {
            weight += 10.0;
         }

         weights[i] = Math.max(weight, 0.1);
         total += weights[i];
      }

      double roll = random.nextDouble() * total;
      double accumulated = 0.0;

      for (int i = 0; i < candidates.size(); i++) {
         accumulated += weights[i];
         if (roll < accumulated) {
            return candidates.get(i);
         }
      }

      return candidates.get(candidates.size() - 1);
   }

   static boolean spawnFigureAt(
      ServerLevel level,
      ServerPlayer player,
      BlockPos groundPos,
      boolean rightSide,
      boolean forceLinger,
      boolean preferHeadTilt,
      boolean yourFace
   ) {
      PeripheralFigureEntity figure = new PeripheralFigureEntity(
         (EntityType<? extends PeripheralFigureEntity>)PeripheralFigureEntities.PERIPHERAL_FIGURE.get(), level
      );
      double spawnX = groundPos.getX() + 0.5;
      double spawnZ = groundPos.getZ() + 0.5;
      figure.setPos(spawnX, groundPos.getY(), spawnZ);
      double dx = player.getX() - spawnX;
      double dz = player.getZ() - spawnZ;
      double bearingToPlayer = Math.toDegrees(Math.atan2(-dx, dz));
      float yaw = (float)Mth.wrapDegrees(bearingToPlayer);
      figure.setYRot(yaw);
      figure.setYHeadRot(yaw);
      figure.setYBodyRot(yaw);
      figure.setXRot(0.0F);
      figure.setTargetPlayer(player.getUUID());
      figure.anchorHere();
      if (yourFace) {
         figure.markAsYourFace();
      } else if (PeripheralFigureConfig.HEAD_TILT_ENABLED.get() && (preferHeadTilt || player.getRandom().nextDouble() < 0.6)) {
         float tilt = PeripheralFigureConfig.HEAD_TILT_DEGREES.get().floatValue();
         figure.setHeadTiltDegrees(player.getRandom().nextBoolean() ? tilt : -tilt);
      }
      boolean linger = !yourFace && (forceLinger || isLingerEligible(level, player));
      if (linger) {
         figure.markAsLingerVariant();
      }
      if (!level.addFreshEntity(figure)) {
         return false;
      }
      if (linger) {
         NEXT_ALLOWED_LINGER_GAME_TIME.put(
            player.getUUID(), safeFutureTick(level.getGameTime(), (Long)PeripheralFigureConfig.LINGER_VARIANT_COOLDOWN_TICKS.get())
         );
      }

      ACTIVE_FIGURE_ENTITY_ID.put(player.getUUID(), figure.getId());
      PeripheralFigureSpawnMemory.setLastSpawn(player, Vec3.atBottomCenterOf(groundPos), rightSide);
      return true;
   }

   private static boolean isLingerEligible(ServerLevel level, ServerPlayer player) {
      if (!(Boolean)PeripheralFigureConfig.LINGER_VARIANT_ENABLED.get()) {
         return false;
      }

      Long nextAllowed = NEXT_ALLOWED_LINGER_GAME_TIME.get(player.getUUID());
      return nextAllowed != null && level.getGameTime() < nextAllowed
         ? false
         : player.getRandom().nextDouble() < (Double)PeripheralFigureConfig.LINGER_VARIANT_CHANCE.get();
   }

   private static boolean trySpawnLightningSilhouette(ServerLevel level, ServerPlayer player, RandomSource random) {
      double minDistance = (Double)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_MIN_DISTANCE.get();
      double maxDistance = (Double)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_MAX_DISTANCE.get();
      double maxViewAngle = (Double)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_VIEW_ANGLE_MAX.get();

      BlockPos groundPos = findLightningGround(level, player, random, minDistance, maxDistance, maxViewAngle, PRIMARY_CANDIDATE_ATTEMPTS);
      if (groundPos == null) {
         double compactMin = Math.min(6.0, minDistance);
         double compactMax = Math.max(compactMin + 0.5, Math.min(14.0, maxDistance));
         groundPos = findLightningGround(level, player, random, compactMin, compactMax, maxViewAngle, FALLBACK_CANDIDATE_ATTEMPTS);
      }

      return groundPos != null && spawnLightningSilhouetteAt(level, player, groundPos);
   }

   @Nullable
   private static BlockPos findLightningGround(
      ServerLevel level,
      ServerPlayer player,
      RandomSource random,
      double minDistance,
      double maxDistance,
      double maxViewAngle,
      int attempts
   ) {
      for (int attempt = 0; attempt < attempts; attempt++) {
         double angleDegrees = (random.nextDouble() * 2.0 - 1.0) * maxViewAngle;
         double distance = minDistance + random.nextDouble() * Math.max(0.0, maxDistance - minDistance);
         double placementYaw = player.getYRot() + angleDegrees;
         double rad = Math.toRadians(placementYaw);
         double targetX = player.getX() - Math.sin(rad) * distance;
         double targetZ = player.getZ() + Math.cos(rad) * distance;
         BlockPos groundPos = findGroundedPos(level, BlockPos.containing(targetX, player.getY(), targetZ));
         if (groundPos != null) {
            return groundPos;
         }
      }

      return null;
   }

   private static boolean spawnLightningSilhouetteAt(ServerLevel level, ServerPlayer player, BlockPos groundPos) {
      PeripheralFigureEntity figure = new PeripheralFigureEntity(
         (EntityType<? extends PeripheralFigureEntity>)PeripheralFigureEntities.PERIPHERAL_FIGURE.get(), level
      );
      double spawnX = groundPos.getX() + 0.5;
      double spawnZ = groundPos.getZ() + 0.5;
      figure.setPos(spawnX, groundPos.getY(), spawnZ);
      double dx = player.getX() - spawnX;
      double dz = player.getZ() - spawnZ;
      double bearingToPlayer = Math.toDegrees(Math.atan2(-dx, dz));
      float yaw = (float)Mth.wrapDegrees(bearingToPlayer);
      figure.setYRot(yaw);
      figure.setYHeadRot(yaw);
      figure.setYBodyRot(yaw);
      figure.setXRot(0.0F);
      figure.setTargetPlayer(player.getUUID());
      figure.anchorHere();
      figure.markAsLightningSilhouette((Integer)PeripheralFigureConfig.LIGHTNING_SILHOUETTE_LIFETIME_TICKS.get());
      if (!level.addFreshEntity(figure)) {
         return false;
      }
      ACTIVE_FIGURE_ENTITY_ID.put(player.getUUID(), figure.getId());
      return true;
   }

   /**
    * Line-of-sight check that transparently allows vision through glass blocks and glass panes
    * so the Window Watcher can peer in through windows and still vanish immediately when looked at!
    */
   public static boolean hasLineOfSight(Level level, Vec3 from, Vec3 to) {
      Vec3 cur = from;
      Vec3 delta = to.subtract(from);
      double totalLen = delta.length();
      if (totalLen < 1.0E-4) {
         return true;
      }
      if (!isLoadedBetween(level, from, to)) {
         return false;
      }
      Vec3 step = delta.scale(1.0 / totalLen);
      for (int pass = 0; pass < 3; pass++) {
         BlockHitResult result = level.clip(new ClipContext(cur, to, Block.COLLIDER, Fluid.NONE, CollisionContext.empty()));
         if (result.getType() == Type.MISS) {
            return true;
         }
         BlockState hitState = level.getBlockState(result.getBlockPos());
         if (!isGlassBlock(hitState)) {
            return false;
         }
         cur = result.getLocation().add(step.scale(0.35));
         if (cur.distanceToSqr(from) >= totalLen * totalLen) {
            return true;
         }
      }
      return false;
   }

   /** clip() would load every missing chunk on its way, and the server would wait for it. */
   private static boolean isLoadedBetween(Level level, Vec3 from, Vec3 to) {
      int maxX = SectionPos.blockToSectionCoord(Mth.floor(Math.max(from.x, to.x)));
      int maxZ = SectionPos.blockToSectionCoord(Mth.floor(Math.max(from.z, to.z)));
      for (int x = SectionPos.blockToSectionCoord(Mth.floor(Math.min(from.x, to.x))); x <= maxX; x++) {
         for (int z = SectionPos.blockToSectionCoord(Mth.floor(Math.min(from.z, to.z))); z <= maxZ; z++) {
            if (level.getChunkSource().getChunkNow(x, z) == null) {
               return false;
            }
         }
      }
      return true;
   }

   public static boolean isGlassBlock(BlockState state) {
      net.minecraft.world.level.block.Block b = state.getBlock();
      return state.is(Blocks.GLASS)
         || state.is(Blocks.GLASS_PANE)
         || state.is(Blocks.TINTED_GLASS)
         || b instanceof StainedGlassBlock
         || b instanceof StainedGlassPaneBlock
         || b instanceof TransparentBlock
         || (b instanceof IronBarsBlock && !state.is(Blocks.IRON_BARS));
   }

   @Nullable
   private static Candidate findWindowWatcherCandidate(
      ServerLevel level, ServerPlayer player, RandomSource random, boolean bypassVisibilityChecks
   ) {
      BlockPos center = player.blockPosition();
      MutableBlockPos cursor = new MutableBlockPos();
      List<Candidate> found = new ArrayList<>();
      int radius = 10;

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            int distSq = dx * dx + dz * dz;
            if (distSq < 9 || distSq > radius * radius) {
               continue;
            }
            for (int dy = -1; dy <= 2; dy++) {
               cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
               if (!level.isInWorldBounds(cursor) || !level.isLoaded(cursor)) {
                  continue;
               }
               if (!isGlassBlock(level.getBlockState(cursor))) {
                  continue;
               }
               // Pick outward cardinal direction away from the player
               Direction outward = Math.abs(dx) >= Math.abs(dz)
                  ? (dx >= 0 ? Direction.EAST : Direction.WEST)
                  : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
               for (int distOut = 1; distOut <= 2; distOut++) {
                  BlockPos probe = cursor.relative(outward, distOut);
                  BlockPos groundPos = findGroundedPos(level, probe);
                  if (groundPos == null) {
                     continue;
                  }
                  if (!level.canSeeSky(groundPos.above())) {
                     continue;
                  }
                  Vec3 eyePos = new Vec3(groundPos.getX() + 0.5, groundPos.getY() + FIGURE_EYE_HEIGHT, groundPos.getZ() + 0.5);
                  if (!bypassVisibilityChecks && !hasLineOfSight(level, player.getEyePosition(), eyePos)) {
                     continue;
                  }
                  double bearing = Math.toDegrees(Math.atan2(-(eyePos.x - player.getX()), eyePos.z - player.getZ()));
                  float diff = Mth.degreesDifference(player.getYRot(), (float) bearing);
                  boolean rightSide = diff >= 0.0F;
                  if (!bypassVisibilityChecks && Math.abs(diff) <= PeripheralFigureConfig.DISAPPEAR_ANGLE_DEGREES.get()) {
                     continue;
                  }
                  found.add(new Candidate(groundPos, rightSide, level.getMaxLocalRawBrightness(groundPos), true));
                  break;
               }
            }
         }
      }
      if (found.isEmpty()) {
         return null;
      }
      return found.get(random.nextInt(found.size()));
   }

   private static boolean isCornerPeekPos(ServerLevel level, BlockPos groundPos) {
      int solidAdj = 0;
      for (Direction dir : Direction.Plane.HORIZONTAL) {
         BlockPos adj = groundPos.above().relative(dir);
         BlockState st = level.getBlockState(adj);
         if (st.is(BlockTags.LOGS) || st.isCollisionShapeFullBlock(level, adj)) {
            solidAdj++;
         }
      }
      return solidAdj >= 1 && solidAdj <= 2;
   }

   /** Also asks for the neighbours, because the corner check looks one block further. */
   private static boolean isReady(ServerLevel level, BlockPos pos) {
      for (int x = pos.getX() - 1 >> 4; x <= pos.getX() + 1 >> 4; x++) {
         for (int z = pos.getZ() - 1 >> 4; z <= pos.getZ() + 1 >> 4; z++) {
            if (level.getChunkSource().getChunkNow(x, z) == null) {
               return false;
            }
         }
      }
      return true;
   }

   static BlockPos findGroundedPos(ServerLevel level, BlockPos candidate) {
      // Never load or generate chunks for the figure, that would stall the server.
      if (!isReady(level, candidate)) {
         return null;
      }

      MutableBlockPos pos = candidate.mutable();

      for (int i = 0; i <= 8; i++) {
         if (isStandable(level, pos)) {
            return pos.immutable();
         }

         pos.move(0, 1, 0);
      }

      pos.set(candidate);

      for (int i = 0; i < 8; i++) {
         pos.move(0, -1, 0);
         if (isStandable(level, pos)) {
            return pos.immutable();
         }
      }

      return null;
   }

   private static boolean isStandable(ServerLevel level, BlockPos pos) {
      BlockPos belowPos = pos.below();
      BlockState belowState = level.getBlockState(belowPos);
      boolean groundSolid = belowState.isFaceSturdy(level, belowPos, Direction.UP) && !belowState.is(BlockTags.LEAVES) && !belowState.is(BlockTags.LOGS);
      BlockState feetState = level.getBlockState(pos);
      BlockState headState = level.getBlockState(pos.above());
      boolean feetClear = feetState.getCollisionShape(level, pos).isEmpty() && feetState.getFluidState().isEmpty();
      boolean headClear = headState.getCollisionShape(level, pos.above()).isEmpty() && headState.getFluidState().isEmpty();
      return groundSolid && feetClear && headClear;
   }

   private record Candidate(BlockPos groundPos, boolean rightSide, int lightLevel, boolean cornerPeek) {
   }
}

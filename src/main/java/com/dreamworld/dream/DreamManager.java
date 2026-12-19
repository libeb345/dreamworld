package com.dreamworld.dream;

import com.dreamworld.DreamWorld;
import com.dreamworld.entity.EchoPlayerEntity;
import com.dreamworld.entity.SmilerEntity;
import com.dreamworld.network.S2CDreamHudPayload;
import com.dreamworld.network.S2CToastPayload;
import com.dreamworld.registry.ModEffects;
import com.dreamworld.registry.ModEntities;
import com.dreamworld.registry.ModItems;
import com.google.common.collect.ImmutableList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.Connection;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Owns the single active ephemeral dream.
 *
 * Life cycle:
 *   eat pastry -> Dream Ready effect -> sleep in a bed
 *   -> unique dynamic ServerLevel created (not registered as a data-pack dimension)
 *   -> Platform 8 built -> player isolated in adventure mode
 *   -> solve / fail / logout / stop
 *   -> player wakes at the bed, inventory restored, proof replaces the pastry on clear
 *   -> level removed from MinecraftServer#levels, closed and its dimension folder deleted.
 *
 * Because the level only exists while a session is active, after waking there is no
 * dimension for /execute in, /tp or /neoforge dimensions to find.
 */
public final class DreamManager {
    private DreamManager() {}

    private static final AABB ARENA_BOX = new AABB(-32, 0, -96, 32, 256, 32);
    /** Bed-click dream requests waiting for the next server tick to be carried out. */
    private static final Map<UUID, BlockPos> PENDING_ENTRIES = new HashMap<>();

    /** Length of a world shift (siren + flicker); the station is rebuilt halfway through. */
    public static final int SHIFT_TOTAL = 60;
    private static final int SHIFT_FLIP = SHIFT_TOTAL / 2;

    /**
     * Station blueprint snapshot used by the integrity guard. Some mods place "legacy" worldgen
     * structures through their own chunk hooks that ignore the (already empty) structure set list;
     * the guard re-applies the blueprint inside the station envelope so foreign blocks can never
     * overwrite rooms, gates, clues or devices.
     */
    private static final int GUARD_MIN_X = -25;
    private static final int GUARD_MIN_Y = 64;
    private static final int GUARD_MIN_Z = -80;
    private static final int GUARD_SIZE_X = 40; // x in [-25, 14]
    private static final int GUARD_SIZE_Y = 11; // y in [64, 74]
    private static final int GUARD_SIZE_Z = 96; // z in [-80, 15]
    private static BlockState[] blueprintStates;
    private static int guardRestoredSinceLog;
    private static long guardLastLogTick = -1000L;

    @Nullable
    private static DreamSession activeSession;
    @Nullable
    private static SmilerEntity stalker;
    private static int dimensionCounter;
    private static int lastClueA = -1;
    private static int lastClueB = -1;
    private static int lastClueC = -1;

    // ------------------------------------------------------------------ queries

    @Nullable
    public static DreamSession getActiveSession() {
        return activeSession;
    }

    @Nullable
    public static DreamSession sessionFor(ServerLevel level) {
        DreamSession session = activeSession;
        return session != null && session.level == level ? session : null;
    }

    @Nullable
    public static DreamSession sessionForPlayer(ServerPlayer player) {
        DreamSession session = activeSession;
        if (session == null || !session.playerId.equals(player.getUUID())) {
            return null;
        }
        return player.level() == session.level ? session : null;
    }

    public static boolean hasActiveDream() {
        return activeSession != null;
    }

    public static String statusInfo() {
        DreamSession session = activeSession;
        if (session == null) {
            return "当前没有任何梦正在被注视。";
        }
        return "活跃的梦：" + session.playerName + "，维度 " + session.levelKey.location()
                + "，阶段 " + session.stage + "，世界 " + session.layer.title
                + "，保险丝 " + (session.fuseInstalled ? "已装" : "未装")
                + "，密码 " + session.codeString();
    }

    // ------------------------------------------------------------------ entry food

    /** Called when the player finishes eating a Cloudberry Pastry. The stack is not consumed yet. */
    public static void onDreamSnackEaten(ServerPlayer player) {
        if (player.level() instanceof ServerLevel level && sessionFor(level) != null) {
            return;
        }
        player.addEffect(new MobEffectInstance(ModEffects.DREAM_READY, 20 * 60 * 6, 0, true, true, true));
        player.displayClientMessage(Component.literal("§d一股暖意涌上来……你的眼皮变得沉重。去床上睡一觉吧。"), true);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BELL, SoundSource.PLAYERS, 0.7F, 0.7F);
    }

    /**
     * Called when a player right-clicks a bed on the server thread.
     *
     * With Dream Ready the click is claimed for dream entry (the caller cancels the bed interaction)
     * and the actual transition happens on the next server tick. This works at any time of day, in
     * any dimension and independently of vanilla sleep checks or other mods' sleep handling.
     * Without Dream Ready this returns false so ordinary beds keep working normally.
     *
     * @return true if the click was claimed for the dream (also true when a dream is already running,
     *         so the player gets told why nothing happens instead of sleeping uselessly)
     */
    public static boolean tryStartDreamFromBed(ServerPlayer player, BlockPos clickedPos) {
        if (activeSession != null) {
            actionBar(player, "§7另一个梦正在被注视……现在还不是时候。");
            return true;
        }
        if (player.getEffect(ModEffects.DREAM_READY) == null) {
            return false;
        }
        if (player.level() instanceof ServerLevel level && sessionFor(level) != null) {
            return false;
        }
        if (PENDING_ENTRIES.containsKey(player.getUUID())) {
            return true;
        }
        BlockPos bedPos = resolveBedHead(player.level(), clickedPos);
        PENDING_ENTRIES.put(player.getUUID(), bedPos);
        actionBar(player, "§d困意袭来……");
        DreamWorld.LOGGER.info("Dream entry queued for {} at bed {}", player.getGameProfile().getName(), bedPos);
        return true;
    }

    private static BlockPos resolveBedHead(Level level, BlockPos clickedPos) {
        BlockState state = level.getBlockState(clickedPos);
        if (state.getBlock() instanceof BedBlock && state.hasProperty(BedBlock.PART)
                && state.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.FOOT) {
            return clickedPos.relative(state.getValue(BedBlock.FACING));
        }
        return clickedPos.immutable();
    }

    // ------------------------------------------------------------------ tick

    public static void tick(MinecraftServer server) {
        if (!PENDING_ENTRIES.isEmpty()) {
            List<Map.Entry<UUID, BlockPos>> entries = new ArrayList<>(PENDING_ENTRIES.entrySet());
            PENDING_ENTRIES.clear();
            for (Map.Entry<UUID, BlockPos> entry : entries) {
                ServerPlayer pendingPlayer = server.getPlayerList().getPlayer(entry.getKey());
                if (pendingPlayer != null) {
                    enterDream(pendingPlayer, entry.getValue());
                }
            }
        }
        DreamSession session = activeSession;
        if (session == null) {
            return;
        }

        ServerPlayer player = server.getPlayerList().getPlayer(session.playerId);
        if (player == null) {
            // Logged out without firing the logout handler (e.g. server shutdown edge case).
            cleanupSessionWithoutPlayer(server, session);
            return;
        }
        if (player.level() != session.level) {
            // Something outside this mod moved the player out (command, plugin, death screen...).
            handleExternalLeave(player, session);
            return;
        }

        tickIntegrityGuard(session);
        session.stageTicks++;
        session.hudTick++;
        if (session.penaltyCooldown > 0) session.penaltyCooldown--;
        if (session.lightHintCooldown > 0) session.lightHintCooldown--;
        if (session.actionBarCooldown > 0) session.actionBarCooldown--;
        if (session.lookBackPenaltyCooldown > 0) session.lookBackPenaltyCooldown--;
        if (session.shiftCooldown > 0) session.shiftCooldown--;

        tickSignal(session, player);
        tickLight(session, player);
        tickLayerAmbience(session, player);
        tickSanity(session, player);
        tickShift(session, player);

        switch (session.stage) {
            case EXPLORE -> tickExplore(session, player);
            case TUNNEL -> tickTunnel(session, player, server);
            case FINAL_CHASE -> tickFinalChase(session, player);
            case ENDING -> tickEnding(session, player);
        }

        if (activeSession == session && session.hudTick % 4 == 0) {
            sendHud(player, session);
        }
    }

    // ------------------------------------------------------------------ entering the dream

    public static void enterDream(ServerPlayer player, BlockPos bedPosIn) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (player.level() instanceof ServerLevel current && sessionFor(current) != null) {
            return;
        }
        if (activeSession != null) {
            actionBar(player, "§7另一个梦正在被注视……现在还不是时候。");
            DreamWorld.LOGGER.info("Dream entry for {} rejected: another dream is already active", player.getGameProfile().getName());
            return;
        }
        if (player.getEffect(ModEffects.DREAM_READY) == null) {
            return;
        }

        BlockPos bedPos = bedPosIn.immutable();
        // Safety for any legacy path that still arrives while sleeping: stand up cleanly first.
        if (player.isSleeping()) {
            player.stopSleeping();
        }

        Inventory inv = player.getInventory();
        int entrySlot = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(ModItems.DREAM_SNACK.get())) {
                entrySlot = i;
                break;
            }
        }
        if (entrySlot < 0) {
            DreamWorld.LOGGER.warn("Dream entry for {} failed: no Cloudberry Pastry in inventory", player.getGameProfile().getName());
            actionBar(player, "§7入梦餐点不见了……");
            return;
        }

        // Snapshot inventory AFTER the pastry has been consumed, without touching the live inventory yet.
        List<ItemStack> savedInventory = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack copy = inv.getItem(i).copy();
            if (i == entrySlot) {
                copy.shrink(1);
                if (copy.isEmpty()) {
                    copy = ItemStack.EMPTY;
                }
            }
            savedInventory.add(copy);
        }
        List<MobEffectInstance> savedEffects = new ArrayList<>();
        for (MobEffectInstance instance : player.getActiveEffects()) {
            if (instance.getEffect().value() != ModEffects.DREAM_READY.get()) {
                savedEffects.add(new MobEffectInstance(instance));
            }
        }

        // Per-run randomization. Geometry is fixed; riddles/answers, clue spots, timings and signal phase vary.
        long seed = player.getRandom().nextLong() ^ System.nanoTime() ^ ((long) dimensionCounter << 37);
        RandomSource rng = RandomSource.create(seed);
        int aIdx = pickDifferent(rng, StationLayout.CLUE_A_CANDIDATES.length, lastClueA);
        int bIdx = pickDifferent(rng, StationLayout.CLUE_B_CANDIDATES.length, lastClueB);
        int cIdx = pickDifferent(rng, StationLayout.CLUE_C_CANDIDATES.length, lastClueC);
        lastClueA = aIdx;
        lastClueB = bIdx;
        lastClueC = cIdx;
        BlockPos clueA = StationLayout.CLUE_A_CANDIDATES[aIdx];
        BlockPos clueB = StationLayout.CLUE_B_CANDIDATES[bIdx];
        BlockPos clueC = StationLayout.CLUE_C_CANDIDATES[cIdx];

        String dimensionPath = "dream_" + Long.toHexString(seed & 0xFFFFFFFFFFL) + "_" + Integer.toHexString(dimensionCounter++);
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, DreamWorld.id(dimensionPath));

        ServerLevel dreamLevel = null;
        DreamSession session;
        try {
            dreamLevel = createDreamLevel(server, key, seed);
            session = new DreamSession(
                    player.getUUID(), player.getGameProfile().getName(), dreamLevel, key, seed,
                    dreamLevel.getGameTime(), player.level().dimension(), bedPos, player.getYRot(), player.getXRot(),
                    player.gameMode.getGameModeForPlayer(), entrySlot, inv.selected,
                    player.getHealth(), player.getFoodData().getFoodLevel(),
                    player.getFoodData().getSaturationLevel(), player.getFoodData().getExhaustionLevel(),
                    player.experienceLevel, player.experienceProgress, player.totalExperience,
                    clueA, clueB, clueC);
            session.savedInventory.addAll(savedInventory);
            session.savedEffects.addAll(savedEffects);
            DreamPuzzles.generate(session, rng);
            StationBuilder.build(dreamLevel, session, Layer.SURFACE);
            captureBlueprint(dreamLevel);
            spawnCloudWatchers(dreamLevel);
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.error("Could not create the dream dimension", throwable);
            if (dreamLevel != null) {
                destroyLevel(server, key, dreamLevel);
            }
            actionBar(player, "§c梦境无法成形……请稍后再试。");
            return;
        }

        // Commit: consume one pastry, snapshot-isolate the player.
        ItemStack entryStack = inv.getItem(entrySlot);
        entryStack.shrink(1);
        if (entryStack.isEmpty()) {
            inv.setItem(entrySlot, ItemStack.EMPTY);
        }
        inv.clearContent();
        inv.selected = 0;
        player.removeAllEffects();
        player.setGameMode(GameType.ADVENTURE);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5.0F);
        player.getFoodData().setExhaustion(0.0F);
        player.experienceLevel = 0;
        player.experienceProgress = 0.0F;
        player.totalExperience = 0;
        player.setRemainingFireTicks(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.resetFallDistance();
        player.setDeltaMovement(Vec3.ZERO);
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();
        player.containerMenu.broadcastChanges();

        activeSession = session;
        session.signalOffset = rng.nextInt(210);
        session.signalState = -1;
        session.lightDuration = 100 + rng.nextInt(3) * 10;
        session.callCooldown = 300;
        session.whisperCooldown = 120;
        session.footstepCooldown = 60;
        session.echoCooldown = 260;
        tickSignal(session, player);

        boolean teleported;
        try {
            teleported = player.teleportTo(dreamLevel, StationLayout.SPAWN_X, StationLayout.STAND_Y, StationLayout.SPAWN_Z,
                    Set.of(), StationLayout.SPAWN_YAW, 0.0F);
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.error("Could not teleport player into the dream", throwable);
            teleported = false;
        }
        if (!teleported) {
            activeSession = null;
            stalker = null;
            applySavedState(player, session, false);
            destroyLevel(server, key, dreamLevel);
            sendPayload(player, S2CDreamHudPayload.inactive());
            actionBar(player, "§c梦境拒绝了你的进入。");
            return;
        }

        dreamLevel.setDayTime(6000L);
        dreamLevel.setWeatherParameters(6000, 0, false, false);
        DreamWorld.LOGGER.info("Dream {} created for {} (bed at {})", session.levelKey.location(), session.playerName, session.bedPos);
        dreamLevel.playSound(null, StationLayout.SPAWN_X, StationLayout.STAND_Y, StationLayout.SPAWN_Z,
                SoundEvents.AMBIENT_CAVE, SoundSource.AMBIENT, 0.6F, 0.8F);
        sendTitle(player, "八番站台", "欢迎来到你的梦。", 10, 65, 20);
        msg(player, "§d[梦世界] §7你似乎做了一个很长的梦……");
        msg(player, "§d[梦世界] §7这里是 §f表世界§7：灰雾裹着八番站台。站台上的 §f血锈镜§7能带你进入它的另一面——§c里世界§7。");
        msg(player, "§7广播：欢迎来到八番站台。请遵守乘客守则，找齐三块记忆碎片，从出口醒来。");
        msg(player, "§7每块碎片都藏着一道谜题：右键线索，在聊天栏输入答案（0-9 的一位数字）。");
        msg(player, "§7守则：① 红灯停、绿灯行 ② 别回应叫你的名字 ③ 别背对笑靥 ④ 最后别回头。");
        msg(player, "§8左上角 HUD 显示目标、当前世界与密码位；右键床入梦，完成后再回床上醒来。");
        sendHud(player, session);
    }

    // ------------------------------------------------------------------ stage ticks

    private static void tickSignal(DreamSession session, ServerPlayer player) {
        int cycle = 210;
        int state;
        if (session.stage == Stage.FINAL_CHASE || session.stage == Stage.ENDING) {
            state = 2;
        } else {
            int t = (int) Math.floorMod(session.level.getGameTime() + session.signalOffset, cycle);
            state = t < 100 ? 0 : (t < 130 ? 1 : 2);
        }
        if (state != session.signalState) {
            session.signalState = state;
            StationBuilder.setSignalLamps(session.level, state);
            if (state == 2) {
                session.level.playSound(null, 0.5, 68.0, -13.5, SoundEvents.NOTE_BLOCK_BELL, SoundSource.BLOCKS, 0.35F, 0.5F);
            }
        }
    }

    private static void tickLight(DreamSession session, ServerPlayer player) {
        if (session.lightCooldown > 0) {
            session.lightCooldown--;
        }
        if (session.lightTicks > 0) {
            session.lightTicks--;
            if (session.lightTicks == 0) {
                StationBuilder.setLamps(session.level, false);
                session.level.playSound(null, 8.0, 68.0, -24.0, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.6F);
                session.level.playSound(null, 8.0, 67.0, -24.0, SoundEvents.GHAST_HURT, SoundSource.HOSTILE, 0.35F, 0.5F);
                actionBar(player, "§c灯灭了。黑暗里，有什么东西听见了。");
            }
        }
    }

    private static void tickExplore(DreamSession session, ServerPlayer player) {
        if (session.stageTicks == 95) {
            session.level.playSound(null, 0.5, 68.0, 10.0, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.0F, 0.85F);
            msg(player, "§6[广播] §7欢迎来到八番站台。请遵守乘客守则，找齐三块记忆碎片，然后从出口醒来。");
        }
        if (session.stageTicks == 210) {
            msg(player, "§8……广播里好像有人在低声念你的名字。");
        }

        tickRuleCall(session, player);

        // Rule one: red light, stop. Crossing the line northbound while not green is punished.
        boolean north = player.getZ() < StationLayout.SIGNAL_LINE_Z;
        if (north && !session.northOfSignal && session.signalState != 0 && session.penaltyCooldown <= 0) {
            breakSignalRule(session, player);
        }
        session.northOfSignal = north;

        // Quiet gate: crouch and stand still in front of it for 4 seconds. Always tell the player
        // what is missing instead of silently doing nothing.
        if (StationLayout.nearQuietGate(player.position())) {
            boolean still = player.getDeltaMovement().horizontalDistanceSqr() < 0.0025;
            boolean quiet = player.isCrouching() && still && player.onGround();
            if (quiet) {
                session.quietTicks++;
                if (session.quietTicks % 4 == 0 || session.quietTicks == 1) {
                    actionBar(player, "§b安静门 · 保持安静 §f" + String.format("%.1f", session.quietTicks / 20.0F) + " §b/ 4.0 秒 §7（不要动）");
                }
                if (session.quietTicks >= 80) {
                    openQuietGate(session, player);
                }
            } else {
                session.quietTicks = Math.max(0, session.quietTicks - (player.isCrouching() ? 2 : 8));
                if (session.actionBarCooldown <= 0) {
                    String hint;
                    if (!player.onGround()) {
                        hint = "§e安静门：请先落地——站在门前地板上，不能飞行。";
                    } else if (!player.isCrouching()) {
                        hint = "§e安静门：按住 §fShift §e潜行，并停止移动 4 秒。";
                    } else {
                        hint = "§e安静门：不要移动，保持静止 4 秒。";
                    }
                    actionBar(player, hint + " §7(" + String.format("%.1f", session.quietTicks / 20.0F) + "/4.0)");
                    session.actionBarCooldown = 8;
                }
            }
        } else {
            session.quietTicks = Math.max(0, session.quietTicks - 4);
        }
    }

    private static void breakSignalRule(DreamSession session, ServerPlayer player) {
        session.sanity = Math.max(0.0F, session.sanity - 15.0F);
        session.penaltyCooldown = 70;
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.0F, 0.35F);
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 0.5F, 0.7F);
        msg(player, "§c[广播] §7红灯停，绿灯行。你闯了红灯。");
        actionBar(player, "§c你违反了规则一。");
    }

    private static void openQuietGate(DreamSession session, ServerPlayer player) {
        StationBuilder.openQuietGate(session.level);
        session.stage = Stage.TUNNEL;
        session.stageTicks = 0;
        session.quietTicks = 0;
        session.sanity = Math.max(0.0F, session.sanity - 8.0F);
        session.callCooldown = Math.min(session.callCooldown, 140);
        session.level.setWeatherParameters(6000, 0, false, false);
        session.level.playSound(null, 0.5, 66.0, -15.5, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.65F);
        session.level.playSound(null, 0.5, 65.0, -24.0, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 1.0F, 0.8F);
        msg(player, "§6[广播] §7安静门已开启。");
        msg(player, "§7隧道里有“笑靥”。被它注视时，它一动不动；移开视线，它就会靠近。");
        msg(player, "§7隧道中段右侧有发光标记的 §f控制室§7；尽头两盏海晶灯之间是 §f密码门§7（铁门或密码器都能点）。");
        if (session.fragments[0] < 0 || session.fragments[1] < 0) {
            msg(player, "§e你还有线索没解：病历在候车室，抓痕在站台尽头的墙上。镜子可以带你回表世界。");
        }
        spawnStalker(session);
        if (session.layer == Layer.SURFACE) {
            // Signature Silent Hill beat: opening the gate tears the world into the otherworld.
            msg(player, "§c门后传来刺耳的警报——站台开始腐烂。");
            beginShift(session, player, Layer.OTHERWORLD, true);
        } else {
            session.level.setDayTime(18000L);
            sendTitle(player, "云间隧道", "她只在你背对时靠近。", 10, 55, 20);
        }
    }

    private static void tickTunnel(DreamSession session, ServerPlayer player, MinecraftServer server) {
        tickRuleCall(session, player);

        // Once the gate is open, crossing the old signal line is no longer the focus.
        session.northOfSignal = player.getZ() < StationLayout.SIGNAL_LINE_Z;

        if (session.stageTicks == 60) {
            msg(player, "§8[广播] §7……" + session.playerName + "……到控制室来……");
        }
        if (session.stageTicks == 90) {
            msg(player, "§7右侧（东面）有一间亮着海晶灯标记的 §f控制室§7——它只在里世界开门。");
            msg(player, "§7录音带在控制室角落：先找一根 §f保险丝§7装进照明闸，再拉闸借光。");
        }
        if (session.stageTicks == 150) {
            msg(player, "§7隧道西侧（左手边）的墙上有一道破口——只有里世界才看得见。里面是 §f维护间§7。");
            msg(player, "§7如果缺站台上的线索，隧道里的 §f血锈镜§7可以把你送回表世界。");
        }
        // contextual hint when standing in front of the exit gate
        if (!session.promptActive && session.puzzlePromptSlot < 0 && session.actionBarCooldown <= 0
                && player.distanceToSqr(0.5, 66.0, -46.0) < 36.0) {
            if (!session.hasAllFragments()) {
                actionBar(player, "§e密码门还打不开：先按左上角 HUD 的提示找齐三块记忆碎片。");
            } else {
                actionBar(player, "§b密码门：右键铁门或密码器，然后在聊天栏输入三位密码（按 T 打开聊天）。");
            }
            session.actionBarCooldown = 30;
        }
    }

    // ------------------------------------------------------------------ surface / otherworld shifting

    /** Keeps the sky/time and drifting particles in sync with the current layer. */
    private static void tickLayerAmbience(DreamSession session, ServerPlayer player) {
        long targetDay = session.layer == Layer.OTHERWORLD ? 18000L : 6000L;
        long dayTime = session.level.getDayTime() % 24000L;
        if (Math.abs(dayTime - targetDay) > 100L) {
            session.level.setDayTime(targetDay);
        }
        if (session.shiftTicks > 0) {
            return;
        }
        if (session.stage == Stage.EXPLORE && session.stageTicks % 6 == 0) {
            RandomSource rand = session.level.random;
            if (session.layer == Layer.OTHERWORLD) {
                session.level.sendParticles(ParticleTypes.CRIMSON_SPORE,
                        player.getX() + (rand.nextDouble() - 0.5) * 10.0,
                        player.getY() + 2.0 + rand.nextDouble() * 2.0,
                        player.getZ() + (rand.nextDouble() - 0.5) * 10.0,
                        4, 1.6, 0.5, 1.6, 0.01);
            } else {
                // Pale ash falls through the fog, Silent Hill style.
                session.level.sendParticles(ParticleTypes.WHITE_ASH,
                        player.getX() + (rand.nextDouble() - 0.5) * 12.0,
                        player.getY() + 2.5 + rand.nextDouble() * 2.0,
                        player.getZ() + (rand.nextDouble() - 0.5) * 12.0,
                        2, 1.6, 0.4, 1.6, 0.01);
            }
        } else if (session.stage == Stage.TUNNEL && session.stageTicks % 6 == 0) {
            RandomSource rand = session.level.random;
            net.minecraft.core.particles.SimpleParticleType particle = session.layer == Layer.OTHERWORLD ? ParticleTypes.CRIMSON_SPORE : ParticleTypes.WHITE_ASH;
            session.level.sendParticles(particle,
                    player.getX() + (rand.nextDouble() - 0.5) * 6.0,
                    player.getY() + 1.5 + rand.nextDouble() * 1.5,
                    player.getZ() + (rand.nextDouble() - 0.5) * 6.0,
                    2, 1.2, 0.4, 1.2, 0.005);
        }
    }

    /** Starts a world shift: siren, flicker, then the station is rebuilt in the other palette. */
    private static boolean beginShift(DreamSession session, ServerPlayer player, Layer target, boolean scripted) {
        if (session.stage == Stage.FINAL_CHASE || session.stage == Stage.ENDING) {
            return false;
        }
        if (session.shiftTicks > 0 || session.layer == target) {
            return false;
        }
        session.shiftTarget = target;
        session.shiftTicks = SHIFT_TOTAL;
        session.shiftCooldown = SHIFT_TOTAL + 100;
        session.promptActive = false;
        session.puzzlePromptSlot = -1;
        session.lookBackTicks = 0;
        session.callUntil = 0;
        session.hudTick = 0;
        DreamWorld.LOGGER.info("Dream world shift for {}: {} -> {}", session.playerName, session.layer, target);
        sendHud(player, session);
        return true;
    }

    private static void tickShift(DreamSession session, ServerPlayer player) {
        if (session.shiftTicks <= 0) {
            return;
        }
        Layer target = session.shiftTarget;
        if (target == null) {
            session.shiftTicks = 0;
            return;
        }
        session.shiftTicks--;
        ServerLevel level = session.level;
        int elapsed = SHIFT_TOTAL - session.shiftTicks; // 1..SHIFT_TOTAL
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        float pitch = target == Layer.OTHERWORLD ? 0.72F : 1.08F;
        if (elapsed == 1) {
            level.playSound(null, px, py, pz, SoundEvents.RAID_HORN, SoundSource.AMBIENT, 1.0F, pitch);
            level.playSound(null, px, py, pz, SoundEvents.BELL_BLOCK, SoundSource.AMBIENT, 0.8F, 0.45F);
        } else if (elapsed == 12) {
            level.playSound(null, px, py, pz, SoundEvents.BELL_BLOCK, SoundSource.AMBIENT, 0.9F, 0.38F);
            level.playSound(null, px, py, pz, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 0.8F, 0.7F);
        } else if (elapsed == 22) {
            level.playSound(null, px, py, pz, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.AMBIENT, 1.0F, 0.55F);
        } else if (elapsed == SHIFT_FLIP + 2) {
            level.playSound(null, px, py, pz, SoundEvents.GLASS_BREAK, SoundSource.AMBIENT, 0.8F, 0.45F);
            level.playSound(null, px, py, pz, SoundEvents.RAID_HORN, SoundSource.AMBIENT, 0.7F, pitch * 0.85F);
        }
        if (elapsed % 3 == 0) {
            RandomSource rand = level.random;
            net.minecraft.core.particles.SimpleParticleType particle = target == Layer.OTHERWORLD ? ParticleTypes.CRIMSON_SPORE : ParticleTypes.WHITE_ASH;
            level.sendParticles(particle,
                    px + (rand.nextDouble() - 0.5) * 8.0, py + 1.0 + rand.nextDouble() * 2.0, pz + (rand.nextDouble() - 0.5) * 8.0,
                    6, 1.4, 0.6, 1.4, 0.01);
            level.sendParticles(ParticleTypes.SMOKE,
                    px + (rand.nextDouble() - 0.5) * 4.0, py + 0.6 + rand.nextDouble() * 1.6, pz + (rand.nextDouble() - 0.5) * 4.0,
                    3, 0.6, 0.4, 0.6, 0.01);
        }
        if (elapsed == SHIFT_FLIP) {
            flipWorld(session, player, target);
        }
        if (elapsed >= SHIFT_TOTAL) {
            session.shiftTicks = 0;
            session.shiftTarget = null;
            session.hudTick = 0;
            sendHud(player, session);
        } else if (elapsed < SHIFT_FLIP && elapsed % 4 == 0) {
            // Keep the flash intensity updated while the world is still tearing apart.
            sendHud(player, session);
        }
    }

    /** Rebuilds the whole station in the target layer and moves everyone to a valid spot. */
    private static void flipWorld(DreamSession session, ServerPlayer player, Layer target) {
        ServerLevel level = session.level;
        session.layer = target;
        session.hudTick = 0;
        StationBuilder.build(level, session, target);
        captureBlueprint(level);
        // Hallucinations do not survive the shift.
        for (EchoPlayerEntity echo : level.getEntitiesOfClass(EchoPlayerEntity.class, ARENA_BOX)) {
            echo.discard();
        }
        // Rooms that only exist on one side push the player back into the tunnel.
        if (target == Layer.SURFACE && StationLayout.inMaintenanceRoom(player.getX(), player.getZ())) {
            Vec3 exit = StationLayout.MAINT_EXIT_POINT;
            player.teleportTo(level, exit.x, exit.y, exit.z, Set.of(), player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            msg(player, "§7墙壁在身后合拢——维护间消失了，你被推回了隧道。");
        } else if (target == Layer.SURFACE && StationLayout.inControlRoom(player.getX(), player.getZ())) {
            Vec3 exit = StationLayout.CONTROL_EXIT_POINT;
            player.teleportTo(level, exit.x, exit.y, exit.z, Set.of(), player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            msg(player, "§7铁栅栏在身后合拢——你被推回了隧道。");
        }
        if (stalker != null && stalker.isAlive()) {
            stalker.alertTicks = 0;
            if (stalker.distanceTo(player) < 8.0F) {
                teleportSmilerNearPlayer(stalker, level, player, 10.0);
            }
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.AMBIENT, 0.9F, target == Layer.OTHERWORLD ? 0.6F : 1.4F);
        sendTitle(player, target.title, target.subtitle, 5, 45, 15);
        msg(player, target == Layer.OTHERWORLD
                ? "§c[里世界] §7血锈爬满了站台。这里是同一座站台的另一面：候车室被铁栏封死，控制室和隧道里的维护间敞开着。"
                : "§7[表世界] §7灰雾重新笼罩下来。你回到了表世界：候车室恢复了，控制室被铁栏封死。");
        sendHud(player, session);
    }

    /** Called when a rusted mirror is used. */
    public static void onMirrorUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (session.stage == Stage.FINAL_CHASE || session.stage == Stage.ENDING) {
            actionBar(player, "§c镜面已经碎成了血锈。回不去了。");
            return;
        }
        if (session.shiftCooldown > 0) {
            int seconds = (session.shiftCooldown + 19) / 20;
            actionBar(player, "§7镜面还在颤动……稍等 " + seconds + " 秒。");
            return;
        }
        Layer target = session.layer.opposite();
        if (beginShift(session, player, target, false)) {
            actionBar(player, target == Layer.OTHERWORLD ? "§c镜中的站台正在腐烂……" : "§7镜中泛起了灰白的雾……");
        }
    }

    private static void tickFinalChase(DreamSession session, ServerPlayer player) {
        // Do not look back.
        if (player.getZ() < StationLayout.FINAL_LOOKBACK_Z) {
            boolean lookingBack = player.getLookAngle().z > 0.12;
            if (lookingBack) {
                session.lookBackTicks++;
            } else {
                session.lookBackTicks = Math.max(0, session.lookBackTicks - 2);
            }
            if (session.lookBackTicks >= 5 && session.lookBackPenaltyCooldown <= 0) {
                session.lookBackTicks = 0;
                session.lookBackPenaltyCooldown = 34;
                session.sanity = Math.max(0.0F, session.sanity - 15.0F);
                session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 1.0F, 1.1F);
                player.hurt(session.level.damageSources().magic(), 2.0F);
                if (activeSession != session) {
                    return; // lethal damage handler woke the player up
                }
                if (stalker != null && stalker.isAlive()) {
                    teleportSmilerBehindForChase(stalker, session.level, player);
                    stalker.alertFor(2000);
                }
                actionBar(player, "§c不要回头！它就在你身后。");
            }
        }
        if (player.getZ() <= StationLayout.ENDING_TRIGGER_Z) {
            startEnding(session, player);
        }
    }

    private static void tickEnding(DreamSession session, ServerPlayer player) {
        session.endingTicks++;
        double ax = StationLayout.ENDING_ANCHOR.getX() + 0.5;
        double ay = StationLayout.STAND_Y;
        double az = StationLayout.ENDING_ANCHOR.getZ() + 0.5;
        double yawDiff = Math.abs(Mth.wrapDegrees(player.getYRot() - StationLayout.ENDING_YAW));
        if (player.position().distanceToSqr(ax, ay, az) > 0.05 || yawDiff > 20.0F) {
            player.teleportTo(session.level, ax, ay, az, Set.of(), StationLayout.ENDING_YAW, 0.0F);
        }
        player.setDeltaMovement(Vec3.ZERO);

        if (session.endingTicks == 1) {
            sendTitle(player, "wake up,", "neo,", 5, 34, 8);
            session.level.playSound(null, ax, ay, az, SoundEvents.AMBIENT_CAVE, SoundSource.AMBIENT, 0.8F, 0.6F);
        }
        if (session.endingTicks == 40) {
            sendTitle(player, "we still find u", "", 5, 38, 10);
            session.level.playSound(null, ax, ay, az, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 0.9F, 0.7F);
        }
        if (session.endingTicks >= 94) {
            finishSession(player, session, true);
        }
    }

    // ------------------------------------------------------------------ rule two: the calling voice

    private static void tickRuleCall(DreamSession session, ServerPlayer player) {
        if (session.callCooldown > 0) {
            session.callCooldown--;
        }
        if (session.callCooldown <= 0 && !session.promptActive && session.puzzlePromptSlot < 0
                && session.shiftTicks <= 0 && session.stage != Stage.ENDING) {
            session.callCooldown = 420 + session.level.random.nextInt(320);
            session.callUntil = (int) session.level.getGameTime() + 100;
            msg(player, "§5[？？？] §7……" + session.playerName + "……过来……");
            actionBar(player, "§8……别回应。");
            session.level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(),
                    SoundEvents.ENDERMAN_STARE, SoundSource.HOSTILE, 0.85F, 0.45F);
            session.level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(),
                    SoundEvents.GHAST_HURT, SoundSource.HOSTILE, 0.3F, 0.5F);
        }
    }

    // ------------------------------------------------------------------ sanity & hallucinations

    private static void tickSanity(DreamSession session, ServerPlayer player) {
        if (session.whisperCooldown > 0) session.whisperCooldown--;
        if (session.footstepCooldown > 0) session.footstepCooldown--;
        if (session.echoCooldown > 0) session.echoCooldown--;
        if (session.stage == Stage.ENDING || session.shiftTicks > 0) {
            return;
        }
        RandomSource rand = session.level.random;

        // Gentle passive drain: sanity is mainly lost by breaking rules and meeting the Smiler.
        // (The old values drained ~half the bar in two minutes of normal exploration, which buried
        // the screen in vignette/echoes before the player could even read the signs.)
        // The otherworld gnaws a little faster than the foggy surface world.
        float drain = switch (session.stage) {
            case EXPLORE -> session.layer == Layer.OTHERWORLD ? 0.012F : 0.006F;
            case TUNNEL -> session.layer == Layer.OTHERWORLD ? 0.018F : 0.010F;
            case FINAL_CHASE -> 0.06F;
            default -> 0.0F;
        };
        session.sanity = Mth.clamp(session.sanity - drain, 0.0F, 100.0F);
        if (stalker != null && stalker.isAlive() && stalker.distanceTo(player) < 12.0F) {
            session.sanity = Math.max(0.0F, session.sanity - 0.03F);
        }
        if (session.lightTicks > 0) {
            session.sanity = Math.max(0.0F, session.sanity - 0.02F);
        }

        if (session.sanity < 60.0F && session.whisperCooldown <= 0) {
            double angle = rand.nextDouble() * Math.PI * 2.0;
            double dist = 3.0 + rand.nextDouble() * 4.0;
            double wx = player.getX() + Math.cos(angle) * dist;
            double wz = player.getZ() + Math.sin(angle) * dist;
            float pitch = session.sanity < 30.0F ? 0.42F : 0.58F;
            session.level.playSound(null, wx, player.getY() + 0.9, wz,
                    SoundEvents.GHAST_HURT, SoundSource.AMBIENT, 0.3F, pitch);
            if (session.sanity < 30.0F) {
                session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 0.65F, 0.9F);
            }
            session.whisperCooldown = session.sanity < 30.0F ? 55 + rand.nextInt(45) : 120 + rand.nextInt(80);
        }

        if (session.sanity < 40.0F && session.footstepCooldown <= 0) {
            Vec3 look = player.getLookAngle();
            double bx = player.getX() - look.x * 2.3;
            double bz = player.getZ() - look.z * 2.3;
            session.level.playSound(null, bx, player.getY(), bz,
                    SoundEvents.DEEPSLATE_TILES_STEP, SoundSource.AMBIENT, 0.95F, 0.7F);
            if (session.sanity < 20.0F && rand.nextBoolean()) {
                session.level.playSound(null, bx - look.x * 0.6, player.getY(), bz - look.z * 0.6,
                        SoundEvents.DEEPSLATE_TILES_STEP, SoundSource.AMBIENT, 0.7F, 0.62F);
            }
            session.footstepCooldown = 18 + rand.nextInt(28);
        }

        if (session.sanity < 42.0F && session.echoCooldown <= 0
                && (session.stage == Stage.EXPLORE || session.stage == Stage.TUNNEL)) {
            trySpawnEcho(session, player);
        }
    }

    private static void trySpawnEcho(DreamSession session, ServerPlayer player) {
        if (!session.level.getEntitiesOfClass(EchoPlayerEntity.class, ARENA_BOX).isEmpty()) {
            return;
        }
        Vec3 look = player.getLookAngle();
        double behindAngle = Math.atan2(look.z, look.x) + Math.PI;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = behindAngle + (session.level.random.nextDouble() - 0.5) * 1.9;
            double dist = 7.0 + session.level.random.nextDouble() * 3.2;
            double x = player.getX() + Math.cos(angle) * dist;
            double z = player.getZ() + Math.sin(angle) * dist;
            if (!isStandable(session.level, x, z)) {
                continue;
            }
            EchoPlayerEntity echo = new EchoPlayerEntity(ModEntities.ECHO_PLAYER.get(), session.level);
            echo.setOwner(player);
            echo.moveTo(x, StationLayout.STAND_Y, z, 0.0F, 0.0F);
            session.level.addFreshEntity(echo);
            session.level.sendParticles(ParticleTypes.SMOKE, x, 66.0, z, 10, 0.25, 0.5, 0.25, 0.01);
            session.echoCooldown = 380 + session.level.random.nextInt(180);
            return;
        }
        session.echoCooldown = 50;
    }

    public static void onEchoVanished(ServerPlayer owner, EchoPlayerEntity echo) {
        DreamSession session = sessionForPlayer(owner);
        if (session == null) {
            return;
        }
        session.sanity = Math.max(0.0F, session.sanity - 7.0F);
        session.echoCooldown = 380 + session.level.random.nextInt(180);
        actionBar(owner, "§8那个「你」消失了。它刚才就站在你身后。");
        session.level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 0.8F, 1.1F);
    }

    // ------------------------------------------------------------------ block interactions

    private static void shiftingHint(ServerPlayer player) {
        actionBar(player, "§8世界正在扭曲……");
    }

    private static boolean hasFuse(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(ModItems.FUSE.get())) {
                return true;
            }
        }
        return false;
    }

    private static boolean removeFuseFromInventory(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(ModItems.FUSE.get())) {
                inv.getItem(i).shrink(1);
                if (inv.getItem(i).isEmpty()) {
                    inv.setItem(i, ItemStack.EMPTY);
                }
                inv.setChanged();
                player.inventoryMenu.broadcastChanges();
                return true;
            }
        }
        return false;
    }

    public static void onMedicalRecordUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (session.fragments[0] >= 0) {
            actionBar(player, "§7病历上的谜题你已经解开了。");
            return;
        }
        openPuzzlePrompt(session, player, 0);
    }

    public static void onClawMarksUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (session.fragments[1] >= 0) {
            actionBar(player, "§7那些抓痕的谜题你已经解开了。");
            return;
        }
        openPuzzlePrompt(session, player, 1);
    }

    public static void onRecorderUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (session.fragments[2] >= 0) {
            actionBar(player, "§7录音带已经取走了。");
            return;
        }
        if (session.lightTicks <= 0) {
            actionBar(player, "§7太暗了，什么也看不清。先拉下墙上的照明闸。");
            session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5F, 1.2F);
            return;
        }
        openPuzzlePrompt(session, player, 2);
    }

    /** Opens the chat riddle prompt for one fragment slot. */
    private static void openPuzzlePrompt(DreamSession session, ServerPlayer player, int slot) {
        session.promptActive = false;
        session.puzzlePromptSlot = slot;
        session.puzzlePromptExpiresAt = (int) session.level.getGameTime() + 1200;
        session.callUntil = 0;
        sendPuzzleRiddle(session, player, slot);
        actionBar(player, "§d在聊天栏输入第 " + (slot + 1) + " 位密码的答案（0-9）…");
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BELL, SoundSource.BLOCKS, 0.5F, 1.1F);
        session.hudTick = 0;
        sendHud(player, session);
    }

    private static void sendPuzzleRiddle(DreamSession session, ServerPlayer player, int slot) {
        msg(player, "§d[记忆碎片·" + DreamPuzzles.slotName(slot) + "·谜题] §f" + DreamPuzzles.riddleLine1(session, slot));
        msg(player, "§d[规则] §f" + DreamPuzzles.riddleLine2(session, slot));
        msg(player, "§7把答案（一位数字 0-9）发到聊天栏；输入 §fhint §7重看线索，§fcancel §7放弃。");
    }

    public static void onFuseBoxUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (session.fuseInstalled) {
            actionBar(player, "§7保险丝盒已经空了。");
            return;
        }
        if (hasFuse(player)) {
            actionBar(player, "§7保险丝盒空了。你手里已经有一根锈保险丝——去控制室装到照明闸上。");
            return;
        }
        ItemStack fuse = new ItemStack(ModItems.FUSE.get());
        if (!player.getInventory().add(fuse)) {
            player.drop(fuse, false);
            msg(player, "§6[维护间] §f你取出一根 §e锈保险丝§f。背包满了，它掉在了脚边。");
        } else {
            msg(player, "§6[维护间] §f你从保险丝盒里取出一根 §e锈保险丝§f。控制室的照明闸缺的就是它。");
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6F, 1.3F);
        actionBar(player, "§6拿到了锈保险丝。");
        session.hudTick = 0;
    }

    public static void onLightSwitchUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (!session.fuseInstalled) {
            if (removeFuseFromInventory(player)) {
                session.fuseInstalled = true;
                session.level.playSound(null, 13.0, 66.0, -24.0, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, 0.9F, 1.1F);
                msg(player, "§6[照明闸] §f你把 §e锈保险丝 §f按进了保险丝座。再拉一次闸，灯才会亮。");
                actionBar(player, "§a保险丝已装好。再拉一次照明闸。");
                session.hudTick = 0;
            } else {
                session.level.playSound(null, 13.0, 66.0, -24.0, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7F, 0.5F);
                msg(player, "§e[照明闸] §f保险丝座是空的——少了一根 §e锈保险丝§f。");
                msg(player, "§7去隧道西侧的 §f维护间§f（里世界的破墙）找保险丝盒。");
                actionBar(player, "§e照明闸没有保险丝。");
            }
            return;
        }
        if (session.lightTicks > 0 || session.lightCooldown > 0) {
            actionBar(player, "§7照明闸正在冷却……");
            return;
        }
        session.lightTicks = session.lightDuration;
        session.lightCooldown = session.lightDuration + 50;
        StationBuilder.setLamps(session.level, true);
        if (stalker == null || !stalker.isAlive()) {
            spawnStalker(session);
        }
        if (stalker != null) {
            stalker.alertFor(190);
        }
        session.level.playSound(null, 13.0, 66.0, -24.0, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 1.0F, 0.8F);
        session.level.playSound(null, 8.0, 68.0, -24.0, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 0.9F, 0.7F);
        msg(player, "§e灯亮了，只亮几秒。录音带就在角落——它正朝这里过来。");
        actionBar(player, "§e快看录音带。它听见了。");
    }

    /**
     * Called from the block right-click event. Makes the closed iron/obsidian gate blocks themselves
     * respond to clicks: the exit gate starts the password prompt, the quiet gate explains its rule.
     */
    public static boolean onDreamGateClicked(ServerPlayer player, BlockPos pos) {
        DreamSession session = sessionForPlayer(player);
        if (session == null) {
            return false;
        }
        boolean quietGate = pos.getZ() == -15 && pos.getX() >= -1 && pos.getX() <= 1 && pos.getY() >= 65 && pos.getY() <= 67;
        boolean exitGate = pos.getZ() == -48 && pos.getX() >= -1 && pos.getX() <= 1 && pos.getY() >= 65 && pos.getY() <= 67;
        if ((quietGate || exitGate) && session.shiftTicks > 0) {
            shiftingHint(player);
            return true;
        }
        if (quietGate) {
            if (session.stage == Stage.EXPLORE) {
                actionBar(player, "§7安静门：站在门前，按住 §fShift §7潜行并保持静止 4 秒。");
                session.actionBarCooldown = 8;
            }
            return true;
        }
        if (exitGate) {
            if (session.stage == Stage.FINAL_CHASE) {
                actionBar(player, "§c门已经开了。跑，不要回头！");
                return true;
            }
            if (session.stage == Stage.ENDING) {
                return true;
            }
            onKeypadUsed(player);
            return true;
        }
        return false;
    }

    public static void onKeypadUsed(ServerPlayer player) {
        DreamSession session = requireSession(player);
        if (session == null) return;
        if (session.shiftTicks > 0) {
            shiftingHint(player);
            return;
        }
        if (session.stage == Stage.FINAL_CHASE) {
            actionBar(player, "§c门已经开了。跑，不要回头。");
            return;
        }
        if (session.stage == Stage.ENDING) {
            return;
        }
        // Without all three fragments the door refuses politely instead of letting the player
        // waste guesses (and sanity) on a code they cannot know yet.
        if (!session.hasAllFragments()) {
            StringBuilder missing = new StringBuilder();
            appendMissingFragment(missing, session, 0, "病历（表世界·候车室）");
            appendMissingFragment(missing, session, 1, "抓痕（站台尽头的墙）");
            appendMissingFragment(missing, session, 2, "录音带（里世界·控制室 · 先装保险丝再开照明闸）");
            msg(player, "§e[密码门] §7还缺 " + missing.toString() + "。找齐三块碎片再来，已找到的密码位显示在左上角 HUD。");
            actionBar(player, "§e还缺记忆碎片：" + missing.toString());
            session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.NOTE_BLOCK_BELL, SoundSource.BLOCKS, 0.5F, 0.55F);
            session.actionBarCooldown = 10;
            return;
        }
        session.puzzlePromptSlot = -1;
        session.promptActive = true;
        session.promptExpiresAt = (int) session.level.getGameTime() + 1200;
        session.callUntil = 0;
        msg(player, "§b[密码门] §f请在聊天栏输入三位密码（按 §fT §b打开聊天输入；输入 §ccancel §f取消）。");
        actionBar(player, "§b在聊天栏输入三位密码（按 T 打开聊天）…");
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BELL, SoundSource.BLOCKS, 0.6F, 1.5F);
        sendHud(player, session);
    }

    private static void appendMissingFragment(StringBuilder builder, DreamSession session, int slot, String description) {
        if (session.fragments[slot] >= 0) {
            return;
        }
        if (builder.length() > 0) {
            builder.append("、");
        }
        builder.append(description);
    }

    private static void collectFragment(DreamSession session, ServerPlayer player, int slot) {
        if (session.fragments[slot] >= 0) {
            return;
        }
        int[] slotOfIndex = {0, 1, 2};
        session.fragments[slotOfIndex[slot]] = session.code[slot];
        session.sanity = Math.max(0.0F, session.sanity - 4.0F);
        String name = switch (slot) {
            case 0 -> "病历";
            case 1 -> "抓痕";
            default -> "录音带";
        };
        String text = "§d[记忆碎片·" + name + "] §f第 " + (slot + 1) + " 位密码是 §e" + session.code[slot] + "§f。";
        msg(player, text);
        actionBar(player, text);
        int found = 0;
        for (int value : session.fragments) {
            if (value >= 0) found++;
        }
        sendTitle(player, name + " · 第 " + (slot + 1) + " 位", "密码 " + session.code[slot] + "  （" + found + "/3）", 5, 35, 10);
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.9F, 1.2F);
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BELL, SoundSource.PLAYERS, 0.6F, 1.4F);
        if (session.hasAllFragments()) {
            sendTitle(player, "密码已拼齐", "去隧道尽头的密码门（右键铁门或密码器）", 8, 45, 12);
            msg(player, "§a三块碎片拼出了完整的密码。去隧道尽头的密码门：右键铁门或密码器，在聊天栏输入它。");
        }
        session.hudTick = 0;
    }

    /** Called from ServerChatEvent. Returns true if the chat message must be cancelled. */
    public static boolean handleChat(ServerPlayer player, String rawText) {
        DreamSession session = sessionForPlayer(player);
        if (session == null) {
            return false;
        }
        int now = (int) session.level.getGameTime();

        if (session.promptActive) {
            if (now > session.promptExpiresAt) {
                session.promptActive = false;
                actionBar(player, "§7密码输入超时了。");
                return true;
            }
            String text = normalizeCodeInput(rawText);
            if (text.equalsIgnoreCase("cancel") || text.equals("取消")) {
                session.promptActive = false;
                actionBar(player, "§7已取消输入。");
                return true;
            }
            if (text.matches("\\d{3}")) {
                session.promptActive = false;
                if (text.equals(session.codeString())) {
                    startFinalChase(session, player);
                } else {
                    wrongCode(session, player);
                }
                return true;
            }
            actionBar(player, "§7请输入三位数字（半角/全角均可），或输入 cancel 取消。");
            session.promptExpiresAt = now + 900;
            return true;
        }

        // Riddle answer for one memory fragment (病历 / 抓痕 / 录音带).
        if (session.puzzlePromptSlot >= 0) {
            if (now > session.puzzlePromptExpiresAt) {
                session.puzzlePromptSlot = -1;
                actionBar(player, "§7谜题输入超时了。再点一次线索可以重新开始。");
                return true;
            }
            String text = normalizeCodeInput(rawText);
            if (text.equalsIgnoreCase("cancel") || text.equals("取消")) {
                session.puzzlePromptSlot = -1;
                actionBar(player, "§7已放弃作答。");
                return true;
            }
            if (text.equalsIgnoreCase("hint") || text.equals("提示") || text.equals("线索")) {
                sendPuzzleRiddle(session, player, session.puzzlePromptSlot);
                session.puzzlePromptExpiresAt = now + 1200;
                return true;
            }
            if (text.matches("\\d")) {
                int answer = text.charAt(0) - '0';
                int slot = session.puzzlePromptSlot;
                if (answer == session.code[slot]) {
                    session.puzzlePromptSlot = -1;
                    collectFragment(session, player, slot);
                } else {
                    wrongPuzzleAnswer(session, player, slot, text);
                }
                return true;
            }
            actionBar(player, "§7请输入一位数字（0-9）；输入 hint 重看线索，cancel 取消。");
            session.puzzlePromptExpiresAt = now + 900;
            return true;
        }

        // Rule two: answering the voice.
        if (now <= session.callUntil) {
            session.callUntil = 0;
            session.sanity = Math.max(0.0F, session.sanity - 15.0F);
            session.penaltyCooldown = 40;
            if (stalker != null && stalker.isAlive()) {
                stalker.alertFor(110);
            }
            session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 0.9F, 1.2F);
            msg(player, "§c[？？？] §7……它听见你了。");
            actionBar(player, "§c你回应了呼唤。");
        }
        return false;
    }

    /**
     * Normalizes chat code input: strips whitespace and converts full-width digits (０-９, common
     * with Chinese IMEs) to ASCII so "５０９" works the same as "509".
     */
    private static String normalizeCodeInput(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        StringBuilder builder = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c >= '０' && c <= '９') {
                builder.append((char) ('0' + (c - '０')));
            } else if (!Character.isWhitespace(c)) {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    private static void wrongCode(DreamSession session, ServerPlayer player) {
        session.sanity = Math.max(0.0F, session.sanity - 10.0F);
        if (stalker != null && stalker.isAlive()) {
            stalker.alertFor(70);
        }
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_STARE, SoundSource.HOSTILE, 1.0F, 0.5F);
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 0.6F);
        msg(player, "§c[密码门] §f密码错误。它笑得更开了。");
        actionBar(player, "§c密码错误。");
        session.penaltyCooldown = 30;
    }

    private static void wrongPuzzleAnswer(DreamSession session, ServerPlayer player, int slot, String input) {
        session.sanity = Math.max(0.0F, session.sanity - 3.0F);
        session.puzzlePromptExpiresAt = (int) session.level.getGameTime() + 900;
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BASS, SoundSource.BLOCKS, 0.7F, 0.5F);
        msg(player, "§c[谜题·" + DreamPuzzles.slotName(slot) + "] §f『" + input + "』……不对。再想想，或输入 §fhint §f重看线索。");
        actionBar(player, "§c答案不对，再试一次。");
        session.hudTick = 0;
    }

    private static void startFinalChase(DreamSession session, ServerPlayer player) {
        session.stage = Stage.FINAL_CHASE;
        session.stageTicks = 0;
        session.promptActive = false;
        session.puzzlePromptSlot = -1;
        session.shiftTicks = 0;
        session.shiftTarget = null;
        session.lookBackTicks = 0;
        session.lookBackPenaltyCooldown = 20;
        // The final chase always happens in the otherworld: if the player is still in the
        // surface world, the door tears them across instantly.
        if (session.layer == Layer.SURFACE) {
            session.layer = Layer.OTHERWORLD;
            StationBuilder.build(session.level, session, Layer.OTHERWORLD);
            captureBlueprint(session.level);
            for (EchoPlayerEntity echo : session.level.getEntitiesOfClass(EchoPlayerEntity.class, ARENA_BOX)) {
                echo.discard();
            }
            msg(player, "§c门后的世界瞬间腐烂——你被拽进了里世界。");
        }
        StationBuilder.openExitGate(session.level);
        session.level.setDayTime(18000L);
        session.level.playSound(null, 0.5, 66.0, -48.0, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.5F);
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.8F, 0.5F);
        session.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 0.9F, 0.8F);
        sendTitle(player, "不要回头", "跑。", 5, 55, 10);
        msg(player, "§c[密码门] §f密码正确。门开了——它在看着你。");
        msg(player, "§c不要回头，一直跑到白光里。");

        if (stalker == null || !stalker.isAlive()) {
            spawnStalker(session);
        }
        if (stalker != null) {
            double behindZ = Mth.clamp(player.getZ() + 11.0, -46.0, -33.0);
            stalker.setPos(0.5, StationLayout.STAND_Y, behindZ);
            stalker.setDeltaMovement(Vec3.ZERO);
            stalker.alertFor(2400);
        }
        session.hudTick = 0;
    }

    private static void startEnding(DreamSession session, ServerPlayer player) {
        session.stage = Stage.ENDING;
        session.stageTicks = 0;
        session.endingTicks = 0;
        session.promptActive = false;
        session.puzzlePromptSlot = -1;
        session.shiftTicks = 0;
        session.shiftTarget = null;
        if (stalker != null) {
            stalker.discard();
            stalker = null;
        }
        for (EchoPlayerEntity echo : session.level.getEntitiesOfClass(EchoPlayerEntity.class, ARENA_BOX)) {
            echo.discard();
        }
        StationBuilder.placeEndingSign(session.level);
        double ax = StationLayout.ENDING_ANCHOR.getX() + 0.5;
        double ay = StationLayout.STAND_Y;
        double az = StationLayout.ENDING_ANCHOR.getZ() + 0.5;
        player.teleportTo(session.level, ax, ay, az, Set.of(), StationLayout.ENDING_YAW, 0.0F);
        player.setDeltaMovement(Vec3.ZERO);
        session.hudTick = 0;
        sendHud(player, session);
    }

    // ------------------------------------------------------------------ watcher / echo helpers

    private static void spawnCloudWatchers(ServerLevel level) {
        for (double[] watcher : StationLayout.CLOUD_WATCHERS) {
            SmilerEntity smiler = new SmilerEntity(ModEntities.SMILER.get(), level);
            smiler.setVariant(SmilerEntity.VARIANT_CLOUD_WATCHER);
            smiler.moveTo(watcher[0], watcher[1], watcher[2], 180.0F, 0.0F);
            level.addFreshEntity(smiler);
        }
    }

    private static void spawnStalker(DreamSession session) {
        SmilerEntity smiler = new SmilerEntity(ModEntities.SMILER.get(), session.level);
        smiler.setVariant(SmilerEntity.VARIANT_STALKER);
        double z = -42.0 - (session.seed & 1L) * 2.0;
        smiler.moveTo(0.5, StationLayout.STAND_Y, z, 0.0F, 0.0F);
        session.level.addFreshEntity(smiler);
        stalker = smiler;
        session.watcherSpawned = true;
    }

    private static boolean isStandable(ServerLevel level, double x, double z) {
        if (!StationLayout.inStation(x, z)) {
            return false;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        BlockPos feet = new BlockPos(bx, 65, bz);
        if (!level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()) {
            return false;
        }
        BlockPos ground = new BlockPos(bx, 64, bz);
        return level.getBlockState(ground).isSolidRender(level, ground);
    }

    /** Teleports the stalker to a spot near the player that is currently outside their view. */
    public static boolean teleportSmilerNearPlayer(SmilerEntity smiler, ServerLevel level, ServerPlayer player, double distance) {
        Vec3 look = player.getLookAngle();
        double behind = Math.atan2(look.z, look.x) + Math.PI;
        for (int attempt = 0; attempt < 28; attempt++) {
            double spread = attempt < 18 ? 1.25 : Math.PI * 2.0;
            double angle = behind + (level.random.nextDouble() - 0.5) * 2.0 * spread;
            double radius = distance + level.random.nextDouble() * 2.5;
            double x = player.getX() + Math.cos(angle) * radius;
            double z = player.getZ() + Math.sin(angle) * radius;
            if (!isStandable(level, x, z) || StationLayout.inMaintenanceRoom(x, z)) {
                continue;
            }
            Vec3 candidate = new Vec3(x, StationLayout.STAND_Y, z);
            Vec3 toCandidate = candidate.add(0, 1.0, 0).subtract(player.getEyePosition()).normalize();
            if (player.getLookAngle().dot(toCandidate) > 0.18) {
                continue;
            }
            AABB moved = smiler.getBoundingBox().move(x - smiler.getX(), StationLayout.STAND_Y - smiler.getY(), z - smiler.getZ());
            if (!level.noCollision(smiler, moved)) {
                continue;
            }
            smiler.setPos(x, StationLayout.STAND_Y, z);
            smiler.setDeltaMovement(Vec3.ZERO);
            return true;
        }
        if (isStandable(level, 0.5, 9.5)) {
            smiler.setPos(0.5, StationLayout.STAND_Y, 9.5);
            smiler.setDeltaMovement(Vec3.ZERO);
            return true;
        }
        return false;
    }

    /** Puts the stalker a few blocks behind the player inside the corridor/tunnel. */
    public static boolean teleportSmilerBehindForChase(SmilerEntity smiler, ServerLevel level, ServerPlayer player) {
        double behind = player.getZ() + 5.5;
        if (player.getZ() < StationLayout.FINAL_LOOKBACK_Z) {
            behind = Math.min(behind, -49.8);
        }
        behind = Mth.clamp(behind, -68.5, -33.0);
        double x = Mth.clamp(player.getX(), -1.3, 1.3);
        smiler.setPos(x, StationLayout.STAND_Y, behind);
        smiler.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    // ------------------------------------------------------------------ waking up

    public static void onPlayerLogout(ServerPlayer player) {
        PENDING_ENTRIES.remove(player.getUUID());
        DreamSession session = sessionForPlayer(player);
        if (session == null) {
            return;
        }
        try {
            if (player.getServer() != null && player.level() == session.level) {
                finishSession(player, session, false);
            } else {
                cleanupSessionWithoutPlayer(player.getServer(), session);
            }
        } catch (Throwable throwable) {
            // Another mod may throw from its dimension-change listener while the player is leaving.
            // Fall back to restoring the saved state in place and still remove the ephemeral level.
            DreamWorld.LOGGER.warn("Failed to teleport player out on logout; restoring state in place", throwable);
            if (activeSession == session) {
                activeSession = null;
            }
            stalker = null;
            try {
                applySavedState(player, session, false);
            } catch (Throwable ignored) {
            }
            cleanupLevel(player.getServer(), session);
        }
    }

    /** Called from LivingIncomingDamageEvent BEFORE lethal damage is applied. Returns true if the hit was cancelled. */
    public static boolean onLethalDamage(ServerPlayer player, float incomingDamage) {
        DreamSession session = sessionForPlayer(player);
        if (session == null) {
            return false;
        }
        if (incomingDamage >= player.getHealth()) {
            finishSession(player, session, false);
            return true;
        }
        return false;
    }

    public static boolean forceWake(ServerPlayer player) {
        DreamSession session = sessionForPlayer(player);
        if (session == null) {
            return false;
        }
        finishSession(player, session, false);
        return true;
    }

    public static void onServerStopping(MinecraftServer server) {
        PENDING_ENTRIES.clear();
        DreamSession session = activeSession;
        if (session == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(session.playerId);
        if (player != null && player.level() == session.level) {
            try {
                finishSession(player, session, false);
            } catch (Throwable throwable) {
                DreamWorld.LOGGER.warn("Failed to wake player during server stop", throwable);
                cleanupSessionWithoutPlayer(server, session);
            }
        } else {
            cleanupSessionWithoutPlayer(server, session);
        }
    }

    private static void finishSession(ServerPlayer player, DreamSession session, boolean success) {
        if (activeSession != session) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            cleanupSessionWithoutPlayer(null, session);
            return;
        }
        activeSession = null;
        stalker = null;
        DreamWorld.LOGGER.info("Dream {} ended for {} (success={})", session.levelKey.location(), session.playerName, success);

        ServerLevel target = server.getLevel(session.originDim);
        if (target == null) {
            target = server.overworld();
        }
        Vec3 wake = findWakePosition(target, session);
        if (player.level() != target) {
            player.teleportTo(target, wake.x, wake.y, wake.z, session.originYaw, 0.0F);
        }
        applySavedState(player, session, success);
        sendPayload(player, S2CDreamHudPayload.inactive());

        if (success) {
            sendTitle(player, "醒", "你从床上醒来。", 10, 55, 20);
            msg(player, "§e[系统] §f昨晚你睡了个好梦。你似乎做了一个很美好的梦，在睡着期间你的神经活动很丰富。");
            msg(player, "§7你背包里的入梦餐点，已经被替换成了 §6圣徽·醒梦 §7（通关证明）。");
            sendPayload(player, new S2CToastPayload(
                    "系统提示", "你似乎做了一个很美好的梦，在睡着期间你的神经活动很丰富。"));
            target.playSound(null, wake.x, wake.y, wake.z, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.9F, 1.0F);
            target.playSound(null, wake.x, wake.y, wake.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.5F, 1.5F);
        } else {
            sendTitle(player, "你惊醒了", "梦在尖叫中结束。你什么也没能带出来。", 10, 55, 20);
            msg(player, "§c[梦世界] §7你猛地从床上坐起。掌心空空如也——入梦餐点已经被吃掉了。");
            target.playSound(null, wake.x, wake.y, wake.z, SoundEvents.GHAST_HURT, SoundSource.PLAYERS, 0.35F, 0.6F);
        }

        cleanupLevel(server, session);
    }

    private static void handleExternalLeave(ServerPlayer player, DreamSession session) {
        if (activeSession != session) {
            return;
        }
        MinecraftServer server = player.getServer();
        activeSession = null;
        stalker = null;
        applySavedState(player, session, false);
        sendPayload(player, S2CDreamHudPayload.inactive());
        msg(player, "§c[梦世界] §7梦境被外力中断了。你被拽了出来，什么也没能带走。");
        cleanupLevel(server, session);
    }

    private static void cleanupSessionWithoutPlayer(@Nullable MinecraftServer server, DreamSession session) {
        if (activeSession == session) {
            activeSession = null;
        }
        stalker = null;
        cleanupLevel(server, session);
    }

    private static void cleanupLevel(@Nullable MinecraftServer server, DreamSession session) {
        ServerLevel level = session.level;
        try {
            List<Entity> entities = new ArrayList<>();
            level.getAllEntities().forEach(entities::add);
            for (Entity entity : entities) {
                if (!(entity instanceof ServerPlayer)) {
                    entity.discard();
                }
            }
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.warn("Failed to discard dream entities", throwable);
        }
        if (server != null) {
            destroyLevel(server, session.levelKey, level);
        }
    }

    /** Removes the level from the server, closes it and deletes its dimension directory. */
    private static void destroyLevel(MinecraftServer server, ResourceKey<Level> key, ServerLevel level) {
        blueprintStates = null;
        guardRestoredSinceLog = 0;
        server.levels.remove(key);
        try {
            NeoForge.EVENT_BUS.post(new LevelEvent.Unload(level));
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.warn("Error posting LevelEvent.Unload for ephemeral dream", throwable);
        }
        try {
            level.close();
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.warn("Error closing ephemeral dream level", throwable);
        }
        deleteDimensionDirectory(server, key);
    }

    private static void deleteDimensionDirectory(MinecraftServer server, ResourceKey<Level> key) {
        try {
            Path dir = server.storageSource.getDimensionPath(key);
            if (Files.exists(dir)) {
                try (Stream<Path> walk = Files.walk(dir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                }
            }
            // Tidy up the namespace folder if it became empty.
            Path parent = dir.getParent();
            if (parent != null && Files.isDirectory(parent)) {
                try (Stream<Path> children = Files.list(parent)) {
                    if (children.findAny().isEmpty()) {
                        Files.deleteIfExists(parent);
                    }
                }
            }
            if (Files.exists(dir)) {
                DreamWorld.LOGGER.warn("Dream dimension directory still exists after deletion: {}", dir);
            }
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.warn("Failed to delete ephemeral dream dimension directory for {}", key.location(), throwable);
        }
    }

    // ------------------------------------------------------------------ state restore helpers

    private static Vec3 findWakePosition(ServerLevel target, DreamSession session) {
        BlockPos bedPos = session.bedPos;
        BlockState state = target.getBlockState(bedPos);
        if (state.getBlock() instanceof BedBlock) {
            Optional<Vec3> stand = BedBlock.findStandUpPosition(EntityType.PLAYER, target, bedPos,
                    state.getValue(BedBlock.FACING), session.originYaw);
            if (stand.isPresent()) {
                return stand.get();
            }
        }
        BlockPos above = bedPos.above();
        if (target.getBlockState(above).isAir() && target.getBlockState(above.above()).isAir()) {
            return new Vec3(bedPos.getX() + 0.5, bedPos.getY() + 1.0, bedPos.getZ() + 0.5);
        }
        BlockPos spawn = target.getSharedSpawnPos();
        return new Vec3(spawn.getX() + 0.5, spawn.getY() + 0.2, spawn.getZ() + 0.5);
    }

    /** Restores inventory, vitals, effects, XP and game mode. On success the Sacred Proof replaces the consumed pastry. */
    private static void applySavedState(ServerPlayer player, DreamSession session, boolean success) {
        player.removeAllEffects();
        for (MobEffectInstance instance : session.savedEffects) {
            player.addEffect(new MobEffectInstance(instance));
        }
        Inventory inv = player.getInventory();
        inv.clearContent();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = i < session.savedInventory.size() ? session.savedInventory.get(i).copy() : ItemStack.EMPTY;
            inv.setItem(i, stack);
        }
        inv.selected = Mth.clamp(session.savedSelectedSlot, 0, 8);
        if (success) {
            ItemStack proof = new ItemStack(ModItems.SACRED_PROOF.get());
            if (inv.getItem(session.entrySlot).isEmpty()) {
                inv.setItem(session.entrySlot, proof);
            } else if (!inv.add(proof)) {
                player.drop(proof, false);
            }
        }
        inv.setChanged();

        player.setGameMode(session.originGameType);
        float restoredHealth = session.savedHealth <= 0.0F
                ? player.getMaxHealth()
                : Math.min(session.savedHealth, player.getMaxHealth());
        player.setHealth(Math.max(1.0F, restoredHealth));
        player.getFoodData().setFoodLevel(session.savedFood);
        player.getFoodData().setSaturation(session.savedSaturation);
        player.getFoodData().setExhaustion(session.savedExhaustion);
        player.experienceLevel = session.savedXpLevel;
        player.experienceProgress = session.savedXpProgress;
        player.totalExperience = session.savedTotalXp;
        player.setRemainingFireTicks(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.resetFallDistance();
        player.setDeltaMovement(Vec3.ZERO);
        player.inventoryMenu.broadcastChanges();
        player.containerMenu.broadcastChanges();
    }

    // ------------------------------------------------------------------ dynamic level construction

    private static ServerLevel createDreamLevel(MinecraftServer server, ResourceKey<Level> key, long seed) {
        Holder<DimensionType> type = server.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE)
                .getHolderOrThrow(DreamWorld.DREAM_TYPE_KEY);
        Holder<Biome> plains = server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        // An explicit EMPTY structure set list: Optional.empty() would mean "all registered structure
        // sets", which let every installed mod generate its structures all over the dream dimension.
        Optional<HolderSet<StructureSet>> noStructures = Optional.of(HolderSet.direct());
        FlatLevelGeneratorSettings settings = new FlatLevelGeneratorSettings(noStructures, plains, List.of())
                .withBiomeAndLayers(List.of(
                        new FlatLayerInfo(1, Blocks.BEDROCK),
                        new FlatLayerInfo(57, Blocks.AIR),
                        new FlatLayerInfo(2, Blocks.WHITE_WOOL)
                ), noStructures, plains);
        LevelStem stem = new LevelStem(type, new FlatLevelSource(settings));
        ServerLevel overworld = server.overworld();
        // Report the station itself as the level's shared spawn. Mods that gate their worldgen on
        // distance-to-spawn (e.g. RecurrentComplex's minSpawnDistance) then stay away from the arena.
        DerivedLevelData levelData = new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()) {
            @Override
            public BlockPos getSpawnPos() {
                return new BlockPos(0, 65, 11);
            }

            @Override
            public float getSpawnAngle() {
                return 180.0F;
            }
        };
        long biomeSeed = BiomeManager.obfuscateSeed(overworld.getSeed() ^ seed);
        ServerLevel level = new ServerLevel(
                server,
                Util.backgroundExecutor(),
                server.storageSource,
                levelData,
                key,
                stem,
                NoopProgressListener.INSTANCE,
                false,
                biomeSeed,
                ImmutableList.of(),
                true,
                overworld.getRandomSequences()
        );
        level.noSave = true;
        server.levels.put(key, level);
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
        level.setDayTime(6000L);
        return level;
    }

    private static int pickDifferent(RandomSource rng, int count, int previous) {
        if (count <= 1) {
            return 0;
        }
        int pick = rng.nextInt(count);
        if (pick == previous) {
            pick = (pick + 1 + rng.nextInt(count - 1)) % count;
        }
        return pick;
    }

    // ------------------------------------------------------------------ station blueprint guard

    private static void captureBlueprint(ServerLevel level) {
        blueprintStates = new BlockState[GUARD_SIZE_X * GUARD_SIZE_Y * GUARD_SIZE_Z];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int idx = 0;
        for (int y = 0; y < GUARD_SIZE_Y; y++) {
            for (int z = 0; z < GUARD_SIZE_Z; z++) {
                for (int x = 0; x < GUARD_SIZE_X; x++) {
                    pos.set(GUARD_MIN_X + x, GUARD_MIN_Y + y, GUARD_MIN_Z + z);
                    blueprintStates[idx++] = level.getBlockState(pos);
                }
            }
        }
    }

    /**
     * Some mods (e.g. legacy "phased" structure generators) place blocks through their own chunk
     * hooks even when the chunk generator has zero structure sets. The guard re-applies the station
     * blueprint a few times per second while the player is still on Platform 8 / in the tunnel.
     * Legitimately changing blocks (gates, lamps, signal, ending sign) are handled dynamically.
     */
    private static void tickIntegrityGuard(DreamSession session) {
        if (blueprintStates == null || session.stage == Stage.FINAL_CHASE || session.stage == Stage.ENDING) {
            return;
        }
        int t = session.stageTicks;
        if (t < 400) {
            if (t % 5 != 0) {
                return;
            }
        } else if (t % 40 != 0) {
            return;
        }
        guardStation(session);
    }

    private static void guardStation(DreamSession session) {
        BlockState[] blueprint = blueprintStates;
        if (blueprint == null) {
            return;
        }
        ServerLevel level = session.level;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int restored = 0;
        int idx = 0;
        for (int y = 0; y < GUARD_SIZE_Y; y++) {
            int wy = GUARD_MIN_Y + y;
            for (int z = 0; z < GUARD_SIZE_Z; z++) {
                int wz = GUARD_MIN_Z + z;
                for (int x = 0; x < GUARD_SIZE_X; x++, idx++) {
                    int wx = GUARD_MIN_X + x;
                    BlockState expected = blueprint[idx];
                    boolean quietCell = wz == -15 && wx >= -1 && wx <= 1 && wy >= 65 && wy <= 67;
                    boolean exitCell = wz == -48 && wx >= -1 && wx <= 1 && wy >= 65 && wy <= 67;
                    if (quietCell) {
                        expected = session.stage == Stage.EXPLORE ? expected : air;
                    } else if (exitCell) {
                        expected = (session.stage == Stage.FINAL_CHASE || session.stage == Stage.ENDING) ? air : expected;
                    } else if (isGuardedLamp(wx, wy, wz)) {
                        expected = Blocks.REDSTONE_LAMP.defaultBlockState().setValue(
                                net.minecraft.world.level.block.RedstoneLampBlock.LIT, session.lightTicks > 0);
                    } else if (isSignalOrEndingPos(wx, wy, wz)) {
                        continue;
                    }
                    pos.set(wx, wy, wz);
                    BlockState current = level.getBlockState(pos);
                    if (current != expected) {
                        level.setBlock(pos, expected, 3);
                        restored++;
                    }
                }
            }
        }
        if (restored > 0) {
            guardRestoredSinceLog += restored;
            long now = level.getGameTime();
            if (now - guardLastLogTick > 100L) {
                DreamWorld.LOGGER.info("Dream integrity guard restored {} foreign block(s) in the station area", guardRestoredSinceLog);
                guardRestoredSinceLog = 0;
                guardLastLogTick = now;
            }
        }
    }

    private static boolean isGuardedLamp(int x, int y, int z) {
        for (BlockPos lamp : StationLayout.LAMPS) {
            if (lamp.getX() == x && lamp.getY() == y && lamp.getZ() == z) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSignalOrEndingPos(int x, int y, int z) {
        if (z == -13 && (x == 4 || x == -4) && y >= 66 && y <= 68) {
            return true;
        }
        return x == 0 && y == 66 && z == -78; // sign placed when the ending starts
    }

    // ------------------------------------------------------------------ operator self test

    /**
     * Admin diagnostic (/dreamworld selftest): creates a throwaway dream level using the real
     * factory, builds Platform 8 in both layers, checks blocks/signs/entities/mirrors/doors,
     * then destroys the level and verifies its registration and dimension directory are gone.
     * Never touches a running dream.
     */
    public static String runSelfTest(MinecraftServer server) {
        if (activeSession != null) {
            return "FAIL: 有玩家正在梦中，无法运行自检。";
        }
        StringBuilder report = new StringBuilder();
        boolean ok = true;
        long seed = 0x5E1F7E57L ^ System.nanoTime();
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION,
                DreamWorld.id("selftest_" + Integer.toHexString(dimensionCounter++)));
        ServerLevel level = null;
        try {
            RandomSource rng = RandomSource.create(seed);
            BlockPos clueA = StationLayout.CLUE_A_CANDIDATES[rng.nextInt(StationLayout.CLUE_A_CANDIDATES.length)];
            BlockPos clueB = StationLayout.CLUE_B_CANDIDATES[rng.nextInt(StationLayout.CLUE_B_CANDIDATES.length)];
            BlockPos clueC = StationLayout.CLUE_C_CANDIDATES[rng.nextInt(StationLayout.CLUE_C_CANDIDATES.length)];
            level = createDreamLevel(server, key, seed);
            DreamSession fake = new DreamSession(UUID.randomUUID(), "selftest", level, key, seed, level.getGameTime(),
                    Level.OVERWORLD, new BlockPos(0, 65, 0), 0.0F, 0.0F, GameType.SURVIVAL, -1, 0,
                    20.0F, 20, 5.0F, 0.0F, 0, 0.0F, 0, clueA, clueB, clueC);
            DreamPuzzles.generate(fake, RandomSource.create(seed ^ 0xABCDL));
            StationBuilder.build(level, fake, Layer.SURFACE);
            spawnCloudWatchers(level);

            ok &= check(report, "level registered while active", server.getLevel(key) == level);
            ok &= check(report, "level is not in LEVEL_STEM registry", !server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).containsKey(ResourceKey.create(Registries.LEVEL_STEM, key.location())));
            ok &= check(report, "dream generator has zero structure sets", level.getChunkSource().getGeneratorState().possibleStructureSets().isEmpty());
            ok &= check(report, "dream shared spawn is Platform 8", level.getSharedSpawnPos().equals(new BlockPos(0, 65, 11)));
            ok &= check(report, "spawn floor exists", !level.getBlockState(new BlockPos(0, 64, 11)).isAir());
            ok &= check(report, "spawn air is clear", level.getBlockState(new BlockPos(0, 65, 11)).isAir() && level.getBlockState(new BlockPos(0, 66, 11)).isAir());
            ok &= check(report, "quiet gate closed", level.getBlockState(new BlockPos(0, 65, -15)).is(Blocks.CRYING_OBSIDIAN));
            StationBuilder.openQuietGate(level);
            ok &= check(report, "quiet gate opens", level.getBlockState(new BlockPos(0, 65, -15)).isAir());
            ok &= check(report, "quiet doorway threshold floor exists", level.getBlockState(new BlockPos(0, 64, -15)).isSolidRender(level, new BlockPos(0, 64, -15)));
            ok &= check(report, "exit gate closed", level.getBlockState(new BlockPos(0, 65, -48)).is(Blocks.IRON_BLOCK));
            ok &= check(report, "exit doorway threshold floor exists", level.getBlockState(new BlockPos(0, 64, -48)).isSolidRender(level, new BlockPos(0, 64, -48)));
            StationBuilder.openExitGate(level);
            ok &= check(report, "exit gate opens with floor underneath", level.getBlockState(new BlockPos(0, 65, -48)).isAir()
                    && level.getBlockState(new BlockPos(0, 64, -48)).isSolidRender(level, new BlockPos(0, 64, -48)));
            ok &= check(report, "corridor and chamber thresholds are solid", level.getBlockState(new BlockPos(0, 64, -71)).isSolidRender(level, new BlockPos(0, 64, -71)));
            ok &= check(report, "clue A block", level.getBlockState(clueA).is(com.dreamworld.registry.ModBlocks.MEDICAL_RECORD.get()));
            ok &= check(report, "clue B block", level.getBlockState(clueB).is(com.dreamworld.registry.ModBlocks.CLAW_MARKS.get()));
            ok &= check(report, "clue C block", level.getBlockState(clueC).is(com.dreamworld.registry.ModBlocks.RECORDER.get()));
            ok &= check(report, "keypad block", level.getBlockState(StationLayout.KEYPAD_POS).is(com.dreamworld.registry.ModBlocks.KEYPAD.get()));
            ok &= check(report, "second keypad on west post", level.getBlockState(new BlockPos(-2, 66, -48)).is(com.dreamworld.registry.ModBlocks.KEYPAD.get()));
            ok &= check(report, "light switch block", level.getBlockState(StationLayout.LIGHT_SWITCH_POS).is(com.dreamworld.registry.ModBlocks.LIGHT_SWITCH.get()));
            ok &= check(report, "rusted mirror A on the gate wall", level.getBlockState(StationLayout.MIRROR_A_POS).is(com.dreamworld.registry.ModBlocks.MIRROR.get()));
            ok &= check(report, "rusted mirror B in the tunnel", level.getBlockState(StationLayout.MIRROR_B_POS).is(com.dreamworld.registry.ModBlocks.MIRROR.get()));

            // surface layout: waiting room open, control room caged, no maintenance room
            ok &= check(report, "surface waiting-room doorway open", level.getBlockState(new BlockPos(-13, 65, 2)).isAir());
            ok &= check(report, "surface control-room doorway caged", level.getBlockState(new BlockPos(3, 65, -24)).is(Blocks.IRON_BARS));
            ok &= check(report, "surface has no maintenance doorway", !level.getBlockState(new BlockPos(-3, 65, -34)).isAir());
            ok &= check(report, "surface platform uses quartz floor", level.getBlockState(new BlockPos(10, 64, 11)).is(Blocks.SMOOTH_QUARTZ));

            StationBuilder.setSignalLamps(level, 0);
            ok &= check(report, "green signal lamp", com.dreamworld.block.SignalLampBlock.SIGNAL != null
                    && level.getBlockState(new BlockPos(4, 66, -13)).getValue(com.dreamworld.block.SignalLampBlock.SIGNAL) == 3);
            StationBuilder.setSignalLamps(level, 2);
            ok &= check(report, "red signal lamp", level.getBlockState(new BlockPos(4, 68, -13)).getValue(com.dreamworld.block.SignalLampBlock.SIGNAL) == 1);

            StationBuilder.setLamps(level, true);
            ok &= check(report, "control room lamp on", level.getBlockState(StationLayout.LAMPS[0]).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT));
            StationBuilder.setLamps(level, false);

            // otherworld layout
            fake.stage = Stage.TUNNEL;
            fake.lightTicks = 50;
            StationBuilder.build(level, fake, Layer.OTHERWORLD);
            ok &= check(report, "otherworld platform floor changes palette", level.getBlockState(new BlockPos(10, 64, 11)).is(Blocks.POLISHED_BLACKSTONE_BRICKS));
            ok &= check(report, "otherworld waiting-room doorway caged", level.getBlockState(new BlockPos(-13, 65, 2)).is(Blocks.IRON_BARS));
            ok &= check(report, "otherworld control-room doorway open", level.getBlockState(new BlockPos(3, 65, -24)).isAir());
            ok &= check(report, "otherworld maintenance doorway open", level.getBlockState(new BlockPos(-3, 65, -34)).isAir());
            ok &= check(report, "otherworld maintenance floor solid", level.getBlockState(new BlockPos(-8, 64, -34)).isSolidRender(level, new BlockPos(-8, 64, -34)));
            ok &= check(report, "otherworld fuse box present", level.getBlockState(StationLayout.FUSE_BOX_POS).is(com.dreamworld.registry.ModBlocks.FUSE_BOX.get()));
            ok &= check(report, "otherworld quiet gate open for TUNNEL stage", level.getBlockState(new BlockPos(0, 65, -15)).isAir());
            ok &= check(report, "otherworld exit gate closed before FINAL_CHASE", level.getBlockState(new BlockPos(0, 65, -48)).is(Blocks.IRON_BLOCK));
            ok &= check(report, "otherworld breaker lamps restored lit", level.getBlockState(StationLayout.LAMPS[0]).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT));
            ok &= check(report, "otherworld mirrors still present", level.getBlockState(StationLayout.MIRROR_A_POS).is(com.dreamworld.registry.ModBlocks.MIRROR.get())
                    && level.getBlockState(StationLayout.MIRROR_B_POS).is(com.dreamworld.registry.ModBlocks.MIRROR.get()));
            ok &= check(report, "white ending chamber stays white", level.getBlockState(new BlockPos(0, 64, -75)).is(Blocks.SMOOTH_QUARTZ));
            fake.stage = Stage.EXPLORE;
            fake.lightTicks = 0;
            StationBuilder.build(level, fake, Layer.SURFACE);
            ok &= check(report, "rebuilding surface restores quartz floor", level.getBlockState(new BlockPos(10, 64, 11)).is(Blocks.SMOOTH_QUARTZ));
            ok &= check(report, "surface rebuild closes the quiet gate again", level.getBlockState(new BlockPos(0, 65, -15)).is(Blocks.CRYING_OBSIDIAN));
            ok &= check(report, "surface rebuild erases the maintenance room", level.getBlockState(new BlockPos(-8, 64, -34)).isAir());

            StationBuilder.placeEndingSign(level);
            boolean signOk = false;
            if (level.getBlockEntity(new BlockPos(0, 66, -78)) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
                net.minecraft.world.level.block.entity.SignText text = sign.getFrontText();
                signOk = text.getMessage(0, false).getString().equals("wake up,")
                        && text.getMessage(1, false).getString().equals("neo,")
                        && text.getMessage(2, false).getString().equals("we still")
                        && text.getMessage(3, false).getString().equals("find u");
            }
            ok &= check(report, "ending sign text", signOk);

            List<SmilerEntity> smilers = level.getEntitiesOfClass(SmilerEntity.class, ARENA_BOX);
            long cloud = smilers.stream().filter(SmilerEntity::isCloudWatcher).count();
            ok &= check(report, "four cloud watchers spawned (" + smilers.size() + " total)", cloud == 4);

            Path dir = server.storageSource.getDimensionPath(key);
            destroyLevel(server, key, level);
            level = null;
            ok &= check(report, "level unregistered after destroy", server.getLevel(key) == null && !server.levels.containsKey(key));
            ok &= check(report, "dimension directory deleted", !Files.exists(dir));
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.error("Dream self test crashed", throwable);
            report.append("EXCEPTION: ").append(throwable).append("; ");
            ok = false;
        } finally {
            if (level != null) {
                try {
                    destroyLevel(server, key, level);
                } catch (Throwable ignored) {
                }
            }
        }
        return (ok ? "PASS: " : "FAIL: ") + report;
    }

    private static boolean check(StringBuilder report, String name, boolean condition) {
        report.append(condition ? "[ok] " : "[FAIL] ").append(name).append("; ");
        return condition;
    }

    // ------------------------------------------------------------------ full-flow integration test

    /**
     * Admin diagnostic (/dreamworld flowtest): drives a real ServerPlayer (with an in-memory
     * connection, no client needed) through the whole loop using the real DreamManager code:
     * eat -> bed trigger -> enter in the surface layer -> solve the three chat riddles ->
     * quiet gate -> scripted shift to the otherworld -> fuse item puzzle -> breaker + recorder ->
     * mirror shift back to the surface -> keypad (forces the otherworld) -> final chase -> ending
     * -> wake with proof -> failed dream on lethal damage -> wake without proof.
     */
    public static String runFlowTest(MinecraftServer server) {
        if (activeSession != null) {
            return "FAIL: 有玩家正在梦中，无法运行流程测试。";
        }
        List<String> report = new ArrayList<>();
        boolean ok = true;
        ServerPlayer player = null;
        ServerLevel overworld = server.overworld();
        // A small sky platform high above spawn acts as the "bed" position. No bed block is placed
        // here on purpose: this test must not enqueue villager POI work for the ephemeral-level test.
        // findWakePosition falls back to "above the recorded position" when the block is not a bed.
        BlockPos bedHead = new BlockPos(8, 200, 8);
        try {
            overworld.getChunkAt(bedHead);
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    overworld.setBlockAndUpdate(new BlockPos(bedHead.getX() + dx, 199, bedHead.getZ() + dz), Blocks.STONE.defaultBlockState());
                    for (int y = 200; y <= 203; y++) {
                        overworld.setBlockAndUpdate(new BlockPos(bedHead.getX() + dx, y, bedHead.getZ() + dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }

            // ---- fake-but-real ServerPlayer with an in-memory netty connection
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                    new com.mojang.authlib.GameProfile(UUID.randomUUID(), "dreamtester"), false);
            ServerPlayer testPlayer = new ServerPlayer(server, overworld, cookie.gameProfile(), cookie.clientInformation());
            Connection connection = new Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            new io.netty.channel.embedded.EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, testPlayer, cookie);
            player = testPlayer;

            // ---- waking-world state to protect
            Inventory inv = player.getInventory();
            inv.clearContent();
            inv.setItem(0, new ItemStack(ModItems.DREAM_SNACK.get()));
            inv.setItem(1, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
            inv.setItem(5, new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE));
            inv.armor.set(3, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
            inv.offhand.set(0, new ItemStack(net.minecraft.world.item.Items.SHIELD));
            inv.selected = 5;
            player.setHealth(13.0F);
            player.getFoodData().setFoodLevel(12);
            player.getFoodData().setSaturation(2.5F);
            player.getFoodData().setExhaustion(0.4F);
            player.experienceLevel = 7;
            player.experienceProgress = 0.25F;
            player.totalExperience = 123;
            player.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, 400, 0));

            // ---- 1st dream: success (bed click with Dream Ready; right-click interception path)
            ok &= flowCheck(report, "bed click without Dream Ready is not claimed", !tryStartDreamFromBed(player, bedHead));
            onDreamSnackEaten(player);
            ok &= flowCheck(report, "pastry grants Dream Ready", player.getEffect(ModEffects.DREAM_READY) != null);
            ok &= flowCheck(report, "pastry stack intact before entering", inv.getItem(0).getCount() == 1);
            ok &= flowCheck(report, "bed click with Dream Ready is claimed", tryStartDreamFromBed(player, bedHead));
            tick(server); // processes the queued bed click and creates the dream
            DreamSession session = activeSession;
            ok &= flowCheck(report, "entered dream session", session != null);
            if (session == null) {
                throw new IllegalStateException("enterDream did not create a session");
            }
            ResourceKey<Level> dreamKey = session.levelKey;
            ServerLevel dreamLevel = session.level;

            ok &= flowCheck(report, "player in dream level at spawn",
                    player.level() == dreamLevel && player.position().distanceTo(new Vec3(0.5, 65.0, 11.5)) < 1.0);
            ok &= flowCheck(report, "adventure mode inside dream", player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE);
            ok &= flowCheck(report, "inventory cleared inside dream", inventoryEmpty(player));
            ok &= flowCheck(report, "vitals reset inside dream", player.getHealth() == 20.0F && player.getFoodData().getFoodLevel() == 20);
            ok &= flowCheck(report, "effects cleared inside dream (no Dream Ready)", player.getActiveEffects().isEmpty());
            ok &= flowCheck(report, "dream level registered while active", server.getLevel(dreamKey) == dreamLevel);
            ok &= flowCheck(report, "dream not added to LEVEL_STEM registry",
                    !server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).containsKey(ResourceKey.create(Registries.LEVEL_STEM, dreamKey.location())));
            ok &= flowCheck(report, "station built with 4 cloud watchers",
                    dreamLevel.getEntitiesOfClass(SmilerEntity.class, ARENA_BOX).size() == 4);
            ok &= flowCheck(report, "dream generator has zero structure sets",
                    dreamLevel.getChunkSource().getGeneratorState().possibleStructureSets().isEmpty());
            ok &= flowCheck(report, "dream shared spawn is Platform 8", dreamLevel.getSharedSpawnPos().equals(new BlockPos(0, 65, 11)));
            ok &= flowCheck(report, "dream starts in the surface layer", session.layer == Layer.SURFACE);
            ok &= flowCheck(report, "surface layout: control room caged, waiting room open, no maintenance room",
                    dreamLevel.getBlockState(new BlockPos(3, 65, -24)).is(Blocks.IRON_BARS)
                            && dreamLevel.getBlockState(new BlockPos(-13, 65, 2)).isAir()
                            && !dreamLevel.getBlockState(new BlockPos(-3, 65, -34)).isAir());
            ok &= flowCheck(report, "riddle answers are digits matching the exit code",
                    session.code[0] >= 0 && session.code[0] <= 9 && session.code[1] >= 0 && session.code[1] <= 9 && session.code[2] >= 0 && session.code[2] <= 9
                            && session.code[0] == (session.medTempWhole + session.medDay) % 10
                            && session.code[1] == (session.clawGroups * session.clawPerGroup + session.clawLoose) % 10);
            BlockPos foreignPos = new BlockPos(5, 66, 11);
            dreamLevel.setBlock(foreignPos, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            for (int i = 0; i < 5; i++) {
                tick(server);
            }
            ok &= flowCheck(report, "integrity guard removes foreign blocks from the station", dreamLevel.getBlockState(foreignPos).isAir());

            // ---- puzzle: each clue opens a chat riddle instead of handing out the digit
            ok &= flowCheck(report, "clicking the closed quiet gate explains itself",
                    onDreamGateClicked(player, StationLayout.QUIET_GATE_CENTER) && session.stage == Stage.EXPLORE);
            onMedicalRecordUsed(player);
            ok &= flowCheck(report, "medical record opens a riddle prompt instead of giving the digit",
                    session.puzzlePromptSlot == 0 && session.fragments[0] == -1);
            String wrongDigit = String.valueOf((session.code[0] + 1) % 10);
            ok &= flowCheck(report, "wrong riddle answer is intercepted and keeps the prompt",
                    handleChat(player, wrongDigit) && session.fragments[0] == -1 && session.puzzlePromptSlot == 0);
            ok &= flowCheck(report, "hint keeps the prompt and re-sends the riddle",
                    handleChat(player, "hint") && session.puzzlePromptSlot == 0);
            ok &= flowCheck(report, "correct medical answer unlocks fragment 0",
                    handleChat(player, String.valueOf(session.code[0])) && session.fragments[0] == session.code[0] && session.puzzlePromptSlot == -1);
            onClawMarksUsed(player);
            ok &= flowCheck(report, "claw marks open a riddle prompt",
                    session.puzzlePromptSlot == 1 && session.fragments[1] == -1);
            char fullWidthAnswer = (char) ('０' + session.code[1]);
            ok &= flowCheck(report, "correct claw answer (full-width digit) unlocks fragment 1",
                    handleChat(player, String.valueOf(fullWidthAnswer)) && session.fragments[1] == session.code[1]);
            onRecorderUsed(player);
            ok &= flowCheck(report, "recorder refuses in the dark", session.fragments[2] == -1 && session.puzzlePromptSlot == -1);

            // ---- quiet gate opens -> scripted shift into the otherworld
            openQuietGate(session, player);
            ok &= flowCheck(report, "quiet gate opens stage TUNNEL and spawns the stalker",
                    session.stage == Stage.TUNNEL && dreamLevel.getEntitiesOfClass(SmilerEntity.class, ARENA_BOX).size() == 5);
            ok &= flowCheck(report, "quiet gate on the surface starts a shift to the otherworld",
                    session.layer == Layer.SURFACE && session.shiftTicks > 0 && session.shiftTarget == Layer.OTHERWORLD);
            for (int i = 0; i < SHIFT_TOTAL + 4 && activeSession == session; i++) {
                tick(server);
            }
            ok &= flowCheck(report, "shift completes into the otherworld", session.layer == Layer.OTHERWORLD && session.shiftTicks == 0);
            ok &= flowCheck(report, "otherworld palette: platform floor and waiting doorway change",
                    dreamLevel.getBlockState(new BlockPos(10, 64, 11)).is(Blocks.POLISHED_BLACKSTONE_BRICKS)
                            && dreamLevel.getBlockState(new BlockPos(-13, 65, 2)).is(Blocks.IRON_BARS));
            ok &= flowCheck(report, "otherworld opens the control room and the maintenance room",
                    dreamLevel.getBlockState(new BlockPos(3, 65, -24)).isAir()
                            && dreamLevel.getBlockState(new BlockPos(-3, 65, -34)).isAir()
                            && dreamLevel.getBlockState(new BlockPos(-8, 64, -34)).isSolidRender(dreamLevel, new BlockPos(-8, 64, -34)));
            ok &= flowCheck(report, "exit gate click refuses while the recorder is missing",
                    onDreamGateClicked(player, StationLayout.EXIT_GATE_CENTER) && !session.promptActive && session.puzzlePromptSlot < 0 && session.stage == Stage.TUNNEL);

            // ---- fuse item puzzle: the breaker is dead until the maintenance-room fuse is installed
            onLightSwitchUsed(player);
            ok &= flowCheck(report, "breaker refuses without a fuse", !session.fuseInstalled && session.lightTicks == 0);
            onFuseBoxUsed(player);
            ok &= flowCheck(report, "fuse box hands out exactly one rusty fuse", countFuse(player) == 1);
            onFuseBoxUsed(player);
            ok &= flowCheck(report, "fuse box does not duplicate the fuse", countFuse(player) == 1);
            onLightSwitchUsed(player);
            ok &= flowCheck(report, "fuse installs into the breaker without lighting yet",
                    session.fuseInstalled && session.lightTicks == 0 && countFuse(player) == 0);
            onLightSwitchUsed(player);
            ok &= flowCheck(report, "breaker lights lamps after installation", session.lightTicks > 0
                    && dreamLevel.getBlockState(StationLayout.LAMPS[0]).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT));
            List<SmilerEntity> smilers = dreamLevel.getEntitiesOfClass(SmilerEntity.class, ARENA_BOX);
            SmilerEntity stalkerNow = smilers.stream().filter(s -> !s.isCloudWatcher()).findFirst().orElse(null);
            ok &= flowCheck(report, "one stalker spawned and alerted by the breaker", stalkerNow != null && stalkerNow.alertTicks > 0);
            onRecorderUsed(player);
            ok &= flowCheck(report, "recorder opens the third riddle while lit",
                    session.puzzlePromptSlot == 2 && session.fragments[2] == -1);
            ok &= flowCheck(report, "correct recorder answer unlocks fragment 2",
                    handleChat(player, String.valueOf(session.code[2])) && session.fragments[2] == session.code[2] && session.hasAllFragments());

            // ---- mirrors shift back and forth
            onMirrorUsed(player);
            ok &= flowCheck(report, "mirror cooldown blocks an immediate re-shift right after a shift",
                    session.shiftTicks == 0 && session.layer == Layer.OTHERWORLD);
            session.shiftCooldown = 0; // let the test skip the 8 s mirror cooldown
            onMirrorUsed(player);
            ok &= flowCheck(report, "mirror starts a shift back to the surface",
                    session.shiftTicks > 0 && session.shiftTarget == Layer.SURFACE);
            for (int i = 0; i < SHIFT_TOTAL + 4 && activeSession == session; i++) {
                tick(server);
            }
            ok &= flowCheck(report, "mirror shift returns to the surface layer", session.layer == Layer.SURFACE && session.shiftTicks == 0);
            ok &= flowCheck(report, "surface layout restored after shift",
                    dreamLevel.getBlockState(new BlockPos(10, 64, 11)).is(Blocks.SMOOTH_QUARTZ)
                            && dreamLevel.getBlockState(new BlockPos(3, 65, -24)).is(Blocks.IRON_BARS)
                            && dreamLevel.getBlockState(new BlockPos(-13, 65, 2)).isAir());
            ok &= flowCheck(report, "surface hides the maintenance room again",
                    dreamLevel.getBlockState(new BlockPos(-8, 64, -34)).isAir()
                            && dreamLevel.getBlockState(new BlockPos(-3, 65, -34)).is(Blocks.DEEPSLATE_BRICKS));
            onMirrorUsed(player);
            ok &= flowCheck(report, "mirror cooldown blocks immediate re-shift", session.shiftTicks == 0 && session.layer == Layer.SURFACE);

            // ---- keypad in the surface world: wrong code, then right code forces the otherworld
            String wrong = session.codeString().equals("000") ? "111" : "000";
            ok &= flowCheck(report, "clicking exit gate opens the chat prompt",
                    onDreamGateClicked(player, StationLayout.EXIT_GATE_CENTER) && session.promptActive);
            boolean cancelledWrong = handleChat(player, wrong);
            ok &= flowCheck(report, "wrong code intercepted", cancelledWrong);
            ok &= flowCheck(report, "wrong code keeps stage TUNNEL (" + session.stage + ")", session.stage == Stage.TUNNEL);
            ok &= flowCheck(report, "wrong code closes prompt (" + session.promptActive + ", wrong=" + wrong + ", code=" + session.codeString() + ")", !session.promptActive);
            onKeypadUsed(player);
            StringBuilder fullWidthCode = new StringBuilder();
            for (char digit : session.codeString().toCharArray()) {
                fullWidthCode.append((char) ('０' + (digit - '0')));
            }
            boolean cancelledRight = handleChat(player, fullWidthCode.toString());
            ok &= flowCheck(report, "correct code (full-width digits) starts final chase", cancelledRight && session.stage == Stage.FINAL_CHASE);
            ok &= flowCheck(report, "final chase is forced into the otherworld",
                    session.layer == Layer.OTHERWORLD && dreamLevel.getBlockState(new BlockPos(10, 64, 11)).is(Blocks.POLISHED_BLACKSTONE_BRICKS));
            ok &= flowCheck(report, "exit gate opened and stalker chases",
                    dreamLevel.getBlockState(new BlockPos(0, 65, -48)).isAir() && stalkerNow != null && stalkerNow.alertTicks > 0);

            // final chase: run into the white chamber and tick the ending manually on the server thread
            ok &= flowCheck(report, "reached ending trigger",
                    player.teleportTo(dreamLevel, 0.5, 65.0, -72.7, Set.of(), 180.0F, 0.0F));
            int guard = 0;
            while (activeSession != null && guard < 140) {
                tick(server);
                guard++;
            }
            ok &= flowCheck(report, "ending completed and session closed (" + guard + " ticks)", activeSession == null);
            ok &= flowCheck(report, "returned to overworld beside the recorded wake point",
                    player.level() == overworld && player.position().distanceTo(Vec3.atCenterOf(bedHead)) < 3.0);
            ok &= flowCheck(report, "dream level unregistered after wake", server.getLevel(dreamKey) == null && !server.levels.containsKey(dreamKey));
            ok &= flowCheck(report, "dream dimension folder deleted", !Files.exists(server.storageSource.getDimensionPath(dreamKey)));
            ok &= flowCheck(report, "origin game mode restored", player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL);
            ok &= flowCheck(report, "origin health/food restored", Math.abs(player.getHealth() - 13.0F) < 0.01F
                    && player.getFoodData().getFoodLevel() == 12 && Math.abs(player.getFoodData().getSaturationLevel() - 2.5F) < 0.01F);
            ok &= flowCheck(report, "origin effects restored without Dream Ready",
                    player.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED) != null
                            && player.getEffect(ModEffects.DREAM_READY) == null);
            ok &= flowCheck(report, "origin xp restored",
                    player.experienceLevel == 7 && Math.abs(player.experienceProgress - 0.25F) < 0.001F && player.totalExperience == 123);
            ok &= flowCheck(report, "pastry replaced by Sacred Proof in the same slot",
                    inv.getItem(0).is(ModItems.SACRED_PROOF.get()) && inv.getItem(1).is(net.minecraft.world.item.Items.DIAMOND)
                            && inv.getItem(1).getCount() == 5 && inv.getItem(5).is(net.minecraft.world.item.Items.IRON_PICKAXE));
            ok &= flowCheck(report, "armor, offhand and selected slot restored",
                    inv.armor.get(3).is(net.minecraft.world.item.Items.IRON_HELMET)
                            && inv.offhand.get(0).is(net.minecraft.world.item.Items.SHIELD) && inv.selected == 5);
            ok &= flowCheck(report, "fuse item did not leak out of the dream", countFuse(player) == 0);

            // ---- 2nd dream: lethal hit fails the run, consumes the pastry, gives no proof
            inv.setItem(0, new ItemStack(ModItems.DREAM_SNACK.get()));
            onDreamSnackEaten(player);
            ok &= flowCheck(report, "second bed click is claimed", tryStartDreamFromBed(player, bedHead));
            tick(server);
            DreamSession second = activeSession;
            ok &= flowCheck(report, "second dream session created with new key", second != null && !second.levelKey.equals(dreamKey));
            if (second != null) {
                ResourceKey<Level> secondKey = second.levelKey;
                boolean cancelled = onLethalDamage(player, 999.0F);
                ok &= flowCheck(report, "lethal damage cancels death and wakes player", cancelled && activeSession == null && player.level() == overworld);
                ok &= flowCheck(report, "second dream level removed and deleted",
                        server.getLevel(secondKey) == null && !server.levels.containsKey(secondKey)
                                && !Files.exists(server.storageSource.getDimensionPath(secondKey)));
                ok &= flowCheck(report, "failed run consumed pastry without proof",
                        inv.getItem(0).isEmpty() && inv.getItem(1).is(net.minecraft.world.item.Items.DIAMOND)
                                && player.getEffect(ModEffects.DREAM_READY) == null);
                ok &= flowCheck(report, "failed run restored stats and did not leave dream HUD",
                        Math.abs(player.getHealth() - 13.0F) < 0.01F && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL);
            }
        } catch (Throwable throwable) {
            DreamWorld.LOGGER.error("Dream flow test crashed", throwable);
            report.add("EXCEPTION: " + throwable);
            ok = false;
        } finally {
            if (activeSession != null) {
                try {
                    if (player != null) {
                        finishSession(player, activeSession, false);
                    } else {
                        cleanupSessionWithoutPlayer(server, activeSession);
                    }
                } catch (Throwable ignored) {
                }
            }
            if (player != null && server.getPlayerList().getPlayer(player.getUUID()) != null) {
                try {
                    server.getPlayerList().remove(player);
                } catch (Throwable ignored) {
                }
            }
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int y = 200; y <= 203; y++) {
                        overworld.setBlockAndUpdate(new BlockPos(bedHead.getX() + dx, y, bedHead.getZ() + dz), Blocks.AIR.defaultBlockState());
                    }
                    overworld.setBlockAndUpdate(new BlockPos(bedHead.getX() + dx, 199, bedHead.getZ() + dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
        return (ok ? "PASS: " : "FAIL: ") + String.join("; ", report);
    }

    private static int countFuse(ServerPlayer player) {
        int count = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(ModItems.FUSE.get())) {
                count += inv.getItem(i).getCount();
            }
        }
        return count;
    }


    private static boolean flowCheck(List<String> report, String name, boolean condition) {
        report.add((condition ? "[ok] " : "[FAIL] ") + name);
        return condition;
    }

    private static boolean inventoryEmpty(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (!inv.getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ small UI helpers

    private static void sendHud(ServerPlayer player, DreamSession session) {
        boolean hudVisible = session.stage != Stage.ENDING;
        String objective = objectiveText(session);
        int signal = (session.stage == Stage.EXPLORE || session.stage == Stage.TUNNEL) ? session.signalState : -1;
        float shiftFlash = 0.0F;
        int shiftTarget = -1;
        if (session.shiftTicks > 0 && session.shiftTarget != null) {
            int elapsed = SHIFT_TOTAL - session.shiftTicks;
            shiftFlash = Mth.sin((float) Math.PI * Mth.clamp((float) elapsed / (float) SHIFT_TOTAL, 0.0F, 1.0F));
            shiftTarget = session.shiftTarget.ordinal();
        }
        String title = session.layer == Layer.OTHERWORLD ? "里世界 · 八番站台" : "表世界 · 八番站台";
        S2CDreamHudPayload payload = new S2CDreamHudPayload(
                true,
                hudVisible,
                title,
                objective,
                session.fragments[0],
                session.fragments[1],
                session.fragments[2],
                session.promptActive,
                signal,
                Mth.clamp(session.sanity / 100.0F, 0.0F, 1.0F),
                session.layer.ordinal(),
                session.puzzlePromptSlot,
                shiftFlash,
                shiftTarget);
        sendPayload(player, payload);
    }

    /**
     * Sends a custom payload, tolerating connections without a negotiated mod channel
     * (for example server-side test players with an in-memory connection).
     */
    private static void sendPayload(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        try {
            PacketDistributor.sendToPlayer(player, payload);
        } catch (UnsupportedOperationException exception) {
            DreamWorld.LOGGER.debug("Skipped dream payload {} for {} (channel not negotiated)",
                    payload.type().id(), player.getGameProfile().getName());
        }
    }

    private static String objectiveText(DreamSession session) {
        return switch (session.stage) {
            case EXPLORE -> {
                int found = 0;
                for (int value : session.fragments) {
                    if (value >= 0) found++;
                }
                if (found < 3) {
                    yield "解开记忆碎片的谜题（" + found + "/3）：病历在候车室，抓痕在站台尽头的墙。镜子可以切换表里世界。";
                }
                yield "打开站台尽头的安静门：潜行站在门前，保持静止 4 秒。";
            }
            case TUNNEL -> {
                boolean missingA = session.fragments[0] < 0;
                boolean missingB = session.fragments[1] < 0;
                boolean missingC = session.fragments[2] < 0;
                if (missingA && missingB) {
                    yield "还缺站台上的线索：用镜子回表世界，解候车室的「病历」和尽头墙面的「抓痕」。";
                }
                if (missingA) {
                    yield "还缺「病历」：用镜子回表世界的候车室解开谜题。";
                }
                if (missingB) {
                    yield "还缺「抓痕」：用镜子回表世界的站台尽头墙面解开谜题。";
                }
                if (missingC) {
                    if (!session.fuseInstalled) {
                        yield "去隧道西侧的维护间（里世界破墙）拿保险丝，装进控制室的照明闸；拉闸后趁灯亮看录音机。";
                    }
                    yield "进入右侧控制室：拉下照明闸，趁灯亮解开角落录音机的谜题。";
                }
                yield "右键隧道尽头的铁门或密码器，在聊天栏输入三位密码（按 T 打开聊天）。";
            }
            case FINAL_CHASE -> "不要回头。跑进白光里。";
            case ENDING -> "";
        };
    }

    private static void sendTitle(ServerPlayer player, String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
    }

    private static void msg(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    private static void actionBar(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    @Nullable
    private static DreamSession requireSession(ServerPlayer player) {
        DreamSession session = sessionForPlayer(player);
        if (session == null) {
            actionBar(player, "§7这件装置只在梦中回应你。");
            return null;
        }
        return session;
    }

    private enum NoopProgressListener implements ChunkProgressListener {
        INSTANCE;

        @Override
        public void updateSpawnPos(ChunkPos spawnPos) {
        }

        @Override
        public void onStatusChange(ChunkPos chunkPos, @Nullable ChunkStatus chunkStatus) {
        }

        @Override
        public void start() {
        }

        @Override
        public void stop() {
        }
    }
}

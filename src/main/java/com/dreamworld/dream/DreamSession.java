package com.dreamworld.dream;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * All state belonging to one active dream. It lives only in memory and dies with the dimension.
 */
public class DreamSession {
    public final UUID playerId;
    public final String playerName;
    public final ServerLevel level;
    public final ResourceKey<Level> levelKey;
    public final long seed;
    public final long startTick;

    // --- snapshot of the waking world, restored on wake ---
    public final ResourceKey<Level> originDim;
    public final BlockPos bedPos;
    public final float originYaw;
    public final float originPitch;
    public final GameType originGameType;
    /** Inventory snapshot taken AFTER the pastry was consumed; this is what a failed dream restores. */
    public final List<ItemStack> savedInventory = new ArrayList<>();
    /** Slot the consumed pastry came from; on a successful clear the Sacred Proof is placed here. */
    public final int entrySlot;
    public final int savedSelectedSlot;
    public final float savedHealth;
    public final int savedFood;
    public final float savedSaturation;
    public final float savedExhaustion;
    public final int savedXpLevel;
    public final float savedXpProgress;
    public final int savedTotalXp;
    public final List<MobEffectInstance> savedEffects = new ArrayList<>();

    // --- randomized puzzle ---
    /** Three digits: slot 0 = medical record, slot 1 = claw marks, slot 2 = tape recorder. */
    public final int[] code = new int[3];
    /** -1 means not found yet; otherwise holds the solved answer digit. */
    public final int[] fragments = {-1, -1, -1};
    public final BlockPos clueA;
    public final BlockPos clueB;
    public final BlockPos clueC;

    // --- riddle parameters (the answers live in code[]) ---
    public int medDay;
    public int medTempWhole;
    public int medTempFrac;
    public int medPulse;
    public int clawGroups;
    public int clawPerGroup;
    public int clawLoose;
    public final int[] tapeNumbers = new int[5];

    // --- surface / otherworld ---
    public Layer layer = Layer.SURFACE;
    /** Non-null while a world shift is playing; the flip happens halfway through shiftTicks. */
    @Nullable
    public Layer shiftTarget;
    public int shiftTicks;
    public int shiftCooldown;
    /** True once the rusty fuse has been installed into the lighting breaker. */
    public boolean fuseInstalled;

    // --- dynamic run state ---
    public Stage stage = Stage.EXPLORE;
    public int stageTicks;
    public float sanity = 100.0F;
    public int signalOffset;
    public int signalState = -1;
    public int lightTicks;
    public int lightCooldown;
    public int lightDuration;
    public int alertTicks;
    public boolean northOfSignal;
    public int penaltyCooldown;
    public int quietTicks;

    /** 0 = not awaiting chat code, 1 = awaiting, expiring at promptExpiresAt. */
    public boolean promptActive;
    public int promptExpiresAt;

    /** -1 = no riddle prompt, otherwise the fragment slot (0..2) awaiting a chat answer. */
    public int puzzlePromptSlot = -1;
    public int puzzlePromptExpiresAt;

    /** Rule two: any chat before this tick is "answering" the calling voice. */
    public int callUntil;
    public int callCooldown = 30;

    public int whisperCooldown;
    public int footstepCooldown;
    public int echoCooldown;
    public boolean echoSeen;
    public int lookBackTicks;
    public int lookBackPenaltyCooldown;

    public int endingTicks;
    public int lightHintCooldown;
    public int titleBeat;
    public boolean wakeTitleSent;
    public boolean introCallDone;
    public boolean eclipseDone;
    public boolean watcherSpawned;
    public int hudTick;
    public int lastHudHash;
    public int actionBarCooldown;

    public DreamSession(UUID playerId, String playerName, ServerLevel level, ResourceKey<Level> levelKey,
                        long seed, long startTick, ResourceKey<Level> originDim, BlockPos bedPos,
                        float originYaw, float originPitch, GameType originGameType, int entrySlot, int savedSelectedSlot,
                        float savedHealth, int savedFood, float savedSaturation, float savedExhaustion,
                        int savedXpLevel, float savedXpProgress, int savedTotalXp,
                        BlockPos clueA, BlockPos clueB, BlockPos clueC) {
        this.playerId = playerId;
        this.playerName = playerName;
        this.level = level;
        this.levelKey = levelKey;
        this.seed = seed;
        this.startTick = startTick;
        this.originDim = originDim;
        this.bedPos = bedPos.immutable();
        this.originYaw = originYaw;
        this.originPitch = originPitch;
        this.originGameType = originGameType;
        this.entrySlot = entrySlot;
        this.savedSelectedSlot = savedSelectedSlot;
        this.savedHealth = savedHealth;
        this.savedFood = savedFood;
        this.savedSaturation = savedSaturation;
        this.savedExhaustion = savedExhaustion;
        this.savedXpLevel = savedXpLevel;
        this.savedXpProgress = savedXpProgress;
        this.savedTotalXp = savedTotalXp;
        this.clueA = clueA.immutable();
        this.clueB = clueB.immutable();
        this.clueC = clueC.immutable();
    }

    public boolean hasAllFragments() {
        return fragments[0] >= 0 && fragments[1] >= 0 && fragments[2] >= 0;
    }

    public String codeString() {
        return "" + code[0] + code[1] + code[2];
    }
}

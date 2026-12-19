package com.dreamworld.dream;

import com.dreamworld.registry.ModBlocks;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Builds Platform 8 programmatically inside an ephemeral dream level.
 * The geometry is fixed; clue spots are chosen per run from candidate lists
 * and passed in through the session.
 *
 * The same blueprint is built twice: once as the fog-shrouded SURFACE station and once as the
 * rusted, blood-stained OTHERWORLD version (palette swap via {@link #OTHERWORLD_BLOCKS}, plus a
 * few structural differences: caged waiting room / open control room / maintenance room).
 * Shifting between layers simply rebuilds the station in the other palette.
 */
public final class StationBuilder {
    private StationBuilder() {}

    /** Layer currently being placed; only touched on the server thread during build(). */
    private static Layer buildLayer = Layer.SURFACE;

    /** Surface block -> otherworld block palette swap. Blocks that are not listed stay as they are. */
    private static final Map<Block, Block> OTHERWORLD_BLOCKS = new HashMap<>();

    static {
        OTHERWORLD_BLOCKS.put(Blocks.SMOOTH_QUARTZ, Blocks.POLISHED_BLACKSTONE_BRICKS);
        OTHERWORLD_BLOCKS.put(Blocks.POLISHED_DIORITE, Blocks.POLISHED_BLACKSTONE);
        OTHERWORLD_BLOCKS.put(Blocks.GOLD_BLOCK, Blocks.EXPOSED_COPPER);
        OTHERWORLD_BLOCKS.put(Blocks.WHITE_STAINED_GLASS, Blocks.GRAY_STAINED_GLASS);
        OTHERWORLD_BLOCKS.put(Blocks.PINK_STAINED_GLASS, Blocks.RED_STAINED_GLASS);
        OTHERWORLD_BLOCKS.put(Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.RED_STAINED_GLASS);
        OTHERWORLD_BLOCKS.put(Blocks.GLASS, Blocks.RED_STAINED_GLASS);
        OTHERWORLD_BLOCKS.put(Blocks.QUARTZ_PILLAR, Blocks.POLISHED_BASALT);
        OTHERWORLD_BLOCKS.put(Blocks.SEA_LANTERN, Blocks.SHROOMLIGHT);
        OTHERWORLD_BLOCKS.put(Blocks.BIRCH_PLANKS, Blocks.CRIMSON_PLANKS);
        OTHERWORLD_BLOCKS.put(Blocks.PINK_CARPET, Blocks.RED_CARPET);
        OTHERWORLD_BLOCKS.put(Blocks.BOOKSHELF, Blocks.CRIMSON_PLANKS);
        OTHERWORLD_BLOCKS.put(Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_CRIMSON_STEM);
        OTHERWORLD_BLOCKS.put(Blocks.BIRCH_STAIRS, Blocks.CRIMSON_STAIRS);
        OTHERWORLD_BLOCKS.put(Blocks.DEEPSLATE_BRICKS, Blocks.NETHER_BRICKS);
        OTHERWORLD_BLOCKS.put(Blocks.DEEPSLATE_TILES, Blocks.POLISHED_BLACKSTONE_BRICKS);
        OTHERWORLD_BLOCKS.put(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.RED_NETHER_BRICKS);
        OTHERWORLD_BLOCKS.put(Blocks.DARK_OAK_PLANKS, Blocks.CRIMSON_PLANKS);
        OTHERWORLD_BLOCKS.put(Blocks.SPRUCE_PLANKS, Blocks.NETHER_BRICKS);
        OTHERWORLD_BLOCKS.put(Blocks.OAK_WALL_SIGN, Blocks.DARK_OAK_WALL_SIGN);
        OTHERWORLD_BLOCKS.put(Blocks.DARK_OAK_WALL_SIGN, Blocks.CRIMSON_WALL_SIGN);
    }

    public static void build(ServerLevel level, DreamSession session, Layer layer) {
        buildLayer = layer;
        try {
            buildInternal(level, session, layer);
        } finally {
            buildLayer = Layer.SURFACE;
        }
    }

    private static void buildInternal(ServerLevel level, DreamSession session, Layer layer) {
        loadArenaChunks(level);

        // ---------------------------------------------------------------- cloud islands / watcher perches
        RandomSource decor = RandomSource.create(session.seed ^ 0x5EEDL);
        for (double[] watcher : StationLayout.CLOUD_WATCHERS) {
            cloudIsland(level, watcher[0], watcher[1], watcher[2], watcher[3], decor);
        }
        cloudPuff(level, -17.0, 62.0, 10.5, 3.2, 1.2, 2.4, decor);
        cloudPuff(level, 16.5, 62.0, -1.5, 3.4, 1.1, 2.8, decor);
        cloudPuff(level, 15.5, 61.5, -15.0, 2.6, 1.0, 2.2, decor);
        cloudPuff(level, -15.5, 62.0, -11.5, 2.6, 1.0, 2.0, decor);
        cloudPuff(level, -7.0, 62.0, 17.5, 2.8, 1.2, 2.0, decor);
        cloudPuff(level, 8.0, 61.5, 18.0, 3.0, 1.0, 2.2, decor);

        // ---------------------------------------------------------------- Platform 8 floor
        for (int x = -12; x <= 12; x++) {
            for (int z = -14; z <= 13; z++) {
                BlockState floor;
                if (Math.abs(x) == 8) {
                    floor = Blocks.GOLD_BLOCK.defaultBlockState();
                } else if (Math.abs(x) <= 2) {
                    floor = Blocks.POLISHED_DIORITE.defaultBlockState();
                } else {
                    floor = Blocks.SMOOTH_QUARTZ.defaultBlockState();
                }
                setState(level, x, 64, z, floor);
            }
        }
        // big inlaid "8" emblem in the middle of Platform 8
        String[] eight = {
                ".GGG.",
                "G...G",
                "G...G",
                ".GGG.",
                "G...G",
                "G...G",
                ".GGG."
        };
        for (int row = 0; row < eight.length; row++) {
            for (int col = 0; col < 5; col++) {
                if (eight[row].charAt(col) == 'G') {
                    set(level, col - 2, 64, 4 - row, Blocks.GOLD_BLOCK);
                }
            }
        }

        // glass railings around the platform edge
        for (int z = -14; z <= 13; z++) {
            set(level, -12, 65, z, Blocks.WHITE_STAINED_GLASS);
            set(level, -12, 66, z, Blocks.WHITE_STAINED_GLASS);
            set(level, 12, 65, z, Blocks.WHITE_STAINED_GLASS);
            set(level, 12, 66, z, Blocks.WHITE_STAINED_GLASS);
        }
        for (int x = -12; x <= 12; x++) {
            set(level, x, 65, 13, Blocks.WHITE_STAINED_GLASS);
            set(level, x, 66, 13, Blocks.WHITE_STAINED_GLASS);
        }
        // invisible safety walls so nobody can hop into the void
        for (int z = -14; z <= 14; z++) {
            for (int y = 65; y <= 68; y++) {
                set(level, -13, y, z, Blocks.BARRIER);
                set(level, 13, y, z, Blocks.BARRIER);
            }
        }
        for (int x = -13; x <= 13; x++) {
            for (int y = 65; y <= 68; y++) {
                set(level, x, y, 14, Blocks.BARRIER);
            }
        }

        // welcome arch (signs are mounted on the south faces)
        for (int y = 65; y <= 68; y++) {
            set(level, -4, y, 9, Blocks.QUARTZ_PILLAR);
            set(level, 4, y, 9, Blocks.QUARTZ_PILLAR);
        }
        set(level, -4, 69, 9, Blocks.SEA_LANTERN);
        set(level, 4, 69, 9, Blocks.SEA_LANTERN);
        // pastel transom across the welcome arch
        for (int x = -3; x <= 3; x++) {
            set(level, x, 69, 9, x == 0 ? Blocks.SEA_LANTERN : Blocks.PINK_STAINED_GLASS);
        }

        // lamp posts
        for (int z : new int[]{5, -3, -11}) {
            for (int x : new int[]{-10, 10}) {
                set(level, x, 65, z, Blocks.QUARTZ_PILLAR);
                set(level, x, 66, z, Blocks.QUARTZ_PILLAR);
                set(level, x, 67, z, Blocks.SEA_LANTERN);
            }
        }

        // ---------------------------------------------------------------- Waiting room (west)
        for (int x = -23; x <= -13; x++) {
            for (int z = -5; z <= 7; z++) {
                set(level, x, 64, z, Blocks.BIRCH_PLANKS);
                set(level, x, 69, z, Blocks.SMOOTH_QUARTZ);
            }
            for (int y = 65; y <= 68; y++) {
                set(level, x, y, -5, Blocks.SMOOTH_QUARTZ);
                set(level, x, y, 7, Blocks.SMOOTH_QUARTZ);
            }
        }
        for (int z = -5; z <= 7; z++) {
            for (int y = 65; y <= 68; y++) {
                set(level, -23, y, z, Blocks.SMOOTH_QUARTZ);
                set(level, -13, y, z, Blocks.SMOOTH_QUARTZ);
            }
        }
        // doorway x=-13, z in [1, 3]
        for (int z = 1; z <= 3; z++) {
            for (int y = 65; y <= 67; y++) {
                set(level, -13, y, z, Blocks.AIR);
            }
            set(level, -13, 68, z, Blocks.STRIPPED_OAK_LOG);
        }
        for (int y = 65; y <= 68; y++) {
            set(level, -13, y, 0, Blocks.STRIPPED_OAK_LOG);
            set(level, -13, y, 4, Blocks.STRIPPED_OAK_LOG);
        }
        // window looking out at the western cloud watcher
        for (int y = 66; y <= 67; y++) {
            for (int z = 0; z <= 2; z++) {
                set(level, -23, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
            }
        }
        // ceiling lights
        set(level, -18, 69, -1, Blocks.SEA_LANTERN);
        set(level, -18, 69, 4, Blocks.SEA_LANTERN);
        // shelves / clutter (kept clear of the clue candidate spots)
        set(level, -22, 65, -4, Blocks.BOOKSHELF);
        set(level, -22, 66, -4, Blocks.BOOKSHELF);
        set(level, -22, 65, 4, Blocks.BOOKSHELF);
        set(level, -22, 66, 4, Blocks.BOOKSHELF);
        set(level, -15, 65, 6, Blocks.BIRCH_STAIRS);
        // pink runner from the doorway deeper into the waiting room
        for (int x = -22; x <= -14; x++) {
            set(level, x, 65, 2, Blocks.PINK_CARPET);
        }
        // extra crate along the south wall (non-POI block)
        set(level, -18, 65, 6, Blocks.STRIPPED_DARK_OAK_LOG);
        set(level, -17, 65, 6, Blocks.STRIPPED_DARK_OAK_LOG);

        // ---------------------------------------------------------------- Gate wall at z = -15
        // floor under the whole wall + doorway threshold so the opened gate is walkable
        for (int x = -13; x <= 13; x++) {
            set(level, x, 64, -15, Blocks.POLISHED_BLACKSTONE_BRICKS);
            for (int y = 65; y <= 70; y++) {
                set(level, x, y, -15, Blocks.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        // door frame
        for (int y = 65; y <= 68; y++) {
            set(level, -2, y, -15, Blocks.GILDED_BLACKSTONE);
            set(level, 2, y, -15, Blocks.GILDED_BLACKSTONE);
        }
        for (int x = -1; x <= 1; x++) {
            set(level, x, 68, -15, Blocks.GILDED_BLACKSTONE);
        }
        // lantern crown above the quiet gate so it reads as a real doorway
        set(level, -2, 69, -15, Blocks.SEA_LANTERN);
        set(level, 0, 69, -15, Blocks.SEA_LANTERN);
        set(level, 2, 69, -15, Blocks.SEA_LANTERN);
        // closed quiet gate
        for (int x = -1; x <= 1; x++) {
            for (int y = 65; y <= 67; y++) {
                set(level, x, y, -15, Blocks.CRYING_OBSIDIAN);
            }
        }

        // signal posts (lamps are switched by the signal tick)
        for (int sx : new int[]{-4, 4}) {
            set(level, sx, 65, -13, Blocks.POLISHED_BLACKSTONE);
            for (int y = 66; y <= 68; y++) {
                setState(level, sx, y, -13, ModBlocks.SIGNAL_LAMP.get().defaultBlockState());
            }
        }

        // ---------------------------------------------------------------- Cloud tunnel z in [-47, -16]
        for (int z = -47; z <= -16; z++) {
            for (int x = -3; x <= 3; x++) {
                Block floor = x == 0 ? Blocks.POLISHED_DEEPSLATE
                        : (Math.abs(x) == 3 ? Blocks.DEEPSLATE_BRICKS : Blocks.DEEPSLATE_TILES);
                set(level, x, 64, z, floor);
            }
            for (int x = -2; x <= 2; x++) {
                set(level, x, 70, z, Blocks.DEEPSLATE_TILES);
            }
            for (int y = 65; y <= 70; y++) {
                set(level, -3, y, z, Blocks.DEEPSLATE_BRICKS);
                set(level, 3, y, z, Blocks.DEEPSLATE_BRICKS);
            }
        }
        // windows towards the watchers
        for (int y = 66; y <= 67; y++) {
            for (int z : new int[]{-19, -18, -42, -41}) {
                set(level, -3, y, z, Blocks.GLASS);
            }
            for (int z : new int[]{-36, -35, -45, -44}) {
                set(level, 3, y, z, Blocks.GLASS);
            }
        }
        // ceiling lamps + hanging soul lanterns: moody but readable
        for (int z : new int[]{-22, -34, -46}) {
            set(level, 0, 70, z, Blocks.SEA_LANTERN);
        }
        BlockState hangingLantern = Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, Boolean.TRUE);
        for (int z : new int[]{-28, -40}) {
            setState(level, 0, 69, z, hangingLantern);
        }
        // glowing marker above the control-room doorway
        set(level, 2, 68, -24, Blocks.SEA_LANTERN);

        // ---------------------------------------------------------------- Control room (east side, dark)
        // floor and ceiling
        for (int x = 3; x <= 14; x++) {
            for (int z = -29; z <= -19; z++) {
                set(level, x, 64, z, Blocks.DARK_OAK_PLANKS);
                set(level, x, 69, z, Blocks.SPRUCE_PLANKS);
            }
        }
        // outer walls
        for (int z = -29; z <= -19; z++) {
            for (int y = 65; y <= 68; y++) {
                set(level, 14, y, z, Blocks.SPRUCE_PLANKS);
            }
        }
        for (int x = 4; x <= 14; x++) {
            for (int y = 65; y <= 68; y++) {
                set(level, x, y, -29, Blocks.SPRUCE_PLANKS);
                set(level, x, y, -19, Blocks.SPRUCE_PLANKS);
            }
        }
        // shared wall with the tunnel and the doorway z in [-25, -23]
        for (int z = -29; z <= -19; z++) {
            for (int y = 65; y <= 69; y++) {
                set(level, 3, y, z, Blocks.DEEPSLATE_BRICKS);
            }
        }
        for (int z = -25; z <= -23; z++) {
            for (int y = 65; y <= 67; y++) {
                set(level, 3, y, z, Blocks.AIR);
            }
            set(level, 3, 68, z, Blocks.GILDED_BLACKSTONE);
        }
        for (int y = 65; y <= 68; y++) {
            set(level, 3, y, -26, Blocks.GILDED_BLACKSTONE);
            set(level, 3, y, -22, Blocks.GILDED_BLACKSTONE);
        }
        // sealed corners
        for (int y = 65; y <= 68; y++) {
            set(level, 14, y, -29, Blocks.STRIPPED_DARK_OAK_LOG);
            set(level, 14, y, -19, Blocks.STRIPPED_DARK_OAK_LOG);
            set(level, 4, y, -29, Blocks.STRIPPED_DARK_OAK_LOG);
            set(level, 4, y, -19, Blocks.STRIPPED_DARK_OAK_LOG);
        }
        // breaker lamps: unlit until the player pulls the switch
        for (BlockPos lamp : StationLayout.LAMPS) {
            setState(level, lamp.getX(), lamp.getY(), lamp.getZ(), Blocks.REDSTONE_LAMP.defaultBlockState());
        }
        // a couple of non-POI crates for silhouette (POI blocks like barrels would queue
        // delayed village tasks that could outlive this ephemeral level)
        set(level, 4, 65, -20, Blocks.STRIPPED_DARK_OAK_LOG);
        set(level, 13, 65, -20, Blocks.STRIPPED_DARK_OAK_LOG);

        // ---------------------------------------------------------------- Exit wall at z = -48
        // floor under the wall + threshold (otherwise the opened exit gate drops into the clouds)
        for (int x = -3; x <= 3; x++) {
            set(level, x, 64, -48, Blocks.POLISHED_BLACKSTONE_BRICKS);
            for (int y = 65; y <= 70; y++) {
                set(level, x, y, -48, Blocks.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        for (int y = 65; y <= 68; y++) {
            set(level, -2, y, -48, Blocks.GILDED_BLACKSTONE);
            set(level, 2, y, -48, Blocks.GILDED_BLACKSTONE);
        }
        for (int x = -1; x <= 1; x++) {
            set(level, x, 68, -48, Blocks.GILDED_BLACKSTONE);
            for (int y = 65; y <= 67; y++) {
                set(level, x, y, -48, Blocks.IRON_BLOCK);
            }
        }
        // glowing posts mark the exit gate from far down the tunnel
        set(level, -2, 68, -48, Blocks.SEA_LANTERN);
        set(level, 2, 68, -48, Blocks.SEA_LANTERN);

        // ---------------------------------------------------------------- Final corridor z in [-70, -49]
        for (int z = -70; z <= -49; z++) {
            for (int x = -3; x <= 3; x++) {
                Block floor = Math.abs(x) == 3 ? Blocks.POLISHED_BLACKSTONE_BRICKS
                        : (x == 0 ? Blocks.RED_WOOL : Blocks.POLISHED_BLACKSTONE);
                set(level, x, 64, z, floor);
            }
            for (int x = -2; x <= 2; x++) {
                set(level, x, 70, z, Blocks.POLISHED_BLACKSTONE);
            }
            for (int y = 65; y <= 70; y++) {
                Block wall = (y == 68) ? Blocks.RED_STAINED_GLASS : Blocks.POLISHED_BLACKSTONE_BRICKS;
                set(level, -3, y, z, wall);
                set(level, 3, y, z, wall);
            }
        }
        BlockState litLamp = Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, Boolean.TRUE);
        for (int z : new int[]{-53, -58, -63, -68}) {
            setState(level, 0, 70, z, litLamp);
        }

        // ---------------------------------------------------------------- White ending chamber z in [-79, -71]
        for (int x = -6; x <= 6; x++) {
            for (int z = -79; z <= -71; z++) {
                set(level, x, 64, z, Blocks.SMOOTH_QUARTZ);
                set(level, x, 73, z, Blocks.QUARTZ_BLOCK);
            }
        }
        for (int z = -79; z <= -71; z++) {
            for (int y = 65; y <= 73; y++) {
                set(level, -6, y, z, Blocks.QUARTZ_BRICKS);
                set(level, 6, y, z, Blocks.QUARTZ_BRICKS);
            }
        }
        for (int x = -6; x <= 6; x++) {
            for (int y = 65; y <= 73; y++) {
                set(level, x, y, -79, Blocks.QUARTZ_BRICKS);
                set(level, x, y, -71, Blocks.QUARTZ_BRICKS);
            }
        }
        // corridor opening in the partition wall
        for (int x = -2; x <= 2; x++) {
            for (int y = 65; y <= 67; y++) {
                set(level, x, y, -71, Blocks.AIR);
            }
        }
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-73, -77}) {
                set(level, x, 73, z, Blocks.SEA_LANTERN);
            }
        }
        set(level, 0, 73, -75, Blocks.SEA_LANTERN);
        set(level, -4, 67, -79, Blocks.SEA_LANTERN);
        set(level, 4, 67, -79, Blocks.SEA_LANTERN);

        // ---------------------------------------------------------------- clues and interactive devices
        setState(level, session.clueA.getX(), session.clueA.getY(), session.clueA.getZ(),
                ModBlocks.MEDICAL_RECORD.get().defaultBlockState());
        setState(level, session.clueB.getX(), session.clueB.getY(), session.clueB.getZ(),
                ModBlocks.CLAW_MARKS.get().defaultBlockState());
        setState(level, session.clueC.getX(), session.clueC.getY(), session.clueC.getZ(),
                ModBlocks.RECORDER.get().defaultBlockState());
        setState(level, StationLayout.LIGHT_SWITCH_POS.getX(), StationLayout.LIGHT_SWITCH_POS.getY(), StationLayout.LIGHT_SWITCH_POS.getZ(),
                ModBlocks.LIGHT_SWITCH.get().defaultBlockState());
        setState(level, StationLayout.KEYPAD_POS.getX(), StationLayout.KEYPAD_POS.getY(), StationLayout.KEYPAD_POS.getZ(),
                ModBlocks.KEYPAD.get().defaultBlockState());
        // second keypad on the other post so the door is obvious from both sides of the tunnel
        setState(level, -2, 66, -48, ModBlocks.KEYPAD.get().defaultBlockState());

        // ---------------------------------------------------------------- signs
        wallSign(level, new BlockPos(-4, 66, 10), Direction.SOUTH, Blocks.OAK_WALL_SIGN, DyeColor.BLACK, false,
                "八番站台", "PLATFORM 8", "欢迎来到你的梦", "请遵守乘客守则");
        wallSign(level, new BlockPos(4, 66, 10), Direction.SOUTH, Blocks.OAK_WALL_SIGN, DyeColor.BLACK, false,
                "乘客守则", "红灯停 · 绿灯行", "不要回应呼唤", "不要背对笑靥");
        wallSign(level, new BlockPos(-19, 66, -4), Direction.SOUTH, Blocks.OAK_WALL_SIGN, DyeColor.BLACK, false,
                "乘客守则", "一 红灯停 绿灯行", "二 别回应叫你的人", "三 别背对笑靥");
        wallSign(level, new BlockPos(-19, 66, 6), Direction.NORTH, Blocks.OAK_WALL_SIGN, DyeColor.BLACK, false,
                "候车室", "病历被遗落在角落", "它在等你找到它", "你在做梦吗");
        wallSign(level, new BlockPos(-3, 66, -14), Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "信号灯", "绿灯行", "黄灯等", "红灯停");
        wallSign(level, new BlockPos(3, 66, -14), Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "安静门", "潜行站在门前", "保持静止 4 秒", "别出声");
        wallSign(level, new BlockPos(6, 66, -14), Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "密码线索", "病历·抓痕·录音", "各藏一道谜题", "答案是 0-9 的数字");
        wallSign(level, new BlockPos(-8, 67, -14), Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "血锈镜", "右键照镜子", "表世界 ⇄ 里世界", "同一座站台的两面");
        wallSign(level, new BlockPos(2, 67, -18), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "云间隧道", "她只在你背对时靠近", "看着她，慢慢后退", "不要回头");
        wallSign(level, new BlockPos(2, 67, -27), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "控制室", "录音带在角落", "只在里世界开门", "先装保险丝再拉闸");
        wallSign(level, new BlockPos(2, 67, -22), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "→ 控制室", "进入后装保险丝拉闸", "灯亮时查看录音机", "碎片：录音带");
        wallSign(level, new BlockPos(13, 67, -24), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "照明闸", "灯只亮几秒", "它也会听见", "读完快走");
        wallSign(level, new BlockPos(0, 68, -47), Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "出口 · 密码门", "右键铁门或密码器", "在聊天栏输入三位密码", "别回头");
        wallSign(level, new BlockPos(2, 67, -46), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "密码门 ↑", "三位密码", "病历·抓痕·录音", "别回头");
        wallSign(level, new BlockPos(-2, 67, -28), Direction.EAST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "血锈镜 ←", "右键切换表里世界", "缺站台线索时用", "镜子的两面都在");

        applyLayerStructures(level, session, layer);
        applyDynamicStates(level, session);
    }

    /** Layer-specific doors and rooms, applied after the shared blueprint. */
    private static void applyLayerStructures(ServerLevel level, DreamSession session, Layer layer) {
        if (layer == Layer.OTHERWORLD) {
            // The waiting room (medical record side) is caged shut in the otherworld.
            for (int z = 1; z <= 3; z++) {
                for (int y = 65; y <= 67; y++) {
                    set(level, -13, y, z, Blocks.IRON_BARS);
                }
            }
            buildMaintenanceRoom(level);
        } else {
            // The control room (recorder side) is caged shut in the surface world.
            for (int z = -25; z <= -23; z++) {
                for (int y = 65; y <= 67; y++) {
                    set(level, 3, y, z, Blocks.IRON_BARS);
                }
            }
            // The maintenance room only exists in the otherworld: erase it when rebuilding the surface.
            for (int x = -12; x <= -4; x++) {
                for (int z = -40; z <= -28; z++) {
                    for (int y = 64; y <= 69; y++) {
                        setRaw(level, x, y, z, Blocks.AIR);
                    }
                }
            }
        }
        // Rusted mirrors exist on both sides (same coordinates, same block).
        setState(level, StationLayout.MIRROR_A_POS.getX(), StationLayout.MIRROR_A_POS.getY(), StationLayout.MIRROR_A_POS.getZ(),
                ModBlocks.MIRROR.get().defaultBlockState());
        setState(level, StationLayout.MIRROR_B_POS.getX(), StationLayout.MIRROR_B_POS.getY(), StationLayout.MIRROR_B_POS.getZ(),
                ModBlocks.MIRROR.get().defaultBlockState());
        // Gates follow the progression stage so a mid-dream world flip never re-locks them.
        if (session.stage != Stage.EXPLORE) {
            openQuietGate(level);
        }
        if (session.stage == Stage.FINAL_CHASE || session.stage == Stage.ENDING) {
            openExitGate(level);
        }
    }

    /** Re-applies stateful lights after a rebuild. */
    private static void applyDynamicStates(ServerLevel level, DreamSession session) {
        if (session.lightTicks > 0) {
            setLamps(level, true);
        }
        if (session.signalState >= 0) {
            setSignalLamps(level, session.signalState);
        }
    }

    /**
     * The maintenance room only exists in the otherworld. It sits west of the tunnel
     * (x in [-12, -4], z in [-40, -28]) behind a broken wall at z in [-35, -33].
     */
    private static void buildMaintenanceRoom(ServerLevel level) {
        for (int x = -12; x <= -4; x++) {
            for (int z = -40; z <= -28; z++) {
                boolean edge = x == -12 || x == -4 || z == -40 || z == -28;
                if (!edge) {
                    Block floor = (z == -34 || x == -8) ? Blocks.POLISHED_BLACKSTONE
                            : (((x * 7 + z * 13) & 3) == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_BRICKS);
                    setRaw(level, x, 64, z, floor);
                } else {
                    setRaw(level, x, 64, z, Blocks.POLISHED_BLACKSTONE_BRICKS);
                }
                setRaw(level, x, 69, z, Blocks.POLISHED_BLACKSTONE_BRICKS);
                if (edge) {
                    for (int y = 65; y <= 68; y++) {
                        Block wall = (((x * 5 + z * 3 + y) & 7) == 0) ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.NETHER_BRICKS;
                        setRaw(level, x, y, z, wall);
                    }
                }
            }
        }
        // ceiling light fixtures
        setRaw(level, -8, 69, -34, Blocks.SHROOMLIGHT);
        setRaw(level, -8, 69, -30, Blocks.SHROOMLIGHT);
        setRaw(level, -8, 69, -38, Blocks.SHROOMLIGHT);
        // hanging chains
        setRaw(level, -10, 68, -30, Blocks.CHAIN);
        setRaw(level, -10, 67, -30, Blocks.CHAIN);
        setRaw(level, -6, 68, -37, Blocks.CHAIN);
        setRaw(level, -6, 67, -37, Blocks.CHAIN);
        // flesh growth in the north-west corner
        setRaw(level, -11, 65, -39, Blocks.NETHER_WART_BLOCK);
        setRaw(level, -11, 66, -39, Blocks.NETHER_WART_BLOCK);
        setRaw(level, -10, 65, -39, Blocks.NETHER_WART_BLOCK);
        setRaw(level, -11, 65, -38, Blocks.NETHER_WART_BLOCK);
        // rusty grate on the north wall
        setRaw(level, -7, 66, -40, Blocks.IRON_BARS);
        setRaw(level, -6, 66, -40, Blocks.IRON_BARS);
        setRaw(level, -7, 67, -40, Blocks.IRON_BARS);
        setRaw(level, -6, 67, -40, Blocks.IRON_BARS);
        // broken doorway through the room's east wall (x=-4) and the tunnel's west wall (x=-3)
        for (int z = -35; z <= -33; z++) {
            for (int y = 65; y <= 67; y++) {
                setRaw(level, -4, y, z, Blocks.AIR);
                setRaw(level, -3, y, z, Blocks.AIR);
            }
            setRaw(level, -4, 68, z, Blocks.GILDED_BLACKSTONE);
            setRaw(level, -3, 68, z, Blocks.GILDED_BLACKSTONE);
        }
        for (int y = 65; y <= 68; y++) {
            setRaw(level, -4, y, -36, Blocks.GILDED_BLACKSTONE);
            setRaw(level, -4, y, -32, Blocks.GILDED_BLACKSTONE);
            setRaw(level, -3, y, -36, Blocks.GILDED_BLACKSTONE);
            setRaw(level, -3, y, -32, Blocks.GILDED_BLACKSTONE);
        }
        // fuse box on the west wall and the room's wall writings
        setState(level, StationLayout.FUSE_BOX_POS.getX(), StationLayout.FUSE_BOX_POS.getY(), StationLayout.FUSE_BOX_POS.getZ(),
                ModBlocks.FUSE_BOX.get().defaultBlockState());
        wallSign(level, new BlockPos(-11, 66, -32), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "维护间", "保险丝盒在墙上", "控制室的照明闸缺一根", "只有里世界有这间房");
        wallSign(level, new BlockPos(-11, 66, -36), Direction.WEST, Blocks.DARK_OAK_WALL_SIGN, DyeColor.WHITE, true,
                "刻在墙上的字", "「雾是表世界的墙」", "「血锈是里世界的门」", "「镜子两边都是你」");
    }

    /** The final sign is only placed when the dream ends, so it is literally left behind as the player wakes. */
    public static void placeEndingSign(ServerLevel level) {
        wallSign(level, new BlockPos(0, 66, -78), Direction.SOUTH, Blocks.OAK_WALL_SIGN, DyeColor.BLACK, true,
                "wake up,", "neo,", "we still", "find u");
    }

    public static void openQuietGate(ServerLevel level) {
        for (int x = -1; x <= 1; x++) {
            for (int y = 65; y <= 67; y++) {
                set(level, x, y, -15, Blocks.AIR);
            }
        }
    }

    public static void openExitGate(ServerLevel level) {
        for (int x = -1; x <= 1; x++) {
            for (int y = 65; y <= 67; y++) {
                set(level, x, y, -48, Blocks.AIR);
            }
        }
    }

    public static void setLamps(ServerLevel level, boolean lit) {
        BlockState state = Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, lit);
        for (BlockPos lamp : StationLayout.LAMPS) {
            level.setBlock(lamp, state, 3);
        }
    }

    public static void setSignalLamps(ServerLevel level, int signalState) {
        // signalState: 0 green, 1 yellow, 2 red (matches DreamSession.signalState)
        int redValue = signalState == 2 ? 1 : 0;
        int yellowValue = signalState == 1 ? 2 : 0;
        int greenValue = signalState == 0 ? 3 : 0;
        int[] values = {greenValue, yellowValue, redValue};
        for (int sx : new int[]{4, -4}) {
            for (int y = 66; y <= 68; y++) {
                BlockState state = ModBlocks.SIGNAL_LAMP.get().defaultBlockState()
                        .setValue(com.dreamworld.block.SignalLampBlock.SIGNAL, values[(y - 66)]);
                level.setBlock(new BlockPos(sx, y, -13), state, 3);
            }
        }
    }

    // -------------------------------------------------------------------- helpers

    private static void loadArenaChunks(ServerLevel level) {
        for (int cx = -2; cx <= 1; cx++) {
            for (int cz = -6; cz <= 1; cz++) {
                level.getChunk(cx, cz);
            }
        }
    }

    /** Applies the otherworld palette swap; the white ending chamber (z <= -71) always stays white. */
    private static Block mapBlock(Block block, int z) {
        if (buildLayer == Layer.OTHERWORLD && z > -71) {
            Block mapped = OTHERWORLD_BLOCKS.get(block);
            if (mapped != null) {
                return mapped;
            }
        }
        return block;
    }

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), mapBlock(block, z).defaultBlockState(), 3);
    }

    /** Places a block verbatim, bypassing the surface -> otherworld palette swap. */
    private static void setRaw(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), 3);
    }

    private static void setState(ServerLevel level, int x, int y, int z, BlockState state) {
        Block mapped = mapBlock(state.getBlock(), z);
        BlockState placed = mapped == state.getBlock() ? state : mapped.defaultBlockState();
        level.setBlock(new BlockPos(x, y, z), placed, 3);
    }

    private static void wallSign(ServerLevel level, BlockPos pos, Direction facing, Block signBlock,
                                 DyeColor dye, boolean glowing, String line1, String line2, String line3, String line4) {
        BlockState state = mapBlock(signBlock, pos.getZ()).defaultBlockState().setValue(WallSignBlock.FACING, facing);
        level.setBlock(pos, state, 3);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            Component[] lines = {
                    Component.literal(line1), Component.literal(line2),
                    Component.literal(line3), Component.literal(line4)
            };
            sign.setText(new SignText(lines, lines, dye, glowing), true);
            sign.setChanged();
            level.sendBlockUpdated(pos, state, state, 3);
        }
    }

    private static void cloudIsland(ServerLevel level, double cx, double footY, double cz, double radius, RandomSource rng) {
        int baseY = (int) footY - 1;
        int minX = (int) Math.floor(cx - radius), maxX = (int) Math.ceil(cx + radius);
        int minZ = (int) Math.floor(cz - radius), maxZ = (int) Math.ceil(cz + radius);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = (x + 0.5) - cx;
                double dz = (z + 0.5) - cz;
                double d = dx * dx + dz * dz;
                double wobble = ((x * 31 + z * 17) & 7) * 0.12;
                if (d <= radius * radius + wobble - 0.6) {
                    setState(level, x, baseY, z, cloudState(rng));
                    setState(level, x, baseY - 1, z, cloudState(rng));
                    if (d > (radius - 1.1) * (radius - 1.1)) {
                        setState(level, x, baseY - 2, z, cloudState(rng));
                    }
                }
            }
        }
    }

    private static void cloudPuff(ServerLevel level, double cx, double cy, double cz,
                                  double rx, double ry, double rz, RandomSource rng) {
        int minX = (int) Math.floor(cx - rx), maxX = (int) Math.ceil(cx + rx);
        int minY = (int) Math.floor(cy - ry), maxY = (int) Math.ceil(cy + ry);
        int minZ = (int) Math.floor(cz - rz), maxZ = (int) Math.ceil(cz + rz);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    double dx = (x + 0.5 - cx) / rx;
                    double dy = (y + 0.5 - cy) / Math.max(ry, 0.5);
                    double dz = (z + 0.5 - cz) / rz;
                    double wobble = (((x * 13 + z * 7 + y * 3) & 7) * 0.05);
                    if (dx * dx + dy * dy + dz * dz <= 1.0 + wobble) {
                        setState(level, x, y, z, cloudState(rng));
                    }
                }
            }
        }
    }

    private static BlockState cloudState(RandomSource rng) {
        int r = rng.nextInt(10);
        if (r < 7) return Blocks.WHITE_WOOL.defaultBlockState();
        if (r < 9) return Blocks.WHITE_CONCRETE.defaultBlockState();
        return Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
    }

}

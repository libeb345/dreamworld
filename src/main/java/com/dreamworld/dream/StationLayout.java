package com.dreamworld.dream;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Fixed geometry of Platform 8. Every dream run builds this same station,
 * while clue positions, the password, signal phase and a few timings vary.
 *
 * Coordinates: station floor blocks are at y = 64, entities walk at y = 65.
 * North is -Z, the player spawns in the south and walks north through the dream.
 */
public final class StationLayout {
    private StationLayout() {}

    public static final int FLOOR_Y = 64;
    public static final double STAND_Y = 65.0;
    public static final double SPAWN_X = 0.5;
    public static final double SPAWN_Z = 11.5;
    public static final float SPAWN_YAW = 180.0F;

    /** Crossing this Z line northbound while the signal is not green breaks rule one. */
    public static final double SIGNAL_LINE_Z = -12.5;

    /** Closed quiet gate blocks: x in [-1, 1], y in [65, 67], z = -15. */
    public static final BlockPos QUIET_GATE_CENTER = new BlockPos(0, 65, -15);
    public static final double QUIET_GATE_Z = -15.0;

    /** Closed exit gate blocks: x in [-1, 1], y in [65, 67], z = -48. */
    public static final BlockPos EXIT_GATE_CENTER = new BlockPos(0, 65, -48);
    public static final BlockPos KEYPAD_POS = new BlockPos(2, 66, -48);
    public static final BlockPos LIGHT_SWITCH_POS = new BlockPos(13, 66, -24);

    /** Rusted mirrors that shift the station between surface and otherworld. Present in both layers. */
    public static final BlockPos MIRROR_A_POS = new BlockPos(-8, 66, -15); // gate wall, faces the platform
    public static final BlockPos MIRROR_B_POS = new BlockPos(-3, 66, -28); // tunnel west wall

    /** Fuse box on the west wall of the otherworld-only maintenance room. */
    public static final BlockPos FUSE_BOX_POS = new BlockPos(-12, 66, -34);

    /** Otherworld-only maintenance room west of the tunnel (walls x=-12/-4, z=-40/-28). */
    public static final double MAINT_MIN_X = -12.0;
    public static final double MAINT_MAX_X = -3.0;
    public static final double MAINT_MIN_Z = -40.0;
    public static final double MAINT_MAX_Z = -28.0;
    /** Stalker waiting point in the tunnel just outside the maintenance room door. */
    public static final Vec3 MAINT_DOOR_WAYPOINT = new Vec3(-0.8, STAND_Y, -33.5);
    /** Where a player standing inside the maintenance room is pushed when the room vanishes. */
    public static final Vec3 MAINT_EXIT_POINT = new Vec3(0.5, STAND_Y, -33.5);
    /** Where a player inside the control room is pushed when its door gets barred (safety net). */
    public static final Vec3 CONTROL_EXIT_POINT = new Vec3(1.5, STAND_Y, -24.0);

    public static final BlockPos ENDING_ANCHOR = new BlockPos(0, 65, -74);
    public static final float ENDING_YAW = 180.0F;
    /** Reaching this Z (in the final corridor) triggers the ending chamber. */
    public static final double ENDING_TRIGGER_Z = -72.5;
    /** From this Z onward, looking back during the final chase is punished. */
    public static final double FINAL_LOOKBACK_Z = -50.5;

    /** Bridge waypoint between the tunnel and the control room (door is at x=3, z in [-25, -23]). */
    public static final Vec3 CONTROL_DOOR_WAYPOINT = new Vec3(3.0, STAND_Y, -24.0);
    public static final double DOOR_X = 3.0;
    public static final double CONTROL_ROOM_MIN_X = 3.5;
    public static final double CONTROL_ROOM_MAX_X = 13.5;
    public static final double CONTROL_ROOM_MIN_Z = -28.5;
    public static final double CONTROL_ROOM_MAX_Z = -19.5;

    public static final BlockPos[] LAMPS = {
            new BlockPos(6, 69, -25),
            new BlockPos(11, 69, -25),
            new BlockPos(6, 69, -22),
            new BlockPos(11, 69, -22)
    };

    /** Two signal posts on the platform; each carries 3 lamp blocks at y=66 (green), 67 (yellow), 68 (red). */
    public static final BlockPos[] SIGNAL_LAMP_COLUMNS = {
            new BlockPos(4, 66, -13),
            new BlockPos(4, 67, -13),
            new BlockPos(4, 68, -13),
            new BlockPos(-4, 66, -13),
            new BlockPos(-4, 67, -13),
            new BlockPos(-4, 68, -13)
    };

    /** Waiting room clue (medical record, slot 0) candidates. */
    public static final BlockPos[] CLUE_A_CANDIDATES = {
            new BlockPos(-21, 65, -3),
            new BlockPos(-21, 65, 5),
            new BlockPos(-16, 65, -3)
    };

    /** Platform-end wall claw marks (slot 1) candidates, embedded in the z=-15 wall. */
    public static final BlockPos[] CLUE_B_CANDIDATES = {
            new BlockPos(9, 66, -15),
            new BlockPos(-10, 67, -15),
            new BlockPos(11, 68, -15)
    };

    /** Control room tape recorder (slot 2) candidates, only readable while the lamps are on. */
    public static final BlockPos[] CLUE_C_CANDIDATES = {
            new BlockPos(12, 65, -27),
            new BlockPos(12, 65, -21),
            new BlockPos(5, 65, -27)
    };

    /**
     * Cloud watchers: x, y, z and cloud puff radius. They stay outside the station
     * on their own cloud islands and only watch.
     */
    public static final double[][] CLOUD_WATCHERS = {
            {-26.5, 66.0, -18.5, 3.6},
            {24.5, 67.0, 4.5, 3.6},
            {25.5, 68.0, -36.5, 3.6},
            {-25.5, 68.0, -42.5, 3.8}
    };

    public static boolean inStation(double x, double z) {
        return x >= -24.0 && x <= 15.0 && z >= -79.0 && z <= 14.0;
    }

    public static boolean inControlRoom(double x, double z) {
        return x >= CONTROL_ROOM_MIN_X && x <= CONTROL_ROOM_MAX_X
                && z >= CONTROL_ROOM_MIN_Z && z <= CONTROL_ROOM_MAX_Z;
    }

    public static boolean inWaitingRoom(double x, double z) {
        return x >= -22.5 && x <= -13.5 && z >= -4.5 && z <= 6.5;
    }

    public static boolean nearQuietGate(Vec3 pos) {
        return pos.z > -15.5 && pos.z < -10.5 && Math.abs(pos.x - 0.5) < 5.5;
    }

    public static boolean inMaintenanceRoom(double x, double z) {
        return x >= MAINT_MIN_X && x <= MAINT_MAX_X && z >= MAINT_MIN_Z && z <= MAINT_MAX_Z;
    }

    public static boolean nearMaintenanceDoor(double x, double z) {
        return x > -4.2 && x < -1.0 && z > -36.5 && z < -30.5;
    }
}

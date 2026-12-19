package com.dreamworld.dream;

import net.minecraft.util.RandomSource;

/**
 * Per-run riddle generation for the three memory fragments.
 *
 * Every fragment now hides a small puzzle instead of printing the digit directly. The answer
 * to each riddle is a single digit 0-9 and is exactly one digit of the exit code
 * ({@link DreamSession#code}). All riddle parameters are randomised per dream, so the answer
 * cannot be memorised between runs.
 */
public final class DreamPuzzles {
    private DreamPuzzles() {}

    /**
     * Fills the riddle parameters and writes the three resulting answers into {@code session.code}.
     */
    public static void generate(DreamSession session, RandomSource rng) {
        // --- slot 0: medical record -> (whole part of temperature + day in hospital), last digit ---
        int day = 1 + rng.nextInt(6);        // 1..6
        int whole = 36 + rng.nextInt(6);     // 36..41 °C
        session.medDay = day;
        session.medTempWhole = whole;
        session.medTempFrac = rng.nextInt(10);
        session.medPulse = 60 + rng.nextInt(40);
        session.code[0] = (whole + day) % 10;

        // --- slot 1: claw marks -> groups * per group + loose marks, last digit ---
        int groups = 2 + rng.nextInt(3);     // 2..4
        int perGroup = 2 + rng.nextInt(4);   // 2..5
        int loose = rng.nextInt(7);          // 0..6
        session.clawGroups = groups;
        session.clawPerGroup = perGroup;
        session.clawLoose = loose;
        session.code[1] = (groups * perGroup + loose) % 10;

        // --- slot 2: tape recorder -> the number that appears exactly once in the count ---
        int unique = rng.nextInt(10);
        int a = rng.nextInt(10);
        while (a == unique) {
            a = rng.nextInt(10);
        }
        int b = rng.nextInt(10);
        while (b == unique || b == a) {
            b = rng.nextInt(10);
        }
        int[] numbers = {a, a, b, b, unique};
        // Fisher-Yates with the run's random source
        for (int i = numbers.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int tmp = numbers[i];
            numbers[i] = numbers[j];
            numbers[j] = tmp;
        }
        System.arraycopy(numbers, 0, session.tapeNumbers, 0, numbers.length);
        session.code[2] = unique;
    }

    public static String slotName(int slot) {
        return switch (slot) {
            case 0 -> "病历";
            case 1 -> "抓痕";
            default -> "录音带";
        };
    }

    /** The flavour text of the clue (what the player reads on the block / hears on the tape). */
    public static String riddleLine1(DreamSession session, int slot) {
        return switch (slot) {
            case 0 -> "入院第 " + session.medDay + " 天，体温 " + session.medTempWhole + "."
                    + session.medTempFrac + "℃，脉搏 " + session.medPulse + " 次/分。";
            case 1 -> "血色的抓痕排成 " + session.clawGroups + " 组，每组 " + session.clawPerGroup
                    + " 道；旁边还零散着 " + session.clawLoose + " 道。";
            default -> "沙沙声里有人在数数：『" + tapeString(session) + "』……";
        };
    }

    /** The rule that turns the clue into the digit. */
    public static String riddleLine2(DreamSession session, int slot) {
        return switch (slot) {
            case 0 -> "病历背面写着：『第 1 位密码 = 体温的整数部分 + 入院天数，只取个位。』";
            case 1 -> "墙角刻着一行小字：『第 2 位密码 = 血色抓痕的总数，只取个位。』";
            default -> "录音最后一句低语：『第 3 位密码，是只出现过一次的那个数字。』";
        };
    }

    private static String tapeString(DreamSession session) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < session.tapeNumbers.length; i++) {
            if (i > 0) {
                builder.append("、");
            }
            builder.append(session.tapeNumbers[i]);
        }
        return builder.toString();
    }
}

package com.dreamworld.dream;

/**
 * Linear progression of one dream run.
 */
public enum Stage {
    /** Platform 8 facade: find the two open clues, obey the signal, open the quiet gate. */
    EXPLORE,
    /** Cloud tunnel: watcher stalks, lighting breaker reveals the tape recorder, exit keypad. */
    TUNNEL,
    /** Correct code entered: run down the red corridor and do not look back. */
    FINAL_CHASE,
    /** Frozen in front of the sign while it is being read; then the player wakes up. */
    ENDING
}

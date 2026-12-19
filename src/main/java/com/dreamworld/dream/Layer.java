package com.dreamworld.dream;

/**
 * Platform 8 exists in two layers, like a Silent Hill style "fog world / otherworld" pair.
 *
 * SURFACE (表世界): the grey, fog-shrouded station. The waiting room is open, the control
 * room behind the quiet gate is caged off, and the world is (relatively) calm.
 *
 * OTHERWORLD (里世界): the rusted, blood-stained face of the very same station. The waiting
 * room is caged off, the control room is open, and a broken wall in the tunnel leads to the
 * maintenance room that only exists on this side.
 *
 * Both layers share the same geometry; the station is rebuilt in the other palette whenever
 * the player passes through a rusted mirror or triggers a scripted shift.
 */
public enum Layer {
    SURFACE("表世界", "灰雾中的八番站台"),
    OTHERWORLD("里世界", "锈蚀与血污的另一面");

    public final String title;
    public final String subtitle;

    Layer(String title, String subtitle) {
        this.title = title;
        this.subtitle = subtitle;
    }

    public Layer opposite() {
        return this == SURFACE ? OTHERWORLD : SURFACE;
    }

    public boolean isOtherworld() {
        return this == OTHERWORLD;
    }

    public static Layer byOrdinal(int ordinal) {
        return ordinal == OTHERWORLD.ordinal() ? OTHERWORLD : SURFACE;
    }
}

package dev.tradelens;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings, editable from the finder (gear button) or Mods > Trade Lens > Config. */
public final class TradeLensConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    // ------------------------------------------------------------------ lens

    public static final ModConfigSpec.BooleanValue SHOW_LENS = BUILDER
            .comment("Show the trades of the villager you are looking at.")
            .define("showLens", true);

    public static final ModConfigSpec.IntValue LENS_RANGE = BUILDER
            .comment("How far away (in blocks) a villager can be for the lens to show its trades.")
            .defineInRange("lensRange", 24, 3, 64);

    public static final ModConfigSpec.EnumValue<LensStyle> LENS_STYLE = BUILDER
            .comment("How much detail the lens shows per trade.")
            .defineEnum("lensStyle", LensStyle.FULL);

    public static final ModConfigSpec.IntValue LENS_MAX_ROWS = BUILDER
            .comment("Maximum number of trades shown in the lens before '+N more'.")
            .defineInRange("lensMaxRows", 8, 1, 20);

    public static final ModConfigSpec.EnumValue<LensPosition> LENS_POSITION = BUILDER
            .comment("Where the lens is placed. CUSTOM uses lensCustomX/lensCustomY.")
            .defineEnum("lensPosition", LensPosition.TOP_CENTER);

    public static final ModConfigSpec.DoubleValue LENS_CUSTOM_X = BUILDER
            .comment("Custom horizontal position: 0 = left edge, 1 = right edge (fraction of the free space).")
            .defineInRange("lensCustomX", 0.5, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue LENS_CUSTOM_Y = BUILDER
            .comment("Custom vertical position: 0 = top edge, 1 = bottom edge (fraction of the free space).")
            .defineInRange("lensCustomY", 0.0, 0.0, 1.0);

    public static final ModConfigSpec.EnumValue<LensSize> LENS_SIZE = BUILDER
            .comment("Lens size. DEFAULT follows the game's GUI scale; 1-5 force a GUI-scale-like size.")
            .defineEnum("lensSize", LensSize.DEFAULT);

    // ------------------------------------------------------------------ finder

    public static final ModConfigSpec.EnumValue<FinderView> FINDER_VIEW = BUILDER
            .comment("Finder view: one row per villager, or a catalog of every enchantment on offer.")
            .defineEnum("finderView", FinderView.VILLAGERS);

    public static final ModConfigSpec.ConfigValue<String> FINDER_PROFESSION = BUILDER
            .comment("Finder profession filter (profession id, or empty for all).")
            .define("finderProfession", "");

    public static final ModConfigSpec.EnumValue<FinderSort> FINDER_SORT = BUILDER
            .comment("Finder order when the server does not share trades.")
            .defineEnum("finderSort", FinderSort.DISTANCE);

    public static final ModConfigSpec.BooleanValue FINDER_SHOW_UNOPENED = BUILDER
            .comment("List villagers whose trades are not known yet (only when the server does not share trades).")
            .define("finderShowUnopened", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private TradeLensConfig() {
    }

    /** Amount of detail per trade row. */
    public enum LensStyle {
        /** Price icons → result icon and name. */
        FULL,
        /** Result icon and name only. */
        RESULTS,
        /** Result icons only, in a grid. */
        ICONS
    }

    /** Placement as fractions of the free screen space (0 = left/top, 1 = right/bottom). */
    public enum LensPosition {
        TOP_CENTER(0.5f, 0), TOP_LEFT(0, 0), TOP_RIGHT(1, 0), BOTTOM_LEFT(0, 1), BOTTOM_RIGHT(1, 1), CUSTOM(-1, -1);

        private final float x;
        private final float y;

        LensPosition(float x, float y) {
            this.x = x;
            this.y = y;
        }

        public float x() {
            return this == CUSTOM ? LENS_CUSTOM_X.get().floatValue() : x;
        }

        public float y() {
            return this == CUSTOM ? LENS_CUSTOM_Y.get().floatValue() : y;
        }
    }

    public enum LensSize {
        DEFAULT(0), SIZE_1(1), SIZE_2(2), SIZE_3(3), SIZE_4(4), SIZE_5(5);

        /** Equivalent GUI scale, or 0 to follow the game's. */
        public final int guiScale;

        LensSize(int guiScale) {
            this.guiScale = guiScale;
        }
    }

    public enum FinderView { VILLAGERS, ENCHANTMENTS }

    public enum FinderSort { DISTANCE, OPENED_FIRST, UNOPENED_FIRST }
}

package com.concerrox.modpackcore.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Mod configuration. Each fix or feature has a boolean toggle that can be
 * disabled independently in the in-game configuration screen.
 */
public final class ModpackCoreConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue AUTO_STOP_ENABLED;
    public static final ModConfigSpec.IntValue AUTO_STOP_IDLE_SECONDS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("auto_stop");
        AUTO_STOP_ENABLED = builder
            .comment("Stop the dedicated server automatically once no players have been online for a while")
            .define("enabled", true);
        AUTO_STOP_IDLE_SECONDS = builder
            .comment("Seconds without any online player before the server stops")
            .defineInRange("idle_seconds", 300, 1, 10000000);
        builder.pop();

        SPEC = builder.build();
    }

    private ModpackCoreConfig() {
    }
}

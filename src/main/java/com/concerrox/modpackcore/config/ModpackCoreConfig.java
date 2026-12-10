package com.concerrox.modpackcore.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Mod configuration. Each fix or feature has a boolean toggle that can be
 * disabled independently in the in-game configuration screen.
 */
public final class ModpackCoreConfig {
    public static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SPEC = builder.build();
    }

    private ModpackCoreConfig() {
    }
}

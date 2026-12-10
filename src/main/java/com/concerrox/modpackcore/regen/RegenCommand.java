package com.concerrox.modpackcore.regen;

import com.concerrox.modpackcore.ModpackCore;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * Registers {@code /modpack_core regen <radius>}. Chunks are regenerated one at
 * a time to keep the server responsive.
 */
public final class RegenCommand {
    private static final int MAX_RADIUS = 16;

    private RegenCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ModpackCore.MOD_ID)
            .then(Commands.literal("regen")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("radius", IntegerArgumentType.integer(0, MAX_RADIUS))
                    .executes(context -> regenerate(
                        context.getSource(), IntegerArgumentType.getInteger(context, "radius"))))));
    }

    private static int regenerate(CommandSourceStack source, int radius) {
        ServerLevel level = source.getLevel();
        ChunkPos center = new ChunkPos(BlockPos.containing(source.getPosition()));
        List<ChunkPos> targets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                targets.add(new ChunkPos(center.x + dx, center.z + dz));
            }
        }
        source.sendSuccess(() -> Component.translatable("modpack_core.command.regen.started", targets.size()), true);
        step(level, targets, 0, 0, source);
        return targets.size();
    }

    private static void step(ServerLevel level, List<ChunkPos> targets, int index, int done, CommandSourceStack source) {
        if (index >= targets.size()) {
            source.sendSuccess(
                () -> Component.translatable("modpack_core.command.regen.finished", done, targets.size()), true);
            return;
        }

        ChunkPos pos = targets.get(index);
        ChunkRegenerator.regenerate(level, pos).whenCompleteAsync((ok, error) -> {
            boolean success = Boolean.TRUE.equals(ok);
            int nextDone = success ? done + 1 : done;
            if (success) {
                source.sendSuccess(() -> Component.translatable(
                    "modpack_core.command.regen.progress", nextDone, targets.size(), pos.x, pos.z), false);
            } else {
                source.sendFailure(Component.translatable("modpack_core.command.regen.failed", pos.x, pos.z));
            }
            step(level, targets, index + 1, nextDone, source);
        }, level.getServer());
    }
}

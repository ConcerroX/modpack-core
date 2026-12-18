package com.concerrox.modpackcore.regen;

import com.concerrox.modpackcore.ModpackCore;
import com.concerrox.modpackcore.integration.C2MEChunkSystemIntegration;
import com.concerrox.modpackcore.integration.OpenPartiesAndClaimsIntegration;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * Registers the chunk regeneration commands:
 * <ul>
 *     <li>{@code /modpack_core regen <radius>} - square area around the command position</li>
 *     <li>{@code /modpack_core regen area <fromX> <fromZ> <toX> <toZ>} - chunk rectangle, inclusive</li>
 * </ul>
 * Chunks are regenerated one at a time to keep the server responsive.
 */
public final class RegenCommand {
    private RegenCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ModpackCore.MOD_ID)
            .then(Commands.literal("regen")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("radius", IntegerArgumentType.integer(0))
                    .executes(RegenCommand::runRadius))
                .then(Commands.literal("area")
                    .then(Commands.argument("fromX", IntegerArgumentType.integer())
                        .then(Commands.argument("fromZ", IntegerArgumentType.integer())
                            .then(Commands.argument("toX", IntegerArgumentType.integer())
                                .then(Commands.argument("toZ", IntegerArgumentType.integer())
                                    .executes(RegenCommand::runArea))))))));
    }

    private static int runRadius(CommandContext<CommandSourceStack> context) {
        int radius = IntegerArgumentType.getInteger(context, "radius");
        ChunkPos center = new ChunkPos(BlockPos.containing(context.getSource().getPosition()));
        List<ChunkPos> targets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                targets.add(new ChunkPos(center.x + dx, center.z + dz));
            }
        }
        return run(context.getSource(), targets);
    }

    private static int runArea(CommandContext<CommandSourceStack> context) {
        int fromX = IntegerArgumentType.getInteger(context, "fromX");
        int fromZ = IntegerArgumentType.getInteger(context, "fromZ");
        int toX = IntegerArgumentType.getInteger(context, "toX");
        int toZ = IntegerArgumentType.getInteger(context, "toZ");

        int minX = Math.min(fromX, toX);
        int maxX = Math.max(fromX, toX);
        int minZ = Math.min(fromZ, toZ);
        int maxZ = Math.max(fromZ, toZ);

        List<ChunkPos> targets = new ArrayList<>((maxX - minX + 1) * (maxZ - minZ + 1));
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                targets.add(new ChunkPos(x, z));
            }
        }
        return run(context.getSource(), targets);
    }

    private static int run(CommandSourceStack source, List<ChunkPos> targets) {
        ServerLevel level = source.getLevel();
        if (!C2MEChunkSystemIntegration.isActive(level.getChunkSource().chunkMap)) {
            source.sendSuccess(() -> Component.translatable("modpack_core.command.regen.started", targets.size()), true);
        }
        step(level, targets, 0, 0, source);
        return targets.size();
    }

    private static void step(ServerLevel level, List<ChunkPos> targets, int index, int done, CommandSourceStack source) {
        if (index >= targets.size()) {
            if (!C2MEChunkSystemIntegration.isActive(level.getChunkSource().chunkMap)) {
                source.sendSuccess(
                    () -> Component.translatable("modpack_core.command.regen.finished", done, targets.size()), true);
            }
            return;
        }

        ChunkPos pos = targets.get(index);

        // Regenerating a claimed chunk would destroy everything its owner built there.
        UUID claimOwner = OpenPartiesAndClaimsIntegration.getClaimOwner(
            level.getServer(), level.dimension().location(), pos);
        if (claimOwner != null) {
            source.sendFailure(Component.translatable("modpack_core.command.regen.claimed", pos.x, pos.z));
            level.getServer().execute(() -> step(level, targets, index + 1, done, source));
            return;
        }

        ChunkRegenerator.regenerate(level, pos).whenCompleteAsync((ok, error) -> {
            boolean success = Boolean.TRUE.equals(ok);
            int nextDone = success ? done + 1 : done;
            if (success) {
                String key = C2MEChunkSystemIntegration.isActive(level.getChunkSource().chunkMap)
                    ? "modpack_core.command.regen.marked"
                    : "modpack_core.command.regen.progress";
                source.sendSuccess(() -> Component.translatable(key, nextDone, targets.size(), pos.x, pos.z), false);
            } else {
                source.sendFailure(Component.translatable("modpack_core.command.regen.failed", pos.x, pos.z));
            }
            step(level, targets, index + 1, nextDone, source);
        }, level.getServer());
    }
}

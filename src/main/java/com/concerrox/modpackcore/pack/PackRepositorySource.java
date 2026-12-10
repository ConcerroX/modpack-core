package com.concerrox.modpackcore.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import org.slf4j.Logger;

/**
 * Scans a folder for packs and adds every pack it finds as a required pack, so
 * they are always enabled without changing the pack selection screen.
 * <p>
 * The optional ordering file controls the order the packs load in. Packs listed
 * there load after all other packs, in the listed order.
 */
public final class PackRepositorySource implements RepositorySource {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final PackSelectionConfig SELECTION_CONFIG = new PackSelectionConfig(true, Pack.Position.TOP, false);
    private static final PackSource PACK_SOURCE = PackSource.create(UnaryOperator.identity(), true);

    private final Path folder;
    private final PackType packType;
    private final Path orderingFile;
    private final List<String> orderedPackNames = new ArrayList<>();

    public PackRepositorySource(Path folder, PackType packType, Path orderingFile) {
        this.folder = folder;
        this.packType = packType;
        this.orderingFile = orderingFile;
    }

    /**
     * Names of the packs that are listed in the ordering file and actually
     * exist on disk, in the order they should load in.
     */
    public List<String> getOrderedPackNames() {
        return this.orderedPackNames;
    }

    @Override
    public void loadPacks(Consumer<Pack> packAdder) {
        this.orderedPackNames.clear();

        try {
            Files.createDirectories(this.folder);
        } catch (IOException e) {
            LOGGER.error("Unable to create pack folder {}", this.folder, e);
            return;
        }

        List<Path> found = this.findPacks();
        List<String> requestedOrder = this.readOrdering();

        List<Path> ordered = new ArrayList<>();
        List<Path> unordered = new ArrayList<>(found);
        for (String name : requestedOrder) {
            Iterator<Path> iterator = unordered.iterator();
            boolean matched = false;
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (path.getFileName().toString().equals(name)) {
                    ordered.add(path);
                    iterator.remove();
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                LOGGER.warn("Pack '{}' listed in {} was not found, skipping it", name, this.orderingFile.getFileName());
            }
        }

        ordered.forEach(path -> this.orderedPackNames.add(path.getFileName().toString()));
        ordered.addAll(unordered);

        for (Path path : ordered) {
            Pack pack = this.createPack(path);
            if (pack != null) {
                packAdder.accept(pack);
            }
        }
    }

    private List<Path> findPacks() {
        try (Stream<Path> entries = Files.list(this.folder)) {
            return entries.filter(PackRepositorySource::isPack).toList();
        } catch (IOException e) {
            LOGGER.error("Unable to list packs in {}", this.folder, e);
            return List.of();
        }
    }

    private static boolean isPack(Path path) {
        if (Files.isDirectory(path)) {
            return Files.isRegularFile(path.resolve("pack.mcmeta"));
        }
        return Files.isRegularFile(path) && path.getFileName().toString().endsWith(".zip");
    }

    private Pack createPack(Path path) {
        String name = path.getFileName().toString();
        PackLocationInfo location = new PackLocationInfo(name, Component.literal(name), PACK_SOURCE, Optional.empty());
        Pack.ResourcesSupplier resources = Files.isDirectory(path)
            ? new PathPackResources.PathResourcesSupplier(path)
            : new FilePackResources.FileResourcesSupplier(path);
        return Pack.readMetaAndCreate(location, resources, this.packType, SELECTION_CONFIG);
    }

    private List<String> readOrdering() {
        if (!Files.isRegularFile(this.orderingFile)) {
            this.writeDefaultOrdering();
            return List.of();
        }

        try (Reader reader = Files.newBufferedReader(this.orderingFile, StandardCharsets.UTF_8)) {
            PackOrdering ordering = GSON.fromJson(reader, PackOrdering.class);
            if (ordering == null || ordering.loadOrder == null) {
                LOGGER.warn("Ordering file {} has no 'loadOrder' entry, ignoring the pack order", this.orderingFile);
                return List.of();
            }
            return ordering.loadOrder;
        } catch (IOException | JsonSyntaxException e) {
            LOGGER.error("Unable to read pack ordering file {}", this.orderingFile, e);
            return List.of();
        }
    }

    private void writeDefaultOrdering() {
        try (Writer writer = Files.newBufferedWriter(this.orderingFile, StandardCharsets.UTF_8)) {
            GSON.toJson(new PackOrdering(List.of()), writer);
        } catch (IOException e) {
            LOGGER.error("Unable to create pack ordering file {}", this.orderingFile, e);
        }
    }

    private static final class PackOrdering {
        @SerializedName("loadOrder")
        private List<String> loadOrder;

        private PackOrdering(List<String> loadOrder) {
            this.loadOrder = loadOrder;
        }
    }
}

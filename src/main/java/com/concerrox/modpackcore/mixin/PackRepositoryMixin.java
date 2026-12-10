package com.concerrox.modpackcore.mixin;

import com.concerrox.modpackcore.pack.PackRepositorySource;
import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla keeps packs in a sorted map, so a custom load order cannot survive
 * the round trip through {@code rebuildSelected}. Put the packs that are listed
 * in the ordering file back at the end of the selected list, in that order.
 */
@Mixin(PackRepository.class)
public abstract class PackRepositoryMixin {

    @Shadow
    @Final
    private Set<RepositorySource> sources;

    @Shadow
    private Map<String, Pack> available;

    @Inject(method = "rebuildSelected", at = @At("RETURN"), cancellable = true)
    private void modpackcore$applyLoadOrder(Collection<String> ids, CallbackInfoReturnable<List<Pack>> cir) {
        List<String> order = this.sources.stream()
            .filter(PackRepositorySource.class::isInstance)
            .map(source -> ((PackRepositorySource) source).getOrderedPackNames())
            .filter(names -> !names.isEmpty())
            .findFirst()
            .orElse(null);
        if (order == null) {
            return;
        }

        List<Pack> ordered = order.stream().map(this.available::get).filter(Objects::nonNull).toList();
        if (ordered.isEmpty()) {
            return;
        }

        List<Pack> selected = new ArrayList<>(cir.getReturnValue());
        selected.removeAll(ordered);
        for (Pack pack : ordered) {
            if (pack.isRequired() && !selected.contains(pack)) {
                pack.getDefaultPosition().insert(selected, pack, Pack::selectionConfig, false);
            }
        }
        cir.setReturnValue(ImmutableList.copyOf(selected));
    }
}

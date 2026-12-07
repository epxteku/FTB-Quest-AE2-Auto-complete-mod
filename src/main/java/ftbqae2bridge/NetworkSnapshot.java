package ftbqae2bridge;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import dev.ftb.mods.ftbquests.integration.item_filtering.ItemMatchingSystem;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A read-only copy of the item contents of one or more grids, indexed by {@link Item}.
 * Built from AE2's per-tick cached inventory (no storage is touched).
 */
public final class NetworkSnapshot {
    public record Entry(AEItemKey key, long amount) {
    }

    private final Map<Item, List<Entry>> byItem = new HashMap<>();
    private final List<Entry> all = new ArrayList<>();
    private FilterIndex.Sums filterSums;

    public NetworkSnapshot(Collection<IGrid> grids) {
        for (IGrid grid : grids) {
            var storage = grid.getStorageService();
            if (storage == null) {
                continue;
            }
            for (Object2LongMap.Entry<AEKey> e : storage.getCachedInventory()) {
                if (e.getKey() instanceof AEItemKey itemKey && e.getLongValue() > 0) {
                    add(new Entry(itemKey, e.getLongValue()));
                }
            }
        }
    }

    private NetworkSnapshot() {
    }

    /** For tests / benchmarks: a snapshot with arbitrary contents. */
    public static NetworkSnapshot ofEntries(Collection<Entry> entries) {
        NetworkSnapshot s = new NetworkSnapshot();
        entries.forEach(s::add);
        return s;
    }

    private void add(Entry entry) {
        all.add(entry);
        byItem.computeIfAbsent(entry.key().getItem(), k -> new ArrayList<>()).add(entry);
    }

    public boolean isEmpty() {
        return all.isEmpty();
    }

    public int distinctKeys() {
        return all.size();
    }

    /**
     * Number of items in the snapshot accepted by the task's own filter ({@link ItemTask#test}), so exact item,
     * NBT matching, tags and Item Filters all behave exactly as FTB Quests defines them. Capped at {@code cap}.
     * <p>
     * Generic filter tasks go through {@link FilterIndex}; until it has evaluated every item type of a (new, big)
     * network the result can be lower than the true count - never higher.
     */
    public long count(ItemTask task, long cap) {
        ItemStack filter = task.getItemStack();
        if (!ItemMatchingSystem.INSTANCE.isItemFilter(filter)) {
            return sumTested(task, byItem.getOrDefault(filter.getItem(), List.of()), 0, cap);
        }

        FilterIndex index = FilterIndex.INSTANCE;
        TagKey<Item> tag = index.tagOf(task);
        if (tag != null) {
            long total = 0;
            for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
                total = sumTested(task, byItem.getOrDefault(holder.value(), List.of()), total, cap);
                if (total >= cap) {
                    return cap;
                }
            }
            return total;
        }

        int slot = index.slotOf(task);
        if (slot >= 0) {
            if (filterSums == null) {
                filterSums = index.computeSums(all);
            }
            return Math.min(cap, filterSums.perSlot()[slot]);
        }

        // unknown to the index (should not happen): brute force
        return sumTested(task, all, 0, cap);
    }

    /** False if some item types were not evaluated for generic filter tasks yet (time budget). */
    public boolean filterCountsComplete() {
        return filterSums == null || filterSums.complete();
    }

    private static long sumTested(ItemTask task, Collection<Entry> candidates, long start, long cap) {
        long total = start;
        for (Entry entry : candidates) {
            if (task.test(entry.key().getReadOnlyStack())) {
                total += entry.amount();
                if (total >= cap || total < 0) {
                    return cap;
                }
            }
        }
        return total;
    }

    /** Reference implementation for tests: test every entry. */
    public long countBruteForce(ItemTask task, long cap) {
        return sumTested(task, all, 0, cap);
    }
}

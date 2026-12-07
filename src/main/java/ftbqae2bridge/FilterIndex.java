package ftbqae2bridge;

import appeng.api.stacks.AEItemKey;
import dev.ftb.mods.ftbquests.integration.item_filtering.ItemMatchingSystem;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Makes "filter" item tasks (Item Filters items such as or / and / not / id_regex, FTB Filter System, ...) cheap.
 * <p>
 * Testing every filter task against every item type in a big network is expensive (measured: ~1.1 s for the
 * Monifactory quest book against 26k item types). Instead the result of each filter for each AE2 item key is cached
 * here (a filter's verdict for a given item+NBT never changes until tags or quests are reloaded), and new keys are
 * evaluated within a small time budget per scan. Keys not evaluated yet are simply not counted in that scan; they
 * will be on a later one. Because progress is only ever raised, a temporarily low count is harmless.
 * <p>
 * Top-level {@code itemfilters:tag} filters ({@code stack.is(tag)} in Item Filters) don't need the cache at all:
 * their candidates come straight from the item tag and are then confirmed with the task's own test.
 * <p>
 * Server thread only.
 */
public final class FilterIndex {
    public static final FilterIndex INSTANCE = new FilterIndex();

    /** Max time spent evaluating not-yet-cached keys per scan. */
    static final long BUDGET_NANOS = 4_000_000L;
    private static final int MAX_CACHED_KEYS = 250_000;
    private static final BitSet NONE = new BitSet(0);
    private static final ResourceLocation ITEMFILTERS_TAG = new ResourceLocation("itemfilters", "tag");

    /** FTB Quests rebuilds this list whenever quests are reloaded/edited; we rebuild our index when it changes. */
    private List<Task> indexedFrom;
    /** one representative task per distinct filter stack (the verdict only depends on the filter stack) */
    private final List<ItemTask> distinctFilters = new ArrayList<>();
    private final Map<ItemTask, Integer> filterSlot = new IdentityHashMap<>();
    private final Map<ItemTask, TagKey<Item>> tagFilters = new IdentityHashMap<>();
    private final Map<AEItemKey, BitSet> verdicts = new HashMap<>();

    private FilterIndex() {
    }

    public void clear() {
        indexedFrom = null;
        distinctFilters.clear();
        filterSlot.clear();
        tagFilters.clear();
        verdicts.clear();
    }

    public int cachedKeys() {
        return verdicts.size();
    }

    public void ensureIndexed(ServerQuestFile file) {
        List<Task> source = file.getSubmitTasks();
        if (source == indexedFrom) {
            return;
        }
        clear();
        indexedFrom = source;
        for (Task task : source) {
            if (!(task instanceof ItemTask itemTask)) {
                continue;
            }
            ItemStack filter = itemTask.getItemStack();
            if (filter.isEmpty() || !ItemMatchingSystem.INSTANCE.isItemFilter(filter)) {
                continue;
            }
            TagKey<Item> tag = simpleItemFiltersTag(filter);
            if (tag != null) {
                tagFilters.put(itemTask, tag);
                continue;
            }
            int slot = -1;
            for (int i = 0; i < distinctFilters.size(); i++) {
                if (ItemStack.isSameItemSameTags(distinctFilters.get(i).getItemStack(), filter)) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) {
                slot = distinctFilters.size();
                distinctFilters.add(itemTask);
            }
            filterSlot.put(itemTask, slot);
        }
    }

    /** The tag of a plain top-level Item Filters tag filter, or null for anything else. */
    @Nullable
    private static TagKey<Item> simpleItemFiltersTag(ItemStack filter) {
        if (!ITEMFILTERS_TAG.equals(ForgeRegistries.ITEMS.getKey(filter.getItem()))) {
            return null;
        }
        CompoundTag nbt = filter.getTag();
        if (nbt == null || !nbt.contains("value", 8)) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(nbt.getString("value"));
        return id == null ? null : TagKey.create(Registries.ITEM, id);
    }

    @Nullable
    TagKey<Item> tagOf(ItemTask task) {
        return tagFilters.get(task);
    }

    /** -1 if the task is not a generic (cached) filter task. */
    int slotOf(ItemTask task) {
        Integer s = filterSlot.get(task);
        return s == null ? -1 : s;
    }

    /**
     * Sums, per distinct generic filter, the amounts of all snapshot entries it matches. Evaluates uncached keys until
     * the time budget is used up.
     *
     * @return per-slot sums, and whether every key was evaluated
     */
    Sums computeSums(List<NetworkSnapshot.Entry> entries) {
        long[] sums = new long[distinctFilters.size()];
        if (sums.length == 0) {
            return new Sums(sums, true);
        }
        if (verdicts.size() > MAX_CACHED_KEYS) {
            verdicts.clear();
        }
        long deadline = System.nanoTime() + BUDGET_NANOS;
        boolean complete = true;
        for (NetworkSnapshot.Entry entry : entries) {
            BitSet bits = verdicts.get(entry.key());
            if (bits == null) {
                if (System.nanoTime() > deadline) {
                    complete = false;
                    continue;
                }
                bits = evaluate(entry.key());
                verdicts.put(entry.key(), bits);
            }
            for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
                long s = sums[i] + entry.amount();
                sums[i] = s < 0 ? Long.MAX_VALUE : s;
            }
        }
        return new Sums(sums, complete);
    }

    private BitSet evaluate(AEItemKey key) {
        ItemStack stack = key.getReadOnlyStack();
        BitSet bits = null;
        for (int i = 0; i < distinctFilters.size(); i++) {
            if (distinctFilters.get(i).test(stack)) {
                if (bits == null) {
                    bits = new BitSet(distinctFilters.size());
                }
                bits.set(i);
            }
        }
        return bits == null ? NONE : bits;
    }

    record Sums(long[] perSlot, boolean complete) {
    }
}

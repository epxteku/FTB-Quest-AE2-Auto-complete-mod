package ftbqae2bridge.selftest;

import appeng.api.config.Actionable;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import appeng.parts.AEBasePart;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import appeng.api.implementations.blockentities.IWirelessAccessPoint;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.orientation.BlockOrientation;
import appeng.api.orientation.RelativeSide;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.mojang.logging.LogUtils;
import ftbqae2bridge.BridgeConfig;
import ftbqae2bridge.FilterIndex;
import ftbqae2bridge.NetworkSnapshot;
import ftbqae2bridge.NetworkFinder;
import ftbqae2bridge.QuestScanner;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbquests.integration.item_filtering.ItemMatchingSystem;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import top.theillusivec4.curios.api.CuriosApi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Headless end-to-end test of the bridge. Only active with -Dftbqae2bridge.selftest=true and the
 * "Bridge selftest" quest chapter from selftest-data/ installed. Never install this on a real server:
 * it places blocks and spawns a fake player in the overworld.
 */
@Mod("ftbqae2bridge_selftest")
public class SelfTestMod {
    private static final Logger LOG = LogUtils.getLogger();

    private static final long T_IRON = id("1000000000000011");
    private static final long T_GOLD = id("1000000000000012");
    private static final long T_DIAMOND_CONSUME = id("1000000000000013");
    private static final long T_EMERALD_CRAFT = id("1000000000000014");
    private static final long T_COPPER_TAG = id("1000000000000015");
    private static final long T_REDSTONE = id("1000000000000016");
    private static final long T_LAPIS = id("1000000000000017");
    private static final long T_COAL = id("1000000000000018");
    private static final long T_PAPER_NBT = id("1000000000000019");
    private static final long T_STICK_SEQ1 = id("100000000000001B");
    private static final long T_BRICK_SEQ2 = id("100000000000001A");
    private static final long T_FLINT = id("100000000000001C");
    private static final long T_QUARTZ = id("100000000000001D");
    private static final long T_SLIME = id("100000000000001E");
    private static final long T_FEATHER = id("100000000000001F");
    private static final long T_BONE = id("1000000000000021");

    private final List<String> results = new ArrayList<>();
    private int passed, failed, skipped;

    private MinecraftServer server;
    private ServerLevel level;
    private BlockPos wapPos;
    private BlockPos home;
    private ServerPlayer player;
    private IGrid grid;
    private int tick = -1;
    private int step = 0;
    private int waitUntil = 0;
    private ItemStack universal = ItemStack.EMPTY;
    private BlockPos drivePos;
    private IPart terminal;
    private ServerPlayer player2;

    public SelfTestMod() {
        if (Boolean.getBoolean("ftbqae2bridge.selftest")) {
            LOG.warn("[SELFTEST] ftbqae2bridge self-test ENABLED - this world will be modified");
            MinecraftForge.EVENT_BUS.addListener(this::onStarted);
            MinecraftForge.EVENT_BUS.addListener(this::onTick);
        }
    }

    private static long id(String hex) {
        return Long.parseUnsignedLong(hex, 16);
    }

    private void onStarted(ServerStartedEvent e) {
        server = e.getServer();
        level = server.overworld();
        tick = 0;
    }

    private void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || tick < 0) {
            return;
        }
        tick++;
        if (tick < waitUntil) {
            return;
        }
        try {
            runStep();
        } catch (Throwable t) {
            LOG.error("[SELFTEST] step {} threw", step, t);
            fail("step " + step + " threw " + t);
            finish();
        }
    }

    private void waitTicks(int n) {
        waitUntil = tick + n;
    }

    private void runStep() {
        switch (step++) {
            case 0 -> {
                buildNetwork();
                waitTicks(20);
            }
            case 1 -> {
                player = MockPlayer.create(level, home);
                LOG.info("[SELFTEST] mock player {} placed at {}", player.getGameProfile().getName(), home);
                waitTicks(40);
            }
            case 2 -> {
                checkPreconditions();
                // network contents
                insert(Items.IRON_INGOT, 64);
                insert(Items.GOLD_INGOT, 20);
                insert(Items.DIAMOND, 10);
                insert(Items.EMERALD, 5);
                insert(Items.COPPER_INGOT, 16);
                insert(Items.PAPER, 5);
                insert(Items.BRICK, 3);
                player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 10));
                waitTicks(5); // let AE2 refresh its cached inventory
            }
            case 3 -> {
                QuestScanner.Result r = QuestScanner.scan(player);
                check("no terminal -> no network reachable", r.networks() == 0, "networks=" + r.networks());
                expect("no terminal -> iron not counted", T_IRON, 0);

                player.getInventory().add(linked(item("ae2", "wireless_terminal")));
                r = QuestScanner.scan(player);
                check("AE2 wireless terminal in range -> 1 network", r.networks() == 1, "networks=" + r.networks());
                expect("64 iron in ME drive completes 64-iron task", T_IRON, 64);
                checkCompleted("iron task marked completed", T_IRON);
                expect("20 gold in network + 10 in inventory = 30/50", T_GOLD, 30);
                expect("consuming task untouched", T_DIAMOND_CONSUME, 0);
                check("consuming task: network diamonds not extracted", count(Items.DIAMOND) == 10, "diamonds=" + count(Items.DIAMOND));
                expect("only-from-crafting task untouched", T_EMERALD_CRAFT, 0);
                if (ModList.get().isLoaded("itemfilters") && ModList.get().isLoaded("ftbxmodcompat")) {
                    expect("itemfilters tag filter (forge:ingots/copper) counts network copper", T_COPPER_TAG, 16);
                } else {
                    skip("itemfilters tag filter", "Item Filters / FTB XMod Compat not installed");
                }
                expect("match_nbt task ignores plain paper", T_PAPER_NBT, 0);
                expect("sequential quest: first task not done -> second (brick) blocked", T_BRICK_SEQ2, 0);
                expect("sequential quest: stick task (none anywhere) 0", T_STICK_SEQ1, 0);

                ItemStack ticket = new ItemStack(Items.PAPER, 2);
                ticket.getOrCreateTagElement("display").put("Name", StringTag.valueOf("{\"text\":\"Ticket\"}"));
                insert(AEItemKey.of(ticket), 2);
                waitTicks(5);
            }
            case 4 -> {
                QuestScanner.scan(player);
                expect("match_nbt task counts the 2 NBT-matching papers", T_PAPER_NBT, 2);

                // out of range: 100 blocks away from the only WAP (range 16 without boosters).
                // Wait longer than the scan interval so the periodic timer also gets a chance (and must not count).
                player.teleportTo(level, home.getX() + 100.5, home.getY(), home.getZ() + 0.5, 0, 0);
                insert(Items.REDSTONE, 8);
                waitTicks(BridgeConfig.SCAN_INTERVAL_TICKS.get() + 20);
            }
            case 5 -> {
                QuestScanner.Result r = QuestScanner.scan(player);
                check("out of WAP range -> no network", r.networks() == 0, "networks=" + r.networks());
                expect("out of WAP range -> redstone not counted", T_REDSTONE, 0);

                player.teleportTo(level, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0, 0);
                QuestScanner.scan(player);
                expect("back in range -> redstone counted", T_REDSTONE, 8);

                // periodic timer (no manual scan): default interval 100 ticks
                insert(Items.COAL, 3);
                waitTicks(BridgeConfig.SCAN_INTERVAL_TICKS.get() + 20);
            }
            case 6 -> {
                expect("periodic scan picked up coal without manual check", T_COAL, 3);

                // ae2wtlib universal terminal instead of the AE2 one
                removeTerminals();
                if (ModList.get().isLoaded("ae2wtlib")) {
                    universal = linked(item("ae2wtlib", "wireless_universal_terminal"));
                    universal.getOrCreateTag().putBoolean("crafting", true);
                    player.getInventory().add(universal.copy());
                    insert(Items.LAPIS_LAZULI, 4);
                    waitTicks(5);
                } else {
                    skip("ae2wtlib universal terminal", "ae2wtlib not installed");
                    step = 8;
                }
            }
            case 7 -> {
                QuestScanner.Result r = QuestScanner.scan(player);
                check("ae2wtlib universal terminal -> 1 network", r.networks() == 1, "networks=" + r.networks());
                expect("ae2wtlib universal terminal counts lapis", T_LAPIS, 4);
            }
            case 8 -> {
                // Curios slot
                removeTerminals();
                boolean placed = false;
                if (ModList.get().isLoaded("curios") && !universal.isEmpty()) {
                    placed = CuriosApi.getCuriosInventory(player).map(h -> {
                        var equipped = h.getEquippedCurios();
                        for (int i = 0; i < equipped.getSlots(); i++) {
                            if (equipped.getStackInSlot(i).isEmpty()) {
                                equipped.setStackInSlot(i, universal.copy());
                                return true;
                            }
                        }
                        return false;
                    }).orElse(false);
                }
                if (placed) {
                    insert(Items.FLINT, 6);
                    waitTicks(5);
                } else {
                    skip("terminal in Curios slot", "no free curios slot for a terminal");
                    step = 10;
                }
            }
            case 9 -> {
                QuestScanner.Result r = QuestScanner.scan(player);
                check("terminal in Curios slot -> 1 network", r.networks() == 1, "networks=" + r.networks());
                expect("terminal in Curios slot counts flint", T_FLINT, 6);
            }
            case 10 -> {
                // requireWirelessRange=false lets a far-away linked terminal count
                removeTerminals();
                player.getInventory().add(linked(item("ae2", "wireless_terminal")));
                insert(Items.QUARTZ, 7);
                player.teleportTo(level, home.getX() + 300.5, home.getY(), home.getZ() + 0.5, 0, 0);
                waitTicks(5);
            }
            case 11 -> {
                QuestScanner.scan(player);
                expect("far away with requireWirelessRange=true -> quartz not counted", T_QUARTZ, 0);
                BridgeConfig.REQUIRE_WIRELESS_RANGE.set(false);
                try {
                    QuestScanner.Result r = QuestScanner.scan(player);
                    check("requireWirelessRange=false -> network reachable from afar", r.networks() == 1, "networks=" + r.networks());
                    expect("requireWirelessRange=false -> quartz counted", T_QUARTZ, 7);
                } finally {
                    BridgeConfig.REQUIRE_WIRELESS_RANGE.set(true);
                }
                // final sanity: nothing was lowered and AE2 contents unchanged
                expect("iron still complete", T_IRON, 64);
                check("network iron untouched (read-only)", count(Items.IRON_INGOT) == 64, "iron=" + count(Items.IRON_INGOT));
                // --- open ME terminal path, in a 2-player FTB party, without any wireless terminal ---
                removeTerminals();
                player.teleportTo(level, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0, 0);
                // a glass cable on top of the drive, with an ME Terminal on its west face (as a player would build it)
                PartHelper.setPart(level, drivePos.above(), null, player, (IPartItem<?>) item("ae2", "fluix_glass_cable"));
                terminal = PartHelper.setPart(level, drivePos.above(), Direction.WEST, player,
                        (IPartItem<?>) item("ae2", "terminal"));
                check("ME terminal part placed on the drive", terminal != null, "setPart returned null");
                player2 = MockPlayer.create(level, home.relative(Direction.EAST), "bridge_selftest2");
                waitTicks(20);
            }
            case 12 -> {
                var manager = FTBTeamsAPI.api().getManager();
                Team party;
                try {
                    party = manager.createPartyTeam(player, "Bridge Party", "", Color4I.WHITE);
                    ((PartyTeam) party).invite(player, List.of(player2.getGameProfile()));
                    ((PartyTeam) party).join(player2);
                } catch (CommandSyntaxException ex) {
                    throw new IllegalStateException("party setup failed: " + ex.getMessage(), ex);
                }
                waitTicks(10);
            }
            case 13 -> {
                var manager = FTBTeamsAPI.api().getManager();
                var t1 = manager.getTeamForPlayer(player).orElse(null);
                var t2 = manager.getTeamForPlayer(player2).orElse(null);
                check("both mock players are in the same FTB party", t1 != null && t1 == t2 && t1.isPartyTeam(),
                        "team1=" + t1 + " team2=" + t2);
                expect("party inherited creator's progress (iron)", T_IRON, 64);
                var tnode = terminal.getGridNode();
                LOG.info("[SELFTEST] terminal node={} active={} powered={} grid==network:{}", tnode,
                        tnode != null && tnode.isActive(), tnode != null && tnode.isPowered(), tnode != null && tnode.getGrid() == grid);
                check("ME terminal part is online on the test network", tnode != null && tnode.isActive() && tnode.getGrid() == grid,
                        "node=" + tnode);
                // isolate the "on open" trigger from the periodic timer
                BridgeConfig.SCAN_INTERVAL_TICKS.set(12000);
                insert(Items.SLIME_BALL, 9);
                waitTicks(5);
            }
            case 14 -> {
                QuestScanner.Result r = QuestScanner.scan(player2);
                check("no wireless terminal, no menu open -> no network", r.networks() == 0, "networks=" + r.networks());
                expect("no menu open -> slime not counted", T_SLIME, 0);
                boolean opened = MenuOpener.open(MEStorageMenu.TYPE, player2, MenuLocators.forPart((AEBasePart) terminal));
                check("player 2 opened the ME terminal menu", opened && player2.containerMenu instanceof MEStorageMenu,
                        "menu=" + player2.containerMenu);
                waitTicks(3);
            }
            case 15 -> {
                LOG.info("[SELFTEST] open menu {} target {} -> grid {}", player2.containerMenu,
                        player2.containerMenu instanceof appeng.menu.AEBaseMenu m ? m.getTarget() : null,
                        NetworkFinder.gridOfOpenMenu(player2));
                expect("opening an ME terminal immediately counts its network (party progress)", T_SLIME, 9);
                check("party member 1 sees the same progress", teamDataOf(player).getProgress(task(T_SLIME)) == 9,
                        "p1 progress=" + teamDataOf(player).getProgress(task(T_SLIME)));
                BridgeConfig.SCAN_INTERVAL_TICKS.set(100);
                insert(Items.FEATHER, 4);
                waitTicks(BridgeConfig.SCAN_INTERVAL_TICKS.get() + 20);
            }
            case 16 -> {
                check("terminal menu still open", player2.containerMenu instanceof MEStorageMenu, "menu=" + player2.containerMenu);
                expect("periodic scan counts the open terminal's network", T_FEATHER, 4);
                player2.closeContainer();
                insert(Items.BONE, 5);
                waitTicks(BridgeConfig.SCAN_INTERVAL_TICKS.get() + 20);
            }
            case 17 -> {
                expect("after closing the terminal -> bone not counted", T_BONE, 0);
                QuestScanner.Result r = QuestScanner.scan(player2);
                check("after closing the terminal -> no network", r.networks() == 0, "networks=" + r.networks());
                benchmark();
                finish();
            }
            default -> {
            }
        }
    }

    /**
     * Worst case cost of scans: every open item task of the loaded quest book (the mock player has little progress)
     * against a synthetic network holding one stack of EVERY registered item, starting with a cold filter cache.
     * Also checks the optimised counts against brute force (testing every task against every item).
     */
    private void benchmark() {
        List<NetworkSnapshot.Entry> entries = new ArrayList<>();
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            if (item != Items.AIR) {
                entries.add(new NetworkSnapshot.Entry(AEItemKey.of(item), 64));
            }
        }
        TeamData data = teamData();
        FilterIndex.INSTANCE.clear();
        List<ItemTask> candidates = QuestScanner.collectCandidates(ServerQuestFile.INSTANCE, data);
        long filterTasks = candidates.stream().filter(t -> ItemMatchingSystem.INSTANCE.isItemFilter(t.getItemStack())).count();

        long worstNs = 0;
        long lastNs = 0;
        int scans = 0;
        NetworkSnapshot snap;
        do {
            long t0 = System.nanoTime();
            snap = NetworkSnapshot.ofEntries(entries);  // a real scan builds a fresh snapshot every time
            List<ItemTask> c = QuestScanner.collectCandidates(ServerQuestFile.INSTANCE, data);
            for (ItemTask t : c) {
                snap.count(t, t.getMaxProgress());
            }
            lastNs = System.nanoTime() - t0;
            worstNs = Math.max(worstNs, lastNs);
            scans++;
        } while (!snap.filterCountsComplete() && scans < 5000);

        int mismatches = 0;
        long bruteT0 = System.nanoTime();
        for (ItemTask t : candidates) {
            long fast = snap.count(t, t.getMaxProgress());
            long slow = snap.countBruteForce(t, t.getMaxProgress());
            if (fast != slow) {
                if (mismatches++ < 5) {
                    LOG.error("[SELFTEST] mismatch task {} ({}): optimised {} vs brute force {}", t, t.getItemStack(), fast, slow);
                }
            }
        }
        long bruteNs = System.nanoTime() - bruteT0;

        String line = String.format("BENCH %d network item types, %d candidate tasks (%d filter tasks): worst scan %.1f ms, "
                        + "warm scan %.1f ms, %d scans to warm the filter cache (%d keys cached); brute force would take %.0f ms per scan",
                entries.size(), candidates.size(), filterTasks, worstNs / 1e6, lastNs / 1e6, scans,
                FilterIndex.INSTANCE.cachedKeys(), bruteNs / 1e6);
        LOG.info("[SELFTEST] {}", line);
        results.add("INFO  " + line);
        check("optimised counts == brute force for all " + candidates.size() + " candidate tasks", mismatches == 0, mismatches + " mismatches");
        check("worst-case scan under 50 ms (one tick)", worstNs < 50_000_000L, String.format("took %.1f ms", worstNs / 1e6));
        check("warm scan under 10 ms", lastNs < 10_000_000L, String.format("took %.1f ms", lastNs / 1e6));
    }

    // ---------------------------------------------------------------- setup

    private void buildNetwork() {
        BlockPos spawn = level.getSharedSpawnPos();
        int y = Math.min(spawn.getY() + 40, level.getMaxBuildHeight() - 10);
        wapPos = new BlockPos(spawn.getX(), y, spawn.getZ());
        level.setChunkForced(wapPos.getX() >> 4, wapPos.getZ() >> 4, true);

        level.setBlockAndUpdate(wapPos, block("ae2", "wireless_access_point").defaultBlockState());
        Direction back = BlockOrientation.get(level.getBlockState(wapPos)).getSide(RelativeSide.BACK);
        BlockPos cellPos = wapPos.relative(back);
        level.setBlockAndUpdate(cellPos, block("ae2", "creative_energy_cell").defaultBlockState());
        drivePos = cellPos.above();
        level.setBlockAndUpdate(drivePos, block("ae2", "drive").defaultBlockState());
        if (!(level.getBlockEntity(drivePos) instanceof DriveBlockEntity drive)) {
            throw new IllegalStateException("drive block entity missing");
        }
        drive.getInternalInventory().setItemDirect(0, new ItemStack(item("ae2", "item_storage_cell_64k")));
        home = wapPos.relative(back.getOpposite(), 3).relative(Direction.UP, 0);
        LOG.info("[SELFTEST] built WAP at {} (back={}), cell {}, drive {}", wapPos, back, cellPos, drivePos);
    }

    private void checkPreconditions() {
        if (!(level.getBlockEntity(wapPos) instanceof IWirelessAccessPoint wap)) {
            throw new IllegalStateException("no WAP block entity");
        }
        grid = wap.getGrid();
        check("AE2 grid formed", grid != null, "grid=null");
        check("WAP active (powered + channel)", wap.isActive(), "inactive");
        TeamData data = teamData();
        check("FTB Quests team data exists for mock player", data != null, "no team data");
        check("selftest quest chapter loaded", ServerQuestFile.INSTANCE.getTask(T_IRON) != null, "task missing - copy selftest-data first");
        if (grid == null || data == null || ServerQuestFile.INSTANCE.getTask(T_IRON) == null) {
            throw new IllegalStateException("preconditions failed");
        }
    }

    private ItemStack linked(Item terminal) {
        ItemStack stack = new ItemStack(terminal);
        WirelessTerminalItem.LINKABLE_HANDLER.link(stack, GlobalPos.of(level.dimension(), wapPos));
        return stack;
    }

    private void removeTerminals() {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).getItem() instanceof WirelessTerminalItem) {
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        if (ModList.get().isLoaded("curios")) {
            CuriosApi.getCuriosInventory(player).ifPresent(h -> {
                var equipped = h.getEquippedCurios();
                for (int i = 0; i < equipped.getSlots(); i++) {
                    if (equipped.getStackInSlot(i).getItem() instanceof WirelessTerminalItem) {
                        equipped.setStackInSlot(i, ItemStack.EMPTY);
                    }
                }
            });
        }
    }

    private void insert(ItemLike item, long amount) {
        insert(AEItemKey.of(item), amount);
    }

    private void insert(AEItemKey key, long amount) {
        long inserted = grid.getStorageService().getInventory().insert(key, amount, Actionable.MODULATE, IActionSource.empty());
        if (inserted != amount) {
            throw new IllegalStateException("could only insert " + inserted + "/" + amount + " " + key);
        }
    }

    private long count(ItemLike item) {
        return grid.getStorageService().getInventory().getAvailableStacks().get(AEItemKey.of(item));
    }

    private static Block block(String ns, String path) {
        Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ns, path));
        if (b == null || b == net.minecraft.world.level.block.Blocks.AIR) {
            throw new IllegalStateException("missing block " + ns + ":" + path);
        }
        return b;
    }

    private static Item item(String ns, String path) {
        Item i = ForgeRegistries.ITEMS.getValue(new ResourceLocation(ns, path));
        if (i == null || i == Items.AIR) {
            throw new IllegalStateException("missing item " + ns + ":" + path);
        }
        return i;
    }

    private TeamData teamData() {
        return teamDataOf(player2 != null ? player2 : player);
    }

    private static TeamData teamDataOf(ServerPlayer p) {
        return FTBTeamsAPI.api().getManager().getTeamForPlayer(p)
                .map(t -> ServerQuestFile.INSTANCE.getNullableTeamData(t.getId())).orElse(null);
    }

    private static Task task(long id) {
        return ServerQuestFile.INSTANCE.getTask(id);
    }

    // ---------------------------------------------------------------- assertions

    private void expect(String name, long taskId, long expected) {
        Task task = ServerQuestFile.INSTANCE.getTask(taskId);
        long actual = task == null ? -1 : teamData().getProgress(task);
        check(name, actual == expected, "expected progress " + expected + " but was " + actual);
    }

    private void checkCompleted(String name, long taskId) {
        Task task = ServerQuestFile.INSTANCE.getTask(taskId);
        check(name, task != null && teamData().isCompleted(task), "not completed");
    }

    private void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            results.add("PASS  " + name);
            LOG.info("[SELFTEST] PASS  {}", name);
        } else {
            fail(name + " -- " + detail);
        }
    }

    private void fail(String msg) {
        failed++;
        results.add("FAIL  " + msg);
        LOG.error("[SELFTEST] FAIL  {}", msg);
    }

    private void skip(String name, String why) {
        skipped++;
        results.add("SKIP  " + name + " -- " + why);
        LOG.warn("[SELFTEST] SKIP  {} -- {}", name, why);
    }

    private void finish() {
        String summary = String.format("[SELFTEST] RESULT: %d passed, %d failed, %d skipped", passed, failed, skipped);
        LOG.info(summary);
        results.add(summary);
        try {
            Files.write(Path.of("selftest-result.txt"), results, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOG.error("could not write selftest-result.txt", ex);
        }
        tick = -1;
        server.halt(false);
    }

    @SuppressWarnings("unused")
    private static CompoundTag unused() {
        return null;
    }
}

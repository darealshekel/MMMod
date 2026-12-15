package com.mmm.smoke;

import com.mmm.inventory.AutoFillItems;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

public final class AutoFillSmoke implements ClientModInitializer {
    private enum Case {
        OFF_BOX, OFF_CHEST, ON_CHEST, SKIP_LIGHT_BLUE, DEPOSIT, PARTIAL, FULL, UNSOLICITED;
        boolean chest() { return this == OFF_CHEST || this == ON_CHEST; }
        boolean moves() { return this == DEPOSIT || this == PARTIAL || this == FULL; }
        Block block() {
            if (this == SKIP_LIGHT_BLUE) return Blocks.LIGHT_BLUE_SHULKER_BOX;
            return chest() ? Blocks.CHEST : this == PARTIAL ? Blocks.BLUE_SHULKER_BOX : Blocks.SHULKER_BOX;
        }
    }
    private enum Stage { TITLE, CREATE, WORLD, PREPARE, READY, OBSERVE, VERIFY, CLEANUP, DONE }
    private Stage stage = Stage.TITLE;
    private final long start = System.nanoTime();
    private int index, ticks, statBefore;
    private UUID id;
    private BlockPos feet, target;
    private CompletableFuture<?> pending;
    private Path report;
    private Method useItem;
    private boolean sawScreen;

    public void onInitializeClient() {
        try {
            Path root = Path.of(System.getProperty("mmm.autofillSmokeRoot")).toRealPath();
            Path game = FabricLoader.getInstance().getGameDir().toRealPath();
            check(root.getParent().getFileName().toString().equals("autofill-smoke")
                    && root.getFileName().toString().matches("[a-f0-9]{32}")
                    && game.equals(root.resolve("game"))
                    && Path.of(System.getProperty("user.home")).toAbsolutePath().normalize().equals(root.resolve("home")),
                    "not the isolated smoke environment");
            if (Files.exists(game.resolve("saves"))) {
                try (var saves = Files.list(game.resolve("saves"))) {
                    check(saves.findAny().isEmpty(), "refusing to use an existing world");
                }
            }
            report = Files.createFile(game.resolve("autofill-result.txt"));
            FabricLoader loader = FabricLoader.getInstance();
            String expectedJar = System.getProperty("mmm.autofillSmokeJar");
            if (expectedJar != null) {
                Path jar = Path.of(expectedJar).toRealPath();
                check(!loader.isDevelopmentEnvironment()
                        && loader.getModContainer("mmm").orElseThrow().getOrigin().getPaths().size() == 1
                        && loader.getModContainer("mmm").orElseThrow().getOrigin().getPaths().get(0).toRealPath().equals(jar)
                        && Path.of(AutoFillItems.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                            .toRealPath().equals(jar), "unexpected production class origin");
                System.out.println("MMM_AUTOFILL_PACKAGED_ORIGIN " + jar);
            }
            String method = loader.getMappingResolver().mapMethodName("intermediary", "net.minecraft.class_310",
                    "method_1583", "()V");
            useItem = MinecraftClient.class.getDeclaredMethod(method);
            useItem.setAccessible(true);
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        } catch (Exception e) {
            throw new IllegalStateException("Could not start isolated autofill smoke", e);
        }
    }

    private void tick(MinecraftClient c) {
        if (stage == Stage.DONE) return;
        Case test = Case.values()[index];
        try {
            check(System.nanoTime() - start < 300_000_000_000L, "fixture timed out");
            if (pending != null) {
                if (!pending.isDone()) return;
                pending.join();
                pending = null;
            }
            switch (stage) {
                case TITLE -> {
                    c.options.pauseOnLostFocus = false;
                    if (c.currentScreen instanceof AccessibilityOnboardingScreen)
                        c.setScreen(new TitleScreen());
                    if (c.currentScreen instanceof TitleScreen && c.getOverlay() == null) {
                        stage = Stage.CREATE;
                        CreateWorldScreen.create(c, c.currentScreen);
                    }
                }
                case CREATE -> {
                    if (c.currentScreen instanceof CreateWorldScreen screen) {
                        for (var child : screen.children()) {
                            if (child instanceof ButtonWidget b && b.getMessage().equals(Text.translatable("selectWorld.create"))) {
                                stage = Stage.WORLD;
                                b.onPress();
                                break;
                            }
                        }
                    }
                }
                case WORLD -> {
                    if (c.player == null || c.world == null || c.currentScreen != null) return;
                    check(c.isInSingleplayer() && c.getServer() != null, "not integrated singleplayer");
                    id = c.player.getUuid();
                    feet = new BlockPos(c.player.getBlockX(), 220, c.player.getBlockZ());
                    target = feet.east(2);
                    check(!AutoFillItems.enabled(), "fresh profile should default off");
                    check(AutoFillItems.toggleColor("light_blue"), "color exclusion not saved");
                    check(AutoFillItems.replace(List.of("minecraft:stone", "minecraft:andesite")), "allowlist not saved");
                    stage = Stage.PREPARE;
                }
                case PREPARE -> {
                    if (c.currentScreen != null || c.player.currentScreenHandler != c.player.playerScreenHandler) return;
                    if (test == Case.ON_CHEST) check(AutoFillItems.toggle(), "could not enable feature");
                    check(AutoFillItems.enabled() == (index >= Case.ON_CHEST.ordinal()), "unexpected toggle state");
                    var server = c.getServer();
                    pending = server.submit(() -> seed(server.getPlayerManager().getPlayer(id), test));
                    stage = Stage.READY;
                    ticks = 0;
                }
                case READY -> {
                    if (!c.player.getBlockPos().equals(feet) || !c.world.getBlockState(target).isOf(test.block())
                            || !counts(c.player.getInventory()).equals(playerCounts(test, false)) || ++ticks < 5) return;
                    if (test == Case.UNSOLICITED) {
                        var server = c.getServer();
                        pending = server.submit(() -> {
                            var p = server.getPlayerManager().getPlayer(id);
                            p.openHandledScreen((NamedScreenHandlerFactory)p.getWorld().getBlockEntity(target));
                        });
                    } else {
                        c.player.setYaw(-90);
                        c.player.setPitch(29);
                        var hit = c.player.raycast(4.5, 1, false);
                        check(hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult b
                                && b.getBlockPos().equals(target), "ray did not hit fixture block: " + hit);
                        c.crosshairTarget = hit;
                        useItem.invoke(c);
                    }
                    stage = Stage.OBSERVE;
                    ticks = 0;
                    sawScreen = false;
                }
                case OBSERVE -> {
                    if (!test.moves()) {
                        boolean correct = test.chest() ? c.currentScreen instanceof GenericContainerScreen
                                : c.currentScreen instanceof ShulkerBoxScreen;
                        if (!sawScreen && !correct) return;
                        check(correct, "ordinary screen was replaced or closed");
                        sawScreen = true;
                    }
                    if (++ticks < 35) return;
                    if (test.moves()) check(c.currentScreen == null && c.player.currentScreenHandler == c.player.playerScreenHandler,
                            "client did not return to player inventory");
                    check(counts(c.player.getInventory()).equals(playerCounts(test, true)), "client inventory mismatch");
                    var server = c.getServer();
                    pending = server.submit(() -> verify(server.getPlayerManager().getPlayer(id), test));
                    stage = Stage.VERIFY;
                }
                case VERIFY -> {
                    write("PASS " + test);
                    if (sawScreen) c.player.closeHandledScreen();
                    ticks = 0;
                    stage = Stage.CLEANUP;
                }
                case CLEANUP -> {
                    if (++ticks < 8) return;
                    if (index == Case.values().length - 1) {
                        write("PASS AUTOFILL_1_21");
                        stage = Stage.DONE;
                        c.scheduleStop();
                    } else {
                        index++;
                        stage = Stage.PREPARE;
                    }
                }
                default -> throw new AssertionError(stage);
            }
        } catch (Throwable e) {
            e.printStackTrace();
            try { write("FAIL " + test + " " + stage + ": " + e); } catch (Exception ignored) {}
            stage = Stage.DONE;
            c.scheduleStop();
        }
    }

    private void seed(ServerPlayerEntity p, Case test) {
        check(p != null && p.currentScreenHandler == p.playerScreenHandler, "unexpected initial server handler");
        var world = p.getWorld();
        for (int x = -1; x <= 3; x++) {
            for (int z = -1; z <= 1; z++) world.setBlockState(feet.add(x, -1, z), Blocks.STONE.getDefaultState());
        }
        if (test == Case.OFF_BOX) p.requestTeleport(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
        // Clear inventory before replacing the previous container so it cannot drop items.
        if (world.getBlockEntity(target) instanceof Inventory old) old.clear();
        world.setBlockState(target, Blocks.AIR.getDefaultState());
        world.setBlockState(target.up(), Blocks.AIR.getDefaultState());
        world.setBlockState(target, test.block().getDefaultState());
        Inventory box = (Inventory)world.getBlockEntity(target);
        check(box != null && box.size() == 27, "expected single container");
        for (int i = 0; i < box.size(); i++) {
            if (test == Case.FULL || test == Case.PARTIAL)
                box.setStack(i, new ItemStack(Items.IRON_INGOT, 64));
        }
        if (test == Case.PARTIAL) {
            box.setStack(0, new ItemStack(Items.STONE, 58));
            box.setStack(1, new ItemStack(Items.ANDESITE, 63));
        } else if (test != Case.FULL) {
            box.setStack(0, new ItemStack(Items.GOLD_INGOT, 3));
        }
        box.markDirty();
        var inv = p.getInventory();
        inv.clear();
        inv.setStack(0, new ItemStack(Items.STONE, 9));
        inv.setStack(9, new ItemStack(Items.STONE, 2));
        inv.setStack(10, new ItemStack(Items.ANDESITE, 6));
        inv.setStack(11, new ItemStack(Items.TORCH, 7));
        p.playerScreenHandler.sendContentUpdates();
        statBefore = opens(p, test);
    }

    private void verify(ServerPlayerEntity p, Case test) {
        check(opens(p, test) == statBefore + (test == Case.UNSOLICITED ? 0 : 1), "wrong vanilla open count");
        check(test.moves() ? p.currentScreenHandler == p.playerScreenHandler
                : test.chest() ? p.currentScreenHandler instanceof GenericContainerScreenHandler
                : p.currentScreenHandler instanceof ShulkerBoxScreenHandler, "wrong final server handler");
        var actual = counts(p.getInventory());
        check(actual.equals(playerCounts(test, true)), "server player inventory: " + actual);
        check(p.getInventory().getStack(11).isOf(Items.TORCH) && p.getInventory().getStack(11).getCount() == 7,
                "unlisted slot changed");
        check(p.currentScreenHandler.getCursorStack().isEmpty(), "unexpected cursor stack");
        var box = (Inventory)p.getWorld().getBlockEntity(target);
        Map<Item, Integer> expected = switch (test) {
            case FULL -> Map.of(Items.IRON_INGOT, 27 * 64);
            case PARTIAL -> Map.of(Items.IRON_INGOT, 25 * 64, Items.STONE, 64, Items.ANDESITE, 64);
            case DEPOSIT -> Map.of(Items.GOLD_INGOT, 3, Items.STONE, 11, Items.ANDESITE, 6);
            default -> Map.of(Items.GOLD_INGOT, 3);
        };
        check(counts(box).equals(expected), "server box: " + counts(box) + ", expected: " + expected);
    }

    private static Map<Item, Integer> playerCounts(Case test, boolean after) {
        if (after && test == Case.DEPOSIT) return Map.of(Items.TORCH, 7);
        if (after && test == Case.PARTIAL) return Map.of(Items.STONE, 5, Items.ANDESITE, 5, Items.TORCH, 7);
        return Map.of(Items.STONE, 11, Items.ANDESITE, 6, Items.TORCH, 7);
    }

    private static Map<Item, Integer> counts(Inventory inv) {
        Map<Item, Integer> result = new HashMap<>();
        for (int i = 0; i < inv.size(); i++) {
            var stack = inv.getStack(i);
            if (!stack.isEmpty()) result.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        return result;
    }

    private static int opens(ServerPlayerEntity p, Case test) {
        return p.getStatHandler().getStat(Stats.CUSTOM, test.chest() ? Stats.OPEN_CHEST : Stats.OPEN_SHULKER_BOX);
    }

    private void write(String line) throws Exception {
        Files.writeString(report, line + "\n", StandardOpenOption.APPEND);
        System.out.println("MMM_AUTOFILL_SMOKE " + line);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}

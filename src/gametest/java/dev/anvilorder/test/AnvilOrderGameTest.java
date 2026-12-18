package dev.anvilorder.test;

import dev.anvilorder.gui.AnvilOverlay;
import dev.anvilorder.auto.Automation;
import dev.anvilorder.auto.AutomationLock;
import dev.anvilorder.auto.BaritoneWalker;
import dev.anvilorder.auto.MarkedChests;
import dev.anvilorder.auto.Walker;
import dev.anvilorder.config.AnvilOrderConfig;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import com.terraformersmc.modmenu.ModMenu;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.anvilorder.gui.PlannerScreen;
import dev.anvilorder.gui.SettingsScreen;
import dev.anvilorder.plan.Catalog;
import dev.anvilorder.plan.Plan;
import dev.anvilorder.plan.PlanState;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public class AnvilOrderGameTest implements FabricClientGameTest {
	private static final String[] BOOKS = {
		"sharpness\":5", "unbreaking\":3", "mending\":1", "looting\":3", "fire_aspect\":2",
		"sweeping_edge\":3", "smite\":5", "protection\":4"
	};

	/**
	 * Set ANVILORDER_GALLERY=1 to shoot Modrinth gallery images: build.gradle starts the game at 1280x720
	 * (resizing a running window crashes the GPU driver on this PC), and shots get "gallery-" names.
	 */
	private static final boolean GALLERY = System.getenv("ANVILORDER_GALLERY") != null;

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot((GALLERY ? "gallery-" : "") + name);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		if (GALLERY) {
			// GUI scale 2 at 1280x720 leaves room for full names in the panels.
			ctx.runOnClient(mc -> mc.options.guiScale().set(2));
			ctx.waitTicks(5);
		}
		// 0. Mod Menu: the mod is listed with its icon and blurb, and "Configure" opens our settings
		ctx.setScreen(() -> ModMenuApi.createModsScreen(null));
		ctx.waitTicks(10);
		ctx.getInput().typeChars("anvil");
		ctx.waitTicks(10);
		shot(ctx, "anvil-order-0a-modmenu-list");
		boolean hasConfig = ctx.computeOnClient(mc -> ModMenu.hasConfigScreen("anvil-order"));
		if (!hasConfig) throw new AssertionError("Mod Menu does not see our settings screen");
		ctx.setScreen(() -> ModMenu.getConfigScreen("anvil-order", ModMenuApi.createModsScreen(null)));
		ctx.waitTicks(5);
		if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof SettingsScreen)) throw new AssertionError("Configure did not open SettingsScreen");
		shot(ctx, "anvil-order-0b-settings");
		ctx.setScreen(() -> null);

		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("xp add @a 60 levels");
			server.runCommand("give @a diamond_sword");
			for (String book : BOOKS) server.runCommand("give @a enchanted_book[stored_enchantments={\"minecraft:" + book + "}]");
			ctx.waitTicks(10);

			// 1. Hand-picked planner: a netherite-sword-style god sword
			ctx.runOnClient(mc -> {
				Catalog catalog = Catalog.get(mc.level.registryAccess());
				PlanState.inventoryMode = false;
				for (int i = 0; i < catalog.groups.size(); i++) {
					if (catalog.groups.get(i).contains(new ItemStack(Items.DIAMOND_SWORD))) PlanState.groupIndex = i;
				}
				PlanState.manual.clear();
				PlanState.manual.put("minecraft:sharpness", 5);
				PlanState.manual.put("minecraft:unbreaking", 3);
				PlanState.manual.put("minecraft:mending", 1);
				PlanState.manual.put("minecraft:looting", 3);
				PlanState.manual.put("minecraft:fire_aspect", 2);
				PlanState.manual.put("minecraft:sweeping_edge", 3);
				PlanState.manual.put("minecraft:knockback", 2);
			});
			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(30);
			shot(ctx, "anvil-order-1-planner-manual");

			// 2. Same screen, planning from the inventory
			ctx.runOnClient(mc -> PlanState.inventoryMode = true);
			ctx.waitTicks(30);
			shot(ctx, "anvil-order-2-planner-inventory");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);

			// 3. Open a real anvil
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				BlockPos pos = p.blockPosition().offset(1, 0, 0);
				p.level().setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
				p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new AnvilMenu(id, inv, ContainerLevelAccess.create(p.level(), pos)),
					Component.translatable("container.repair")));
			});
			ctx.waitForScreen(AnvilScreen.class);
			ctx.waitTicks(5);
			shot(ctx, "anvil-order-3-anvil-idle");

			// 4. Sword into the left slot, then "Plan from inventory"
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				AnvilMenu m = (AnvilMenu) p.containerMenu;
				for (int i = 3; i < m.slots.size(); i++) {
					if (m.getSlot(i).getItem().is(Items.DIAMOND_SWORD)) {
						m.clicked(i, 0, ContainerInput.QUICK_MOVE, p);
						break;
					}
				}
			});
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> AnvilOverlay.planFromInventory((AnvilScreen) mc.gui.screen()));
			ctx.waitFor(mc -> PlanState.following != null, 200);
			ctx.waitTicks(5);
			shot(ctx, "anvil-order-4-anvil-following");

			// 5. Do every step for real and check the guide keeps up
			int steps = ctx.computeOnClient(mc -> PlanState.following.steps.size());
			for (int n = 0; n < steps; n++) {
				Plan plan = ctx.computeOnClient(mc -> PlanState.following);
				Plan.Step step = ctx.computeOnClient(mc -> PlanState.currentStep());
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
					AnvilMenu m = (AnvilMenu) p.containerMenu;
					place(m, p, AnvilMenu.INPUT_SLOT, plan, step.target());
					place(m, p, AnvilMenu.ADDITIONAL_SLOT, plan, step.sacrifice());
				});
				ctx.waitTicks(5);
				boolean ready = ctx.computeOnClient(mc -> PlanState.ready);
				if (!ready) throw new AssertionError("Step " + (n + 1) + " inputs placed but overlay not ready");
				if (n == 0) shot(ctx, "anvil-order-5-anvil-ready");
				int cost = ctx.computeOnClient(mc -> ((AnvilScreen) mc.gui.screen()).getMenu().getCost());
				if (cost != step.levels()) throw new AssertionError("Step " + (n + 1) + ": anvil says " + cost + " levels, plan says " + step.levels());
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
					p.containerMenu.clicked(AnvilMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, p);
				});
				ctx.waitTicks(5);
				int now = ctx.computeOnClient(mc -> PlanState.step);
				if (now != n + 1) throw new AssertionError("Overlay did not advance after step " + (n + 1) + " (at " + now + ")");
			}
			shot(ctx, "anvil-order-6-anvil-done");
			ctx.runOnClient(mc -> mc.player.closeContainer());
			ctx.waitTicks(5);

			// 7. Automation: books in a chest nearby, the mod fetches them and does the whole anvil job
			ctx.runOnClient(mc -> {
				MarkedChests.clear(mc); // marks from an earlier run of this test
				AnvilOrderConfig.get().automation = true;
				AnvilOrderConfig.get().speed = AnvilOrderConfig.Speed.FAST;
				PlanState.stopFollowing();
				PlanState.inventoryMode = true;
				PlanState.invTarget = null;
				PlanState.invPicked = null;
			});
			server.runCommand("clear @a");
			server.runCommand("xp set @a 0 points");
			server.runCommand("xp set @a 60 levels");
			server.runCommand("give @a diamond_sword");
			server.runCommand("give @a enchanted_book[stored_enchantments={\"minecraft:sharpness\":5}]");
			server.runCommand("give @a enchanted_book[stored_enchantments={\"minecraft:unbreaking\":3}]");
			BlockPos chest = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				BlockPos feet = p.blockPosition();
				p.level().setBlockAndUpdate(feet.offset(1, 0, 0), Blocks.ANVIL.defaultBlockState());
				p.level().setBlockAndUpdate(feet.offset(1, 1, 0), Blocks.AIR.defaultBlockState());
				p.level().setBlockAndUpdate(feet.offset(-2, 0, 0), Blocks.CHEST.defaultBlockState());
				p.level().setBlockAndUpdate(feet.offset(-2, 1, 0), Blocks.AIR.defaultBlockState());
				return feet.offset(-2, 0, 0);
			});
			String[] chestBooks = {"mending\":1", "looting\":3", "fire_aspect\":2", "bane_of_arthropods\":1", "protection\":4"};
			for (int i = 0; i < chestBooks.length; i++) {
				server.runCommand("item replace block " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + " container." + (i * 3)
					+ " with enchanted_book[stored_enchantments={\"minecraft:" + chestBooks[i] + "}]");
			}
			ctx.waitTicks(10);
			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> ((PlannerScreen) mc.gui.screen()).scanChests());
			ctx.waitFor(mc -> !Automation.running() && mc.gui.screen() instanceof PlannerScreen, 600);
			int seen = ctx.computeOnClient(mc -> PlanState.chestBooks.size());
			if (seen != chestBooks.length) throw new AssertionError("Scan saw " + seen + " chest books, expected " + chestBooks.length);
			ctx.waitTicks(40);
			shot(ctx, "anvil-order-7-planner-with-chests");

			boolean started = ctx.computeOnClient(mc -> ((PlannerScreen) mc.gui.screen()).startAutomation());
			if (!started) throw new AssertionError("Do it for me would not start: " + ctx.computeOnClient(mc -> String.valueOf(Automation.status())));
			ctx.waitFor(mc -> mc.gui.screen() instanceof ContainerScreen, 200);
			ctx.waitTicks(3);
			shot(ctx, "anvil-order-8-auto-chest");
			ctx.waitFor(mc -> mc.gui.screen() instanceof AnvilScreen && PlanState.following != null && PlanState.step >= 2, 1200);
			shot(ctx, "anvil-order-9-auto-anvil");
			ctx.waitFor(mc -> !Automation.running(), 2400);
			boolean finished = ctx.computeOnClient(mc -> PlanState.finished());
			if (!finished) throw new AssertionError("Automation stopped early: " + ctx.computeOnClient(mc -> String.valueOf(Automation.status())));
			ctx.waitTicks(5);
			shot(ctx, "anvil-order-10-auto-done");
			boolean gotSword = ctx.computeOnClient(mc -> {
				Plan p = PlanState.following;
				for (ItemStack st : mc.player.getInventory().getNonEquipmentItems()) if (p.matches(st, p.finalResult())) return true;
				return false;
			});
			if (!gotSword) throw new AssertionError("Finished sword not in the inventory");
			int left = server.computeOnServer(s -> {
				var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) s.overworld().getBlockEntity(chest);
				int n = 0;
				for (int i = 0; i < be.getContainerSize(); i++) if (!be.getItem(i).isEmpty()) n++;
				return n;
			});
			if (left != 2) throw new AssertionError("Chest should keep the 2 unusable books, has " + left);
			ctx.runOnClient(mc -> mc.player.closeContainer());
			ctx.waitTicks(5);

			// 8. Marked chests: only marked ones are used, and a far one is walked to (a stand-in for Baritone)
			server.runCommand("clear @a");
			server.runCommand("xp set @a 0 points");
			server.runCommand("xp set @a 60 levels");
			server.runCommand("give @a diamond_sword");
			server.runCommand("give @a enchanted_book[stored_enchantments={\"minecraft:sharpness\":5}]");
			BlockPos[] spots = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				BlockPos feet = p.blockPosition();
				BlockPos near = feet.offset(0, 0, -2), far = feet.offset(12, 0, 0);
				for (BlockPos b : new BlockPos[] {near, far}) {
					p.level().setBlockAndUpdate(b, Blocks.CHEST.defaultBlockState());
					p.level().setBlockAndUpdate(b.above(), Blocks.AIR.defaultBlockState());
				}
				return new BlockPos[] {feet, near, far};
			});
			BlockPos home = spots[0], nearChest = spots[1], farChest = spots[2];
			// the unmarked chest from step 7 gets a useful book that must be left alone
			server.runCommand("item replace block " + chest.getX() + " " + chest.getY() + " " + chest.getZ()
				+ " container.20 with enchanted_book[stored_enchantments={\"minecraft:fire_aspect\":2}]");
			server.runCommand("item replace block " + nearChest.getX() + " " + nearChest.getY() + " " + nearChest.getZ()
				+ " container.0 with enchanted_book[stored_enchantments={\"minecraft:looting\":3}]");
			server.runCommand("item replace block " + farChest.getX() + " " + farChest.getY() + " " + farChest.getZ()
				+ " container.0 with enchanted_book[stored_enchantments={\"minecraft:mending\":1}]");
			server.runCommand("item replace block " + farChest.getX() + " " + farChest.getY() + " " + farChest.getZ()
				+ " container.1 with enchanted_book[stored_enchantments={\"minecraft:unbreaking\":3}]");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> {
				MarkedChests.toggle(mc, nearChest);
				MarkedChests.toggle(mc, farChest);
				PlanState.stopFollowing();
				PlanState.invTarget = null;
				PlanState.invPicked = null;
				PlanState.chestBooks.clear();
				// Baritone's own code path, against a stand-in of its API (no Baritone build for this version yet)
				Automation.walker = new BaritoneWalker();
				FakeBaritone.goals.clear();
				FakeBaritone.stuck = false;
				mc.player.setYRot(-90); // face the far chest (east)
				mc.player.setXRot(20);
			});
			ctx.waitTicks(10);
			shot(ctx, "anvil-order-11-marked-chests");
			int marks = ctx.computeOnClient(mc -> Automation.storageTargets(mc).size());
			if (marks != 2) throw new AssertionError("Expected 2 marked chests as targets, got " + marks);

			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> ((PlannerScreen) mc.gui.screen()).scanChests());
			ctx.waitFor(mc -> !Automation.running() && mc.gui.screen() instanceof PlannerScreen, 1200);
			boolean onlyMarked = ctx.computeOnClient(mc -> PlanState.chestBooks.size() == 3
				&& PlanState.chestBooks.values().stream().noneMatch(b -> b.pos().equals(chest)));
			if (!onlyMarked) throw new AssertionError("Scan should see exactly the 3 books in marked chests, saw "
				+ ctx.computeOnClient(mc -> PlanState.chestBooks.size()));
			ctx.waitTicks(40);
			shot(ctx, "anvil-order-12-planner-marked");
			// A full inventory: it won't start, and says how many slots the chest books need
			server.runCommand("give @a dirt 2304");
			ctx.waitTicks(5);
			boolean refusedFull = ctx.computeOnClient(mc -> !((PlannerScreen) mc.gui.screen()).startAutomation());
			shot(ctx, "anvil-order-12b-inventory-full");
			server.runCommand("clear @a dirt");
			server.runCommand("kill @e[type=item]");
			ctx.waitTicks(5);
			if (!refusedFull) throw new AssertionError("Automation started with a full inventory");
			boolean started2 = ctx.computeOnClient(mc -> ((PlannerScreen) mc.gui.screen()).startAutomation());
			if (!started2) throw new AssertionError("Do it for me would not start: " + ctx.computeOnClient(mc -> String.valueOf(Automation.status())));
			ctx.waitFor(mc -> !Automation.running(), 3600);
			boolean finished2 = ctx.computeOnClient(mc -> PlanState.finished());
			if (!finished2) throw new AssertionError("Automation with marked chests stopped early: " + ctx.computeOnClient(mc -> String.valueOf(Automation.status())));
			ctx.waitTicks(5);
			shot(ctx, "anvil-order-13-marked-done");
			boolean gotSword2 = ctx.computeOnClient(mc -> {
				Plan p = PlanState.following;
				for (ItemStack st : mc.player.getInventory().getNonEquipmentItems()) if (p.matches(st, p.finalResult())) return true;
				return false;
			});
			if (!gotSword2) throw new AssertionError("Finished sword (marked chests) not in the inventory");
			boolean fireAspectStayed = server.computeOnServer(s -> {
				var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) s.overworld().getBlockEntity(chest);
				return !be.getItem(20).isEmpty();
			});
			if (!fireAspectStayed) throw new AssertionError("Automation took a book from an unmarked chest");
			boolean walkedWithBaritone = ctx.computeOnClient(mc -> FakeBaritone.goals.contains(farChest));
			if (!walkedWithBaritone) throw new AssertionError("Baritone wasn't asked to walk to the far chest: " + ctx.computeOnClient(mc -> FakeBaritone.goals.toString()));
			// 9. One automation at a time across our mods: a lock held by another mod blocks the start
			boolean released = ctx.computeOnClient(mc -> net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(AutomationLock.KEY) == null);
			if (!released) throw new AssertionError("Automation lock still held after finishing");
			ctx.runOnClient(mc -> net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(AutomationLock.KEY, "villager-trade-finder"));
			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> ((PlannerScreen) mc.gui.screen()).scanChests());
			ctx.waitTicks(5);
			boolean blocked = ctx.computeOnClient(mc -> !Automation.running()
				&& Automation.status() != null && Automation.status().getString().contains("already doing something"));
			if (!blocked) throw new AssertionError("Another mod's lock should block automation, status: " + ctx.computeOnClient(mc -> String.valueOf(Automation.status())));
			ctx.runOnClient(mc -> net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().remove(AutomationLock.KEY));
			// Baritone finds no path to the far chest: it gives up within a few seconds and says why
			server.runCommand("tp @a " + home.getX() + ".5 " + home.getY() + " " + home.getZ() + ".5");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> FakeBaritone.stuck = true);
			ctx.setScreen(PlannerScreen::new);
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> ((PlannerScreen) mc.gui.screen()).scanChests());
			ctx.waitFor(mc -> !Automation.running(), 20 * 15);
			String gaveUp = ctx.computeOnClient(mc -> String.valueOf(Automation.status() == null ? null : Automation.status().getString()));
			shot(ctx, "anvil-order-14-baritone-no-path");
			if (!gaveUp.contains("Couldn't walk")) throw new AssertionError("Expected the can't-reach message, got " + gaveUp);
			ctx.runOnClient(mc -> {
				FakeBaritone.stuck = false;
				MarkedChests.clear(mc);
			});
		}
	}

	/** Puts a stack matching {@code want} into the anvil slot, moving whatever was there back to the inventory. */
	private static void place(AnvilMenu m, ServerPlayer p, int slot, Plan plan, Plan.Operand want) {
		if (plan.matches(m.getSlot(slot).getItem(), want)) return;
		if (!m.getSlot(slot).getItem().isEmpty()) m.clicked(slot, 0, ContainerInput.QUICK_MOVE, p);
		for (int i = 3; i < m.slots.size(); i++) {
			ItemStack stack = m.getSlot(i).getItem();
			if (plan.matches(stack, want)) {
				m.getSlot(slot).set(stack.copy());
				m.getSlot(i).set(ItemStack.EMPTY);
				return;
			}
		}
		throw new AssertionError("No stack in the inventory matches " + want.display());
	}
}

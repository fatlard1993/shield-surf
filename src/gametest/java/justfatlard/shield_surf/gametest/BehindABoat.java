package justfatlard.shield_surf.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.mojang.authlib.GameProfile;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.shield_surf.gametest.BehindAHorse.StandIn;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A shield towed over water behind a boat somebody rows: off the bank and across, let go to skim and
 * sink, and down onto the water off a height without a scratch. The water that holds the rider up is
 * looked for on their own client, where it should be, and in the world, where it should not.
 */
public final class BehindABoat implements FabricClientGameTest {
	/** Blocks a tick: a boat rowed flat out on open water. */
	private static final double ROWING = 0.4;
	private static final int LENGTH = 130;

	private static volatile AbstractBoat boat;
	private static volatile StandIn rower;
	private static volatile double pace;
	private static final List<String> wrong = new CopyOnWriteArrayList<>();
	private static boolean listening;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "shield-surf", session -> {
			if (!listening) ServerTickEvents.START_SERVER_TICK.register(server -> {
				if (boat == null) return;
				boat.setPos(boat.getX() + pace, boat.getY(), boat.getZ());
				boat.setYRot(BehindAHorse.EAST);
				rower.setKnownMovement(new Vec3(pace, 0, 0));
			});
			listening = true;
			wrong.clear();
			session.command("gamemode survival @a");
			BlockPos[] at = new BlockPos[1];
			session.onServer(server -> at[0] = session.player().blockPosition());
			try {
				across(session, at[0]);
				// Twice: what the server makes of somebody standing on water depends on when it last looked.
				offAHeight(session, at[0].south(24));
				offAHeight(session, at[0].south(48));
			} finally {
				boat = null;
				session.context().getInput().releaseKey(options -> options.keyUse);
			}
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		});
	}

	private static void across(Smoke.Session session, BlockPos bank) {
		launch(session, bank, bank);
		session.context().getInput().pressKey(options -> options.keyUse);
		session.waitTicks(5);
		session.onServer(server -> check(boat.getLeashHolder() == session.player(), "a click with a lead did not tie it to the boat"));
		row(session, ROWING / 2, 16);
		pace = 0;
		BehindAHorse.raise(session);
		session.waitTicks(20);

		double[] low = {1000};
		int[] worn = {-1};
		List<String> paces = new ArrayList<>();
		for (int i = 0; i < 50; i++) {
			row(session, ROWING, 5);
			session.onServer(server -> {
				low[0] = Math.min(low[0], session.player().getY());
				// What the bank took off the shield, before the water.
				if (worn[0] < 0 && session.player().getX() > bank.getX() + 3) worn[0] = session.player().getUseItem().getDamageValue();
				paces.add("%.2f at %.1f".formatted(session.player().getKnownMovement().x, boat.getX() - session.player().getX()));
			});
		}
		System.out.println("[shield-surf] towed behind a boat, blocks a tick and blocks behind: " + String.join(", ", paces));
		BlockPos[] under = new BlockPos[1];
		session.onServer(server -> {
			ServerPlayer player = session.player();
			double gone = player.getX() - bank.getX();
			check(BehindAHorse.riding(session), "the ride ended on the water, " + gone + " blocks from the bank");
			check(gone > 40, "towed by a boat, the rider only got " + gone + " blocks");
			check(low[0] >= bank.getY() - 0.01, "the rider sank to " + low[0] + " from " + bank.getY());
			check(boat.getLeashHolder() == player, "the lead came off the boat");
			under[0] = BlockPos.containing(player.getX(), bank.getY() - 0.5, player.getZ());
			check(server.overworld().getBlockState(under[0]).is(Blocks.WATER), "the world itself was changed under the rider: " + server.overworld().getBlockState(under[0]));
			check(player.getUseItem().getDamageValue() == worn[0], "water wore the shield, from " + worn[0] + " to " + player.getUseItem().getDamageValue());
		});
		check(barriers(session, bank) > 0, "the rider's own client has nothing holding them up");
		check(barriers(session, bank) < 150, "the rider's client was left with " + barriers(session, bank) + " blocks of footing");

		pace = 0;
		double[] letGo = {0};
		session.onServer(server -> letGo[0] = session.player().getX());
		session.context().getInput().holdKeyFor(options -> options.keyShift, 4);
		session.onServer(server -> {
			check(!boat.isLeashed(), "sneaking did not let go of the boat");
			check(BehindAHorse.riding(session), "off the lead at speed, the rider sank at once");
		});
		session.waitTicks(80);
		session.onServer(server -> {
			double skimmed = session.player().getX() - letGo[0];
			check(skimmed > 2, "off the lead the rider only skimmed " + skimmed + " blocks");
			check(!BehindAHorse.riding(session), "off the lead the rider never sank");
			check(session.player().isInWater(), "the rider is not in the water after the ride");
		});
		check(barriers(session, bank) == 0, "the rider's client was left with " + barriers(session, bank) + " blocks of footing after the ride");
		BehindAHorse.lower(session);
	}

	/** From a deck five blocks up, first with no lead, which is only a fall into water, and then on one. */
	private static void offAHeight(Smoke.Session session, BlockPos bank) {
		BlockPos deck = bank.above(5);
		launch(session, bank, deck);
		session.onServer(server -> {
			boat.setPos(bank.getX() + 5, boat.getY(), boat.getZ());
			session.player().connection.teleport(bank.getX() + 3.5, deck.getY(), bank.getZ() + 0.5, BehindAHorse.EAST, -40);
			session.player().getInventory().setItem(session.player().getInventory().getSelectedSlot(), ItemStack.EMPTY);
		});
		session.context().getInput().holdKey(options -> options.keyUse);
		session.waitTicks(30);
		session.onServer(server -> check(!BehindAHorse.riding(session) && session.player().isInWater(), "with no lead, a shield still floated"));
		BehindAHorse.lower(session);

		session.onServer(server -> {
			session.player().setHealth(session.player().getMaxHealth());
			boat.setLeashedTo(session.player(), true);
			session.player().connection.teleport(bank.getX() + 3.5, deck.getY(), bank.getZ() + 0.5, BehindAHorse.EAST, -40);
		});
		session.context().getInput().holdKey(options -> options.keyUse);
		row(session, ROWING, 60);
		session.onServer(server -> {
			ServerPlayer player = session.player();
			check(BehindAHorse.riding(session), "a drop onto the water on a lead ended the ride");
			check(Math.abs(player.getY() - bank.getY()) < 0.01, "after the drop the rider is at " + player.getY() + ", not on the water at " + bank.getY());
			check(player.getHealth() == player.getMaxHealth(), "landing on water hurt: " + player.getHealth());
			boat.removeLeash();
		});
		BehindAHorse.lower(session);
	}

	/** A long pool from two blocks off the bank, a boat at its near end with somebody at the oars. */
	private static void launch(Smoke.Session session, BlockPos bank, BlockPos player) {
		pace = 0;
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			BehindAHorse.fill(server, bank.offset(2, -1, -5), bank.offset(LENGTH, -1, 5), Blocks.WATER);
			if (boat != null) boat.discard();
			session.player().getInventory().clearContent();
			session.player().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.LEAD));
			session.player().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			session.player().connection.teleport(player.getX() + 0.5, player.getY(), player.getZ() + 0.5, BehindAHorse.EAST, 25);

			AbstractBoat next = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
			next.setPos(bank.getX() + 3.4, bank.getY() - 0.2, bank.getZ() + 0.5);
			next.setYRot(BehindAHorse.EAST);
			level.addFreshEntity(next);
			rower = new StandIn(level, new GameProfile(UUID.fromString("0f0f0f0f-0000-4000-8000-0000000051ee"), "Rower"));
			rower.setPos(next.position());
			check(rower.startRiding(next, true, true) && next.getControllingPassenger() == rower, "the stand-in could not take the oars");
			boat = next;
		});
		session.waitTicks(15);
	}

	private static void row(Smoke.Session session, double speed, int ticks) {
		pace = speed;
		session.waitTicks(ticks);
	}

	/** Footing on the player's own client anywhere over the pool. */
	private static int barriers(Smoke.Session session, BlockPos bank) {
		return session.context().computeOnClient(client -> {
			int found = 0;
			for (BlockPos pos : BlockPos.betweenClosed(bank.offset(-5, -1, -6), bank.offset(LENGTH + 5, -1, 6))) {
				if (client.level.getBlockState(pos).is(Blocks.BARRIER)) found++;
			}
			return found;
		});
	}

	private static void check(boolean held, String otherwise) {
		if (!held) wrong.add(otherwise);
	}
}

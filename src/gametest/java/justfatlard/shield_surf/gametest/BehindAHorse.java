package justfatlard.shield_surf.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.mojang.authlib.GameProfile;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.shield_surf.Rides;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.event.interaction.FakePlayerPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * A shield towed on a lead behind a ridden horse, with the rider's own client doing the sliding: the
 * lead tied by hand, the shield raised in a jump, a gallop over a rise and off a ledge, the lead let
 * go of by sneaking. A wall snaps the lead, lava ends the ride, a horse nobody rides tows nobody,
 * and a horse ridden by a real client is not slowed by who hangs on behind it.
 *
 * <p>There is one real client, so whichever of the two riders is not being tested is a stand-in.
 */
public final class BehindAHorse implements FabricClientGameTest {
	/** The pace of the fastest horse the game breeds, blocks a tick. */
	private static final double GALLOP = 0.71;
	private static final float EAST = -90;
	private static final int LANE = 24;

	/** A player with nobody behind them who can sit a horse, which Fabric's own FakePlayer refuses to. */
	private static final class StandIn extends ServerPlayer {
		StandIn(ServerLevel level, GameProfile profile) {
			super(level.getServer(), level, profile, ClientInformation.createDefault());
			connection = new FakePlayerPacketListener(this);
		}

		@Override
		public void tick() {}
	}

	/** The horse, driven along x over whatever ground is there, and what became of the lead behind it. */
	private static final class Driver {
		Horse horse;
		StandIn rider;
		volatile double pace;
		volatile double farthest;

		void tick() {
			if (horse == null || rider == null) return;
			Vec3 from = horse.position();
			double x = from.x + pace;
			double y = horse.level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(from.z));
			horse.setPos(x, y, from.z);
			horse.setYRot(EAST);
			rider.setKnownMovement(new Vec3(pace, 0, 0));
			if (horse.getLeashHolder() != null) farthest = Math.max(farthest, horse.leashDistanceTo(horse.getLeashHolder()));
		}
	}

	private static volatile Driver driver;
	private static final List<String> wrong = new CopyOnWriteArrayList<>();
	private static boolean listening;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "shield-surf", session -> {
			if (!listening) ServerTickEvents.START_SERVER_TICK.register(server -> {
				Driver now = driver;
				if (now != null) now.tick();
			});
			listening = true;
			wrong.clear();
			session.command("gamemode survival @a");
			BlockPos[] at = new BlockPos[1];
			session.onServer(server -> at[0] = session.player().blockPosition());
			try {
				gallop(session, at[0]);
				noRider(session, at[0].south(LANE));
				wall(session, at[0].south(2 * LANE));
				lava(session, at[0].south(3 * LANE));
				horseWins(session, at[0].south(4 * LANE));
			} finally {
				driver = null;
				session.context().getInput().releaseKey(options -> options.keyUse);
			}
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		});
	}

	private static void gallop(Smoke.Session session, BlockPos start) {
		session.onServer(server -> {
			// A block up at thirty, another at forty, and two down off the far side.
			fill(server, start.offset(30, 0, -3), start.offset(60, 0, 3), Blocks.STONE);
			fill(server, start.offset(40, 1, -3), start.offset(60, 1, 3), Blocks.STONE);
		});
		saddleUp(session, start, true);
		// The lead tied by hand, to the horse with somebody already on it.
		session.context().getInput().pressKey(options -> options.keyUse);
		session.waitTicks(5);
		session.onServer(server -> {
			check(driver.horse.getLeashHolder() == session.player(), "a click with a lead did not tie it to the ridden horse");
			check(!session.player().getMainHandItem().is(Items.LEAD), "tying the lead did not use it up");
		});
		walkOut(session);
		raise(session);
		session.waitTicks(40);
		session.onServer(server -> {
			check(riding(session), "the ride ended while the rider waited on the lead for the horse to set off");
			check(session.player().isUsingItem(), "the shield came down with a lead in the other hand");
			check(session.player().getAttributeValue(Attributes.STEP_HEIGHT) >= 1, "towed, the rider steps up only " + session.player().getAttributeValue(Attributes.STEP_HEIGHT));
		});

		driver.farthest = 0;
		double[] high = {-1000};
		drive(session, GALLOP, 10);
		List<String> paces = new ArrayList<>();
		for (int i = 0; i < 24; i++) {
			drive(session, GALLOP, 6);
			session.onServer(server -> {
				high[0] = Math.max(high[0], session.player().getY());
				paces.add("%.2f at %.1f".formatted(session.player().getKnownMovement().x, driver.horse.getX() - session.player().getX()));
			});
		}
		session.onServer(server -> {
			double gone = session.player().getX() - start.getX();
			check(driver.horse.getLeashHolder() == session.player(), "the lead snapped at a gallop, " + gone + " blocks on, after running to " + driver.farthest);
			check(riding(session), "the ride ended " + gone + " blocks on");
			check(gone > 100, "towed at a gallop, the rider only got " + gone + " blocks");
			check(high[0] >= start.getY() + 2, "the rider never got up two rises of a block each: " + high[0] + " from " + start.getY());
			check(driver.farthest < 11, "at a gallop the lead ran to " + driver.farthest + ", close to snapping");
			check(session.player().getAdvancements().getOrStartProgress(server.getAdvancements()
				.get(Identifier.fromNamespaceAndPath("shield-surf", "sleigh_ride"))).isDone(), "a hundred blocks behind a horse earned nothing");
		});

		System.out.println("[shield-surf] towed at a gallop, blocks a tick and blocks behind: " + String.join(", ", paces));

		// Let go of the lead, and coast.
		double[] letGo = {0};
		session.onServer(server -> letGo[0] = session.player().getX());
		session.context().getInput().holdKeyFor(options -> options.keyShift, 4);
		session.onServer(server -> {
			check(!driver.horse.isLeashed(), "sneaking did not let go of the lead");
			check(session.player().getInventory().countItem(Items.LEAD) == 1, "the lead let go of did not come back to the rider");
			check(riding(session), "letting go of the lead ended the ride instead of leaving the rider to coast");
			check(session.player().getAttributeValue(Attributes.STEP_HEIGHT) == 0, "off the lead, the rider can still climb");
		});
		session.waitTicks(140);
		session.onServer(server -> {
			double coasted = session.player().getX() - letGo[0];
			check(coasted > 4, "off the lead the rider stopped dead, " + coasted + " blocks on");
			check(!riding(session), "off the lead the rider never came to a stop, " + coasted + " blocks on");
		});
		lower(session);
	}

	private static void noRider(Smoke.Session session, BlockPos start) {
		saddleUp(session, start, false);
		session.onServer(server -> {
			driver.horse.setNoAi(true);
			driver.horse.setPos(start.getX() + 8.5, start.getY(), start.getZ() + 0.5);
			driver.horse.setLeashedTo(session.player(), true);
		});
		raise(session);
		session.waitTicks(40);
		session.onServer(server -> {
			double moved = Math.abs(session.player().getX() - (start.getX() + 0.5));
			check(driver.horse.getLeashHolder() == session.player(), "the lead to the riderless horse came off by itself");
			check(moved < 0.5, "a horse nobody rides pulled the player " + moved + " blocks");
			check(!riding(session), "a lead on a horse nobody rides kept a ride going at a standstill");
		});
		lower(session);
	}

	private static void wall(Smoke.Session session, BlockPos start) {
		session.onServer(server -> fill(server, start.offset(30, 0, -3), start.offset(31, 2, 3), Blocks.STONE));
		saddleUp(session, start, true);
		session.onServer(server -> driver.horse.setLeashedTo(session.player(), true));
		walkOut(session);
		raise(session);
		drive(session, GALLOP, 100);
		session.onServer(server -> {
			double gone = session.player().getX() - start.getX();
			check(gone > 25 && gone < 30, "the wall did not stop the rider: " + gone + " blocks on");
			check(!driver.horse.isLeashed(), "the lead held on to a rider stuck behind a wall");
			check(!riding(session), "stuck at the wall with the lead gone, the ride did not end");
			check(session.player().isAlive(), "the wall killed the rider");
		});
		lower(session);
	}

	private static void lava(Smoke.Session session, BlockPos start) {
		session.onServer(server -> {
			fill(server, start.offset(30, -2, -4), start.offset(45, -1, 4), Blocks.STONE);
			fill(server, start.offset(31, -1, -3), start.offset(44, -1, 3), Blocks.LAVA);
			session.player().addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 2000));
		});
		saddleUp(session, start, true);
		session.onServer(server -> driver.horse.setLeashedTo(session.player(), true));
		walkOut(session);
		raise(session);
		drive(session, GALLOP, 100);
		session.onServer(server -> {
			double gone = session.player().getX() - start.getX();
			check(gone > 30 && gone < 37, "the lead dragged the rider on through the lava: " + gone + " blocks on");
			check(!riding(session), "still riding a shield in lava");
			session.player().clearFire();
		});
		lower(session);
	}

	/** The other way about: the real client rides the horse, and a dead weight hangs on the lead at its very end. */
	private static void horseWins(Smoke.Session session, BlockPos start) {
		saddleUp(session, start, true);
		Horse horse = driver.horse;
		StandIn weight = driver.rider;
		driver = null;
		session.onServer(server -> {
			weight.stopRiding();
			horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.3375);
			session.player().getInventory().clearContent();
		});
		session.waitTicks(5);
		session.context().getInput().pressKey(options -> options.keyUse);
		session.waitTicks(10);
		session.onServer(server -> check(horse.getControllingPassenger() == session.player(), "a click did not put the player in the saddle: riding "
			+ session.player().getVehicle() + ", horse ridden by " + horse.getPassengers()));
		session.context().getInput().holdKey(options -> options.keyUp);
		session.waitTicks(30);
		double alone = travelled(session, horse, null);
		double pulling = travelled(session, horse, weight);
		System.out.println("[shield-surf] a horse in two seconds, alone and with somebody on the lead: " + alone + ", " + pulling);
		session.context().getInput().releaseKey(options -> options.keyUp);
		session.onServer(server -> session.player().stopRiding());
		check(alone > 20, "the horse barely moved: " + alone + " blocks in two seconds");
		check(pulling > alone * 0.93, "somebody on the lead slowed the horse from " + alone + " blocks to " + pulling);
	}

	private static double travelled(Smoke.Session session, Horse horse, StandIn weight) {
		// Whichever way the horse was facing when it was mounted is the way it goes.
		Vec3[] at = new Vec3[2];
		session.onServer(server -> at[0] = horse.position());
		for (int tick = 0; tick < 40; tick++) {
			session.onServer(server -> {
				if (weight == null) return;
				weight.setPos(horse.position().subtract(Vec3.directionFromRotation(0, horse.getYRot()).scale(9)));
				if (!horse.isLeashed()) horse.setLeashedTo(weight, true);
			});
			session.waitTicks(1);
		}
		session.onServer(server -> {
			at[1] = horse.position();
			check(weight == null || horse.getLeashHolder() == weight, "the lead was off the horse at the end of the measured gallop");
		});
		return at[0].distanceTo(at[1]);
	}

	/** A lead in one hand and a shield in the other, facing a saddled horse two blocks off, ridden or not. */
	private static void saddleUp(Smoke.Session session, BlockPos start, boolean ridden) {
		Driver next = new Driver();
		session.onServer(server -> {
			ServerPlayer player = session.player();
			ServerLevel level = player.level();
			if (driver != null && driver.horse != null) {
				driver.horse.removeLeash();
				driver.horse.discard();
			}
			player.getInventory().clearContent();
			player.setHealth(player.getMaxHealth());
			player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.LEAD));
			player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			player.connection.teleport(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, EAST, 10);

			Horse horse = EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND);
			horse.setPos(start.getX() + 3, start.getY(), start.getZ() + 0.5);
			horse.setYRot(EAST);
			horse.setTamed(true);
			horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			level.addFreshEntity(horse);
			next.horse = horse;
			if (ridden) {
				next.rider = new StandIn(level, new GameProfile(UUID.fromString("0f0f0f0f-0000-4000-8000-0000000051ed"), "Dasher"));
				next.rider.setPos(horse.position());
				check(next.rider.startRiding(horse, true, true), "the stand-in could not mount the horse");
				check(horse.getControllingPassenger() == next.rider, "the stand-in is on the horse but not riding it");
			}
			driver = next;
		});
		session.waitTicks(15);
	}

	private static void drive(Smoke.Session session, double pace, int ticks) {
		driver.pace = pace;
		session.waitTicks(ticks);
	}

	/** The horse stood the lead's length off, for the rider to get on the shield behind it. */
	private static void walkOut(Smoke.Session session) {
		drive(session, GALLOP / 4, 16);
		driver.pace = 0;
	}

	/** The way in, by the player's own keys: jump, and the shield up while in the air. Looking over the horse, not at it. */
	private static void raise(Smoke.Session session) {
		session.onServer(server -> {
			ServerPlayer player = session.player();
			player.getInventory().removeItem(player.getInventory().getSelectedSlot(), 64);
			player.connection.teleport(player.getX(), player.getY(), player.getZ(), EAST, -40);
		});
		session.waitTicks(5);
		session.context().getInput().holdKeyFor(options -> options.keyJump, 3);
		session.context().getInput().holdKey(options -> options.keyUse);
		session.waitTicks(4);
		session.onServer(server -> check(riding(session), "a jump with the shield raised did not start a ride: using=" + session.player().isUsingItem()
			+ " ground=" + session.player().onGround()));
	}

	private static void lower(Smoke.Session session) {
		session.context().getInput().releaseKey(options -> options.keyUse);
		session.waitTicks(5);
	}

	private static boolean riding(Smoke.Session session) {
		return Rides.riding(session.player().getUUID());
	}

	private static void fill(MinecraftServer server, BlockPos from, BlockPos to, Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) server.overworld().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Kept rather than thrown, so one run says everything that is wrong. */
	private static void check(boolean held, String otherwise) {
		if (!held) wrong.add(otherwise);
	}
}

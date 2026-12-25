package justfatlard.shield_surf;

import java.util.ArrayDeque;
import java.util.List;

import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * One ride's tow: a lead in the rider's hand, tied to a horse somebody else is riding, a boat somebody
 * else is rowing, or whatever another mod marks with {@link #TOWS}.
 *
 * <p>The lead is the game's own and is left to its own rules, so it still snaps at twelve blocks,
 * which is what frees a rider stuck behind a wall. A ridden horse or boat is moved by its rider's
 * client and never feels a lead, so it always wins. A lead on a horse nobody rides, or from a post
 * (Lead Line's), is not a tow.
 */
final class Tow {
	private static final double TICK_MILLIS = 50.0;
	/** More pulls than this are never in flight: past half a second of lag the count is a guess. */
	private static final int MOST_IN_FLIGHT = 10;

	/**
	 * An entity with this tag tows whoever holds its lead, with nobody riding it: how Big Boats marks a
	 * lead tied to a ship's fence. It answers for its own speed through {@code getKnownMovement}.
	 */
	private static final String TOWS = "shield-surf.tows";

	private Entity tower;
	private final ArrayDeque<Vec3> sent = new ArrayDeque<>();
	/** Taken as held until seen up, so a player already sneaking when the ride began does not let go. */
	private boolean sneaking = true;

	/** One tick of being towed, if they are. False when nothing has them. */
	boolean haul(ServerPlayer player) {
		boolean sneaked = sneaked(player);
		if (!tows(tower, player)) {
			tower = find(player);
			sent.clear();
		}
		if (tower == null) return false;
		if (sneaked) {
			letGo(player);
			return false;
		}

		int inFlight = 1 + ticksOfLag(player);
		while (sent.size() > inFlight) sent.removeFirst();
		Vec3 pull = Towline.pull(tower.position().subtract(player.position()), player.getKnownMovement(), tower.getKnownMovement(), sent);
		sent.addLast(pull);
		// Added to the rider's movement by their own client. Setting it outright, as the usual velocity
		// packet does, would hand back a fall or a hop as it was a moment ago and stop it in the air.
		if (pull.lengthSqr() > 1.0E-6) player.connection.send(new ClientboundAddEntityMotionPacket(player.getId(), pull));
		return true;
	}

	/** The connection's round trip, in whole ticks. */
	static int ticksOfLag(ServerPlayer player) {
		return Math.min(MOST_IN_FLIGHT - 1, (int) Math.ceil(player.connection.latency() / TICK_MILLIS));
	}

	private boolean sneaked(ServerPlayer player) {
		boolean down = player.getLastClientInput().shift();
		boolean pressed = down && !sneaking;
		sneaking = down;
		return pressed;
	}

	/** The lead comes back to the hand it was let go from, rather than dropping at the far end, long gone. */
	private void letGo(ServerPlayer player) {
		((Leashable) tower).removeLeash();
		if (!player.hasInfiniteMaterials()) player.getInventory().placeItemBackInInventory(new ItemStack(Items.LEAD), Prediction.SERVER_ONLY);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEAD_UNTIED, player.getSoundSource(), 1.0F, 1.0F);
		tower = null;
		sent.clear();
	}

	private static Entity find(ServerPlayer player) {
		List<Leashable> towing = Leashable.leashableInArea(player, held -> tows((Entity) held, player));
		return towing.isEmpty() ? null : (Entity) towing.getFirst();
	}

	private static boolean tows(Entity tower, ServerPlayer player) {
		return tower instanceof Leashable leashed
			&& tower.isAlive()
			&& tower.level() == player.level()
			&& leashed.getLeashHolder() == player
			&& (tower.entityTags().contains(TOWS)
				|| (tower instanceof AbstractHorse || tower instanceof AbstractBoat) && tower.getControllingPassenger() instanceof Player);
	}
}

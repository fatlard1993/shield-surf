package justfatlard.shield_surf;

import java.util.ArrayDeque;
import java.util.List;

import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * One ride's tow: a lead in the rider's hand, tied to a horse somebody else is riding.
 *
 * <p>The lead is the game's own and is left to its own rules, so it still snaps at twelve blocks,
 * which is what frees a rider stuck behind a wall. A ridden horse is moved by its rider's client and
 * never feels a lead, so the horse always wins. A lead on a horse nobody rides, or from a post
 * (Lead Line's), is not a tow.
 */
final class Tow {
	private static final double TICK_MILLIS = 50.0;
	/** More pulls than this are never in flight: past half a second of lag the count is a guess. */
	private static final int MOST_IN_FLIGHT = 10;

	private AbstractHorse horse;
	private final ArrayDeque<Vec3> sent = new ArrayDeque<>();
	/** Taken as held until seen up, so a player already sneaking when the ride began does not let go. */
	private boolean sneaking = true;

	/** One tick of being towed, if they are. False when no ridden horse has them. */
	boolean haul(ServerPlayer player) {
		boolean sneaked = sneaked(player);
		if (!tows(horse, player)) {
			horse = find(player);
			sent.clear();
		}
		if (horse == null) return false;
		if (sneaked) {
			letGo(player);
			return false;
		}

		int inFlight = Math.min(MOST_IN_FLIGHT, 1 + (int) Math.ceil(player.connection.latency() / TICK_MILLIS));
		while (sent.size() > inFlight) sent.removeFirst();
		Vec3 pull = Towline.pull(horse.position().subtract(player.position()), player.getKnownMovement(), horse.getKnownMovement(), sent);
		sent.addLast(pull);
		// Added to the rider's movement by their own client. Setting it outright, as the usual velocity
		// packet does, would hand back a fall or a hop as it was a moment ago and stop it in the air.
		if (pull.lengthSqr() > 1.0E-6) player.connection.send(new ClientboundAddEntityMotionPacket(player.getId(), pull));
		return true;
	}

	private boolean sneaked(ServerPlayer player) {
		boolean down = player.getLastClientInput().shift();
		boolean pressed = down && !sneaking;
		sneaking = down;
		return pressed;
	}

	/** The lead comes back to the hand it was let go from, rather than dropping at the horse, long gone. */
	private void letGo(ServerPlayer player) {
		horse.removeLeash();
		if (!player.hasInfiniteMaterials()) player.getInventory().placeItemBackInInventory(new ItemStack(Items.LEAD), Prediction.SERVER_ONLY);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEAD_UNTIED, player.getSoundSource(), 1.0F, 1.0F);
		horse = null;
		sent.clear();
	}

	private static AbstractHorse find(ServerPlayer player) {
		List<Leashable> towing = Leashable.leashableInArea(player, held -> held instanceof AbstractHorse horse && tows(horse, player));
		return towing.isEmpty() ? null : (AbstractHorse) towing.getFirst();
	}

	private static boolean tows(AbstractHorse horse, ServerPlayer player) {
		return horse != null
			&& horse.isAlive()
			&& horse.level() == player.level()
			&& horse.getLeashHolder() == player
			&& horse.getControllingPassenger() instanceof Player;
	}
}

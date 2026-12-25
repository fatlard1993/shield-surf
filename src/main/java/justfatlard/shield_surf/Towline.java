package justfatlard.shield_surf;

import java.util.Collection;

import net.minecraft.world.phys.Vec3;

/**
 * How hard a taut lead pulls a rider, worked out for one tick: a spring toward the lead's length that
 * also matches the horse's pace, so the rider settles in behind rather than bouncing on the end.
 *
 * <p>The rider's own client moves them, so where they are is always old news, and a spring that reads
 * old news swings wider and wider. So the pulls already sent and not yet seen in the rider's movement
 * are counted in first. Counting one too many only slackens the pull; one too few sets it swinging.
 */
final class Towline {
	private Towline() {}

	/** How far behind the horse the lead lets a rider hang before it pulls. */
	static final double LENGTH = 5.0;
	/**
	 * Blocks a tick, the most a tow aims for. The fastest horse gallops at about 0.71, and must not
	 * leave its rider behind until the lead snaps at twelve blocks.
	 */
	static final double TOP_SPEED = 1.0;
	/** What a rider's speed is multiplied by each tick, on the ground or off it, with the ride's attributes on. */
	static final double GLIDE = 1 - (1 - 0.91) * 0.35;
	/** Speed over the horse's that each block of stretch asks for. */
	private static final double STRETCH = 0.1;
	/** How much of the way to the speed asked for is given in one tick. */
	private static final double EASE = 0.3;
	private static final double HARDEST_PULL = 0.2;
	/** On a slack lead, how much of any speed over the horse's a rider digs in against, so a horse that stops is not run into. */
	private static final double DIG_IN = 0.25;
	private static final double HARDEST_BRAKE = 0.08;

	/**
	 * What to add to the rider's movement, always level: the way they fall or hop is their own.
	 *
	 * @param toHorse from the rider to the horse
	 * @param inFlight the pulls sent but not yet seen in the rider's movement, oldest first
	 */
	static Vec3 pull(Vec3 toHorse, Vec3 riderMotion, Vec3 horseMotion, Collection<Vec3> inFlight) {
		Vec3 horse = level(horseMotion);
		Vec3 rider = level(riderMotion);
		Vec3 gap = level(toHorse);
		for (Vec3 sent : inFlight) {
			rider = rider.scale(GLIDE).add(sent);
			gap = gap.add(horse).subtract(rider);
		}

		double distance = gap.length();
		if (distance < 0.5) return Vec3.ZERO;
		Vec3 along = gap.scale(1 / distance);
		double riderPace = rider.dot(along);
		double horsePace = horse.dot(along);
		double stretch = distance - LENGTH;

		if (stretch <= 0) {
			double over = riderPace - Math.max(0, horsePace);
			return along.scale(-Math.clamp(DIG_IN * over, 0, HARDEST_BRAKE));
		}
		double wanted = Math.min(TOP_SPEED, horsePace + STRETCH * stretch);
		// What the ride loses each tick is made up only once the lead is well out, so a fast horse is kept
		// up with. Made up from the first, the rider would settle just where the lead goes slack, and be
		// tugged and let go by turns.
		double madeUp = Math.clamp((stretch - 1) / 2, 0, 1) * (1 - GLIDE) * riderPace;
		double given = EASE * (wanted - riderPace) + madeUp;
		return along.scale(Math.clamp(given, 0, HARDEST_PULL));
	}

	private static Vec3 level(Vec3 motion) {
		return new Vec3(motion.x, 0, motion.z);
	}
}

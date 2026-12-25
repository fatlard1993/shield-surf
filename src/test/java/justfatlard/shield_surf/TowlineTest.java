package justfatlard.shield_surf;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntToDoubleFunction;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * A rider towed across open ground, played out tick by tick with the lag a real connection has: the
 * server sees the rider late, and its pulls reach them late.
 */
class TowlineTest {
	private static final int TICKS = 300;
	private static final int STOPS = 200;
	/** The game snaps a lead here. */
	private static final double SNAPS = 12.0;
	private static final double WALK = 0.2;
	private static final double FASTEST_GALLOP = 0.71;

	private record Towed(double farthest, double[] speed, double[] distance) {
		/** The most the speed changes from one tick to the next, once under way. */
		double jerk() {
			double most = 0;
			for (int t = STOPS - 60; t < STOPS - 1; t++) most = Math.max(most, Math.abs(speed[t + 1] - speed[t]));
			return most;
		}
	}

	/** @param lag ticks there and back; {@code counted} is how many pulls the server believes are in flight */
	private static Towed tow(double pace, IntToDoubleFunction heading, int lag, int counted) {
		int down = lag / 2;
		int up = lag - down;
		List<Vec3> riderAt = new ArrayList<>(List.of(Vec3.ZERO));
		List<Vec3> riderMoved = new ArrayList<>(List.of(Vec3.ZERO));
		Map<Integer, Vec3> arriving = new HashMap<>();
		ArrayDeque<Vec3> sent = new ArrayDeque<>();
		double[] speed = new double[TICKS];
		double[] distance = new double[TICKS];
		double farthest = 0;
		Vec3 horse = new Vec3(4, 0, 0);
		Vec3 horseMotion = Vec3.ZERO;
		Vec3 motion = Vec3.ZERO;
		for (int t = 0; t < TICKS; t++) {
			double angle = heading.applyAsDouble(t);
			double going = t < STOPS ? pace : 0;
			horseMotion = horseMotion.lerp(new Vec3(going * Math.cos(angle), 0, going * Math.sin(angle)), 0.45);
			int seen = Math.max(0, t - up);
			Vec3 gap = horse.subtract(riderAt.get(seen));
			while (sent.size() > counted) sent.removeFirst();
			Vec3 pull = Towline.pull(gap, riderMoved.get(seen), horseMotion, sent);
			sent.addLast(pull);
			arriving.put(t + down, pull);

			motion = motion.add(arriving.getOrDefault(t, Vec3.ZERO));
			riderAt.add(riderAt.getLast().add(motion));
			riderMoved.add(motion);
			speed[t] = motion.length();
			distance[t] = gap.length();
			farthest = Math.max(farthest, gap.length());
			motion = motion.scale(Towline.GLIDE);
			horse = horse.add(horseMotion);
		}
		return new Towed(farthest, speed, distance);
	}

	@Test
	void theFastestHorseNeitherSnapsTheLeadNorShakesTheRider() {
		for (int lag = 1; lag <= 6; lag++) {
			for (int counted = lag; counted <= lag + 2; counted++) {
				for (double pace : new double[] {WALK, FASTEST_GALLOP}) {
					Towed towed = tow(pace, t -> 0, lag, counted);
					String what = "at " + pace + " with " + lag + " ticks of lag, counting " + counted;
					assertTrue(towed.farthest < SNAPS - 1, "the lead ran to " + towed.farthest + " " + what);
					assertTrue(towed.jerk() < 0.01, "the pace jumped by " + towed.jerk() + " in a tick " + what);
					assertTrue(Math.abs(towed.speed[STOPS - 1] - pace) < 0.05, "the rider went " + towed.speed[STOPS - 1] + " " + what);
				}
			}
		}
	}

	@Test
	void turningAndDoublingBackKeepTheLead() {
		for (int lag = 1; lag <= 5; lag++) {
			Towed circle = tow(FASTEST_GALLOP, t -> t * 0.05, lag, lag + 1);
			assertTrue(circle.farthest < SNAPS - 1, "circling, the lead ran to " + circle.farthest + " with " + lag + " ticks of lag");
			Towed back = tow(FASTEST_GALLOP, t -> t < 100 ? 0 : Math.PI, lag, lag + 1);
			assertTrue(back.farthest < SNAPS - 1, "doubling back, the lead ran to " + back.farthest + " with " + lag + " ticks of lag");
		}
	}

	@Test
	void aHorseThatStopsStopsTheRiderBehindIt() {
		Towed towed = tow(FASTEST_GALLOP, t -> 0, 2, 3);
		for (int t = STOPS; t < TICKS; t++) assertTrue(towed.distance[t] > 1, "slid into the horse, " + towed.distance[t] + " from it");
		assertTrue(towed.speed[TICKS - 1] < 0.06, "still sliding at " + towed.speed[TICKS - 1] + " five seconds on");
	}

	@Test
	void aSlackLeadNeverPullsAndNoPullPassesTheCeiling() {
		Vec3 still = Vec3.ZERO;
		assertTrue(Towline.pull(new Vec3(4, 0, 0), still, new Vec3(0.7, 0, 0), List.of()).lengthSqr() == 0, "a slack lead pulled");
		Vec3 fast = new Vec3(Towline.TOP_SPEED + 0.05, 0, 0);
		Vec3 pull = Towline.pull(new Vec3(11, 0, 0), fast, new Vec3(3, 0, 0), List.of());
		assertTrue(fast.x * Towline.GLIDE + pull.x <= fast.x, "pulled faster past the ceiling by " + pull);
	}

	@Test
	void theRiderFallsAndHopsOnTheirOwn() {
		Vec3 pull = Towline.pull(new Vec3(8, 5, 0), new Vec3(0, 0.42, 0), new Vec3(0.3, 0.9, 0), List.of());
		assertTrue(pull.y == 0 && pull.x > 0, "the lead lifted or dropped the rider: " + pull);
	}
}

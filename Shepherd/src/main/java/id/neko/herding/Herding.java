package id.neko.herding;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Model penggembalaan Strombom dkk. (2014) untuk anjing + perilaku bergerombol untuk domba. */
final class Herding {
	private static final double PEN_RADIUS = 6, GUARD_RADIUS = 8, DOG_FEAR = 7, FLOCK_SIGHT = 16, SPACING = 1.4;

	static void tick(ServerLevel level, String g, int ticks) {
		int mode = HerdingMod.mode(level.getServer(), g);
		// malam: kelompok yang sedang berjaga digiring pulang
		if (mode == 2 && level.isDarkOutside() && HerdingMod.point(level, g, true) != null) mode = 1;
		if (mode == 0) return;
		Vec3 goal = HerdingMod.point(level, g, mode == 1);
		if (goal == null) return;

		List<Wolf> dogs = new ArrayList<>();
		List<Sheep> sheep = new ArrayList<>();
		for (Entity e : level.getAllEntities()) {
			if (!e.isAlive() || !g.equals(e.getAttached(HerdingMod.GROUP))) continue;
			if (e instanceof Wolf w) dogs.add(w);
			if (e instanceof Sheep s) sheep.add(s);
		}
		if (sheep.isEmpty() || dogs.isEmpty()) return;

		double radius = mode == 1 ? PEN_RADIUS : GUARD_RADIUS;
		Vec3 center = center(sheep);
		double limit = Math.max(5, 2 * Math.pow(sheep.size(), 2.0 / 3));
		boolean done = sheep.stream().allMatch(s -> s.position().distanceTo(goal) <= radius);
		Vec3 target = done ? goal : waypoint(sheep, center, goal);

		moveDogs(dogs, sheep, center, target, goal, limit, radius, done);
		if (!done) moveSheep(dogs, sheep, center, target);
		if (!done && ticks % 60 == 0) dogs.get(0).playAmbientSound();
	}

	private static void moveDogs(List<Wolf> dogs, List<Sheep> sheep, Vec3 center, Vec3 target, Vec3 goal,
			double limit, double radius, boolean done) {
		// yang perlu dijemput: tercecer (mode giring) atau keluar zona (mode jaga)
		List<Sheep> loose = sheep.stream()
				.filter(s -> s.position().distanceTo(center) > limit && s.position().distanceTo(goal) > radius)
				.sorted(Comparator.comparingDouble((Sheep s) -> -s.position().distanceTo(center)))
				.toList();
		Vec3 dir = flat(target.subtract(center));
		Vec3 side = new Vec3(-dir.z, 0, dir.x);
		Vec3 back = center.subtract(dir.scale(Math.min(limit, 7) + 1));

		for (int i = 0; i < dogs.size(); i++) {
			Wolf dog = dogs.get(i);
			Vec3 spot;
			if (done) {
				spot = goal.add(side.scale(i % 2 == 0 ? radius + 1 : -radius - 1)); // berjaga di tepi
			} else if (i < loose.size()) {
				Vec3 s = loose.get(i).position();
				spot = s.add(flat(s.subtract(center)).scale(3));
			} else {
				spot = back.add(side.scale(i % 2 == 0 ? 3 : -3));
			}
			// jangan menerobos kawanan: memutar lewat samping
			Vec3 me = dog.position();
			if (!done && me.subtract(center).dot(spot.subtract(center)) < 0 && me.distanceTo(center) < limit + 6) {
				double sign = me.subtract(center).dot(side) >= 0 ? 1 : -1;
				spot = center.add(side.scale(sign * (limit + 3)));
			}
			dog.getNavigation().moveTo(spot.x, spot.y, spot.z, done ? 1.0 : 1.35);
		}
	}

	private static void moveSheep(List<Wolf> dogs, List<Sheep> sheep, Vec3 center, Vec3 target) {
		for (Sheep s : sheep) {
			Vec3 me = s.position();
			Vec3 fear = Vec3.ZERO;
			for (Wolf d : dogs) {
				double dist = me.distanceTo(d.position());
				if (dist < DOG_FEAR) fear = fear.add(flat(me.subtract(d.position())).scale((DOG_FEAR - dist) / DOG_FEAR));
			}
			Vec3 sum = Vec3.ZERO, heading = Vec3.ZERO, apart = Vec3.ZERO;
			int n = 0;
			for (Sheep o : sheep) {
				double dist = me.distanceTo(o.position());
				if (o == s || dist > FLOCK_SIGHT) continue;
				n++;
				sum = sum.add(o.position());
				heading = heading.add(o.getDeltaMovement());
				if (dist < SPACING) apart = apart.add(flat(me.subtract(o.position())));
			}
			Vec3 friends = n == 0 ? center : sum.scale(1.0 / n);
			double away = me.distanceTo(friends);
			boolean scared = fear.lengthSqr() > 0;
			if (!scared && away < 3 && apart.lengthSqr() == 0) continue; // tenang: biarkan merumput

			Vec3 want = fear.scale(1.6)
					.add(flat(friends.subtract(me)).scale(Math.min(1.2, Math.max(0, away - 2) / 4)))
					.add(apart.scale(0.8));
			if (n > 0) want = want.add(flat(heading).scale(0.5));
			if (scared) want = want.add(flat(target.subtract(me)).scale(1.0));
			if (want.lengthSqr() < 0.01) continue;
			Vec3 next = me.add(flat(want).scale(3));
			s.getNavigation().moveTo(next.x, next.y, next.z, scared ? 1.3 : 1.0);
		}
	}

	/** Titik beberapa blok ke depan di jalur pathfinding bawaan game (menghindari pagar, tembok, air). */
	private static Vec3 waypoint(List<Sheep> sheep, Vec3 center, Vec3 goal) {
		if (center.distanceTo(goal) <= 6) return goal;
		Mob leader = sheep.stream().min(Comparator.comparingDouble((Sheep s) -> s.position().distanceTo(center))).orElseThrow();
		Path path = leader.getNavigation().createPath(BlockPos.containing(goal), 1);
		if (path == null || path.getNodeCount() < 2) return goal;
		return Vec3.atBottomCenterOf(path.getNodePos(Math.min(6, path.getNodeCount() - 1)));
	}

	private static Vec3 center(List<Sheep> sheep) {
		Vec3 sum = Vec3.ZERO;
		for (Sheep s : sheep) sum = sum.add(s.position());
		return sum.scale(1.0 / sheep.size());
	}

	private static Vec3 flat(Vec3 v) {
		Vec3 f = new Vec3(v.x, 0, v.z);
		return f.lengthSqr() < 1.0e-6 ? Vec3.ZERO : f.normalize();
	}
}

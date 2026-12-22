package id.neko.herding;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Kontrol (pegang stick):
 * klik anjing = ganti mode; shift+klik anjing = kelompok A -> B -> lepas;
 * klik domba = masuk/keluar kelompok; shift+klik domba = semua dalam 12 blok;
 * klik blok = kandang; shift+klik blok = titik jaga.
 */
public class HerdingMod implements ModInitializer {
	public static final String[] GROUPS = {"A", "B"};
	static final String[] MODES = {"Istirahat", "Giring", "Jaga"};

	/** Kelompok sebuah anjing / domba. */
	public static final AttachmentType<String> GROUP = text("group");
	// disimpan di overworld, per kelompok
	static final AttachmentType<String> MODE_A = text("mode_a"), MODE_B = text("mode_b");
	static final AttachmentType<String> PEN_A = text("pen_a"), PEN_B = text("pen_b");
	static final AttachmentType<String> GUARD_A = text("guard_a"), GUARD_B = text("guard_b");

	private static final Map<UUID, String> selected = new HashMap<>();
	private int ticks;

	private static AttachmentType<String> text(String name) {
		return AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("herding", name), Codec.STRING);
	}

	static int mode(MinecraftServer server, String g) {
		String s = server.overworld().getAttached(g.equals("A") ? MODE_A : MODE_B);
		return s == null ? 0 : Integer.parseInt(s);
	}

	/** Titik tersimpan, atau null jika belum diatur / beda dimensi. */
	static Vec3 point(ServerLevel level, String g, boolean pen) {
		AttachmentType<String> type = pen ? (g.equals("A") ? PEN_A : PEN_B) : (g.equals("A") ? GUARD_A : GUARD_B);
		String s = level.getServer().overworld().getAttached(type);
		if (s == null) return null;
		String[] p = s.split(";");
		if (!p[3].equals(level.dimension().toString())) return null;
		return new Vec3(Integer.parseInt(p[0]) + 0.5, Integer.parseInt(p[1]), Integer.parseInt(p[2]) + 0.5);
	}

	public static boolean onDuty(TamableAnimal animal) {
		if (!(animal instanceof Wolf) || !(animal.level() instanceof ServerLevel level)) return false;
		String g = animal.getAttached(GROUP);
		return g != null && mode(level.getServer(), g) != 0;
	}

	@Override
	public void onInitialize() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++ticks % 5 != 0) return;
			for (ServerLevel level : server.getAllLevels()) {
				for (String g : GROUPS) Herding.tick(level, g, ticks);
			}
		});

		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).is(Items.STICK)
					|| !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			boolean shift = player.isShiftKeyDown();
			if (entity instanceof Wolf wolf && wolf.isTame() && wolf.isOwnedBy(player)) {
				useDog(sp, (ServerLevel) level, wolf, shift);
				return InteractionResult.SUCCESS;
			}
			if (entity instanceof Sheep sheep) {
				useSheep(sp, (ServerLevel) level, sheep, shift);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});

		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).is(Items.STICK)
					|| !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) return InteractionResult.PASS;
			String g = selected.getOrDefault(player.getUUID(), "A");
			boolean pen = !player.isShiftKeyDown();
			BlockPos p = hit.getBlockPos().above();
			AttachmentType<String> type = pen ? (g.equals("A") ? PEN_A : PEN_B) : (g.equals("A") ? GUARD_A : GUARD_B);
			server.getServer().overworld().setAttached(type,
					p.getX() + ";" + p.getY() + ";" + p.getZ() + ";" + server.dimension().toString());
			say(sp, (pen ? "Kandang" : "Titik jaga") + " kelompok " + g + " dipasang.");
			return InteractionResult.SUCCESS;
		});
	}

	private void useDog(ServerPlayer player, ServerLevel level, Wolf wolf, boolean shift) {
		String g = wolf.getAttached(GROUP);
		if (shift && g != null) {
			if (g.equals("A")) {
				wolf.setAttached(GROUP, "B");
				selected.put(player.getUUID(), "B");
				say(player, "Anjing pindah ke kelompok B.");
			} else {
				wolf.removeAttached(GROUP);
				say(player, "Anjing dilepas.");
			}
			return;
		}
		wolf.setOrderedToSit(false);
		wolf.setInSittingPose(false);
		if (g == null) {
			g = shift ? "B" : selected.getOrDefault(player.getUUID(), "A");
			wolf.setAttached(GROUP, g);
			selected.put(player.getUUID(), g);
			say(player, "Anjing masuk kelompok " + g + " (" + MODES[mode(level.getServer(), g)] + "). Klik lagi untuk ganti mode.");
			return;
		}
		selected.put(player.getUUID(), g);
		int next = (mode(level.getServer(), g) + 1) % MODES.length;
		level.getServer().overworld().setAttached(g.equals("A") ? MODE_A : MODE_B, String.valueOf(next));
		boolean missing = next != 0 && point(level, g, next == 1) == null;
		say(player, "Kelompok " + g + ": " + MODES[next] + (missing ? " (titiknya belum dipasang!)" : ""));
	}

	private void useSheep(ServerPlayer player, ServerLevel level, Sheep sheep, boolean shift) {
		String g = selected.getOrDefault(player.getUUID(), "A");
		if (!shift) {
			if (g.equals(sheep.getAttached(GROUP))) {
				sheep.removeAttached(GROUP);
				say(player, "Domba dilepas.");
			} else {
				sheep.setAttached(GROUP, g);
				say(player, "Domba masuk kelompok " + g + ".");
			}
			return;
		}
		int n = 0;
		for (Entity e : level.getAllEntities()) {
			if (e instanceof Sheep s && s.distanceTo(sheep) <= 12) {
				s.setAttached(GROUP, g);
				n++;
			}
		}
		say(player, n + " domba masuk kelompok " + g + ".");
	}

	private static void say(ServerPlayer player, String text) {
		player.sendOverlayMessage(Component.literal(text));
	}
}

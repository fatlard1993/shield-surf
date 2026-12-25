package justfatlard.shield_surf.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.Properties;
import java.util.function.Supplier;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.shield_surf.Rides;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * A player whose connection drops in the middle of a ride is off the shield before they are saved, and
 * by the server's own thread, since getting off takes boards out of the world.
 */
public final class LeavesMidRide implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(onFreePort())) {
			TestDedicatedServerConnection connection = server.connect();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			ServerPlayer player = server.computeOnServer(s -> connection.getServerPlayer());
			server.runOnServer(s -> {
				player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
				player.connection.teleport(player.getX(), player.getY() + 40, player.getZ(), 0, -40);
			});
			context.getInput().holdKey(options -> options.keyUse);
			for (int i = 0; i < 20 && !server.computeOnServer(s -> riding(player)); i++) context.waitTick();
			server.runOnServer(s -> check(riding(player) && !player.getPassengers().isEmpty(), "no ride began: the scene is wrong"));
			String wrong = dropHeld(context, server, player, () ->
				riding(player) && !player.getPassengers().isEmpty() ? null : "the ride was ended off the server's thread");
			context.getInput().releaseKey(options -> options.keyUse);
			server.runOnServer(s -> check(!Rides.riding(player.getUUID()) && !riding(player), "a player who left is still riding"));
			check(wrong == null, wrong);
		}
	}

	private static boolean riding(ServerPlayer player) {
		return player.getAttribute(Attributes.FRICTION_MODIFIER).hasModifier(Rides.RIDING);
	}

	/**
	 * Cuts the player's connection while the server's own thread is held, and gives what was wrong by the
	 * end of the hold, or null. What the drop does off that thread is done by then; what waits for it is not.
	 */
	private static @Nullable String dropHeld(ClientGameTestContext context, TestDedicatedServerContext server,
			ServerPlayer player, Supplier<@Nullable String> undone) {
		String wrong = server.computeOnServer(s -> {
			Minecraft.getInstance().getConnection().getConnection().disconnect(Component.literal("cut"));
			for (int i = 0; i < 100 && player.connection.isAcceptingMessages(); i++) sleep(50);
			check(!player.connection.isAcceptingMessages(), "the server never saw the connection drop: the scene is wrong");
			sleep(500);
			return undone.get();
		});
		context.waitFor(client -> client.level == null);
		context.waitTicks(20);
		context.setScreen(TitleScreen::new);
		server.runOnServer(s -> check(s.getPlayerList().getPlayers().isEmpty(), "the player is still on"));
		return wrong;
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			throw new AssertionError(e);
		}
	}

	/** Not the default port: a real server may be running beside the test. */
	private static Properties onFreePort() {
		Properties properties = new Properties();
		try (ServerSocket socket = new ServerSocket(0)) {
			properties.setProperty("server-port", String.valueOf(socket.getLocalPort()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return properties;
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}

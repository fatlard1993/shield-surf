package justfatlard.shield_surf.mixin;

import justfatlard.shield_surf.Hands;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The one door every message to a player goes through, so nothing says a ridden shield is in a hand. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ToldMixin {

	@ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V",
		at = @At("HEAD"), argsOnly = true)
	private Packet<?> shieldSurf$handsOfRiders(Packet<?> packet) {
		return (Object) this instanceof ServerGamePacketListenerImpl game && game.player != null ? Hands.told(game.player, packet) : packet;
	}
}

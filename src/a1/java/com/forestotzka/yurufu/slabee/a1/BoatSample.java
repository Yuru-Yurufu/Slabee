package com.forestotzka.yurufu.slabee.a1;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.text.Text;
import org.slf4j.LoggerFactory;

import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/** 実際に乗っているクライアントで船底の上昇と降船後の位置補正を測る。 */
public final class BoatSample implements ClientModInitializer {
    private static BoatSample active;
    private BoatEntity boat;
    private String label;
    private double startY, peakY;
    private int elapsed, dismountTick, corrections;

    @Override
    public void onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                literal("a1boat").then(argument("label", StringArgumentType.word()).executes(ctx -> {
                    if (!(ctx.getSource().getPlayer().getVehicle() instanceof BoatEntity ridden)) {
                        ctx.getSource().sendError(Text.literal("ボートに乗ってから開始してください"));
                        return 0;
                    }
                    boat = ridden;
                    label = StringArgumentType.getString(ctx, "label");
                    peakY = startY = boat.getY();
                    elapsed = corrections = 0;
                    dismountTick = -1;
                    active = this;
                    return 1;
                }))));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    public static void positionCorrection(MinecraftClient client) {
        if (active != null && active.boat.getWorld() == client.world && client.player != null
                && (active.dismountTick >= 0 || client.player.getVehicle() != active.boat)) active.corrections++;
    }

    private void tick(MinecraftClient client) {
        if (active != this) return;
        if (client.world != boat.getWorld() || client.player == null) {
            clear();
            return;
        }
        elapsed++;
        peakY = Math.max(peakY, boat.getY());
        if (dismountTick < 0 && client.player.getVehicle() != boat) dismountTick = elapsed;
        if (dismountTick < 0 ? elapsed < 160 : elapsed - dismountTick + 1 < 84) return;
        String result = String.format(Locale.ROOT, "A1 %s boat rise=%.3f dismountTick=%d corrections84=%s",
                label, peakY - startY, dismountTick, dismountTick < 0 ? "n/a" : Integer.toString(corrections));
        LoggerFactory.getLogger("slabee-a1").info(result);
        client.inGameHud.getChatHud().addMessage(Text.literal(result));
        clear();
    }

    private void clear() {
        active = null;
        boat = null;
    }
}

package com.forestotzka.yurufu.slabee.a1;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/** 同じ視点で各水柱を映し、実フレームの間隔を採る。 */
public final class FrameSample implements ClientModInitializer {
    private final long[] intervals = new long[1200];
    private String label;
    private int count;
    private long previous;

    @Override
    public void onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                literal("a1frames").then(argument("fixture", StringArgumentType.word()).executes(ctx -> {
                    label = StringArgumentType.getString(ctx, "fixture");
                    count = -120;
                    previous = 0;
                    return 1;
                }))));
        WorldRenderEvents.START.register(ctx -> {
            if (label == null) return;
            long now = System.nanoTime();
            if (count >= 0) intervals[count] = now - previous;
            previous = now;
            if (++count != intervals.length) return;
            Arrays.sort(intervals);
            String line = String.format(Locale.ROOT, "A1 %s frame ms p50/p95/p99 %.3f / %.3f / %.3f",
                    label, intervals[599] / 1e6, intervals[1139] / 1e6, intervals[1187] / 1e6);
            LoggerFactory.getLogger("slabee-a1").info(line);
            MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(Text.literal(line));
            label = null;
        });
    }
}

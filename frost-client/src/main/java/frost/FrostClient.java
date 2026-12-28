package frost;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.ArrayDeque;

public class FrostClient implements ClientModInitializer {
    private KeyMapping hudKey, zoomKey, brightKey;
    private boolean showHud = true, bright = false;
    private Integer savedFov;
    private MobEffectInstance ourVision;

    private final ArrayDeque<Long> leftClicks = new ArrayDeque<>(), rightClicks = new ArrayDeque<>();
    private boolean leftWas, rightWas;

    private static KeyMapping key(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, code, KeyMapping.Category.MISC));
    }

    @Override
    public void onInitializeClient() {
        hudKey = key("key.frost.hud", InputConstants.H);
        zoomKey = key("key.frost.zoom", InputConstants.C);
        brightKey = key("key.frost.bright", InputConstants.G);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("frostclient", "hud"), this::draw);
    }

    private void tick(Minecraft mc) {
        while (hudKey.consumeClick()) showHud = !showHud;
        while (brightKey.consumeClick()) bright = !bright;

        // Zoom: drop FOV to the vanilla minimum while held, then restore it
        if (zoomKey.isDown()) {
            if (savedFov == null) savedFov = mc.options.fov().get();
            mc.options.fov().set(30);
        } else if (savedFov != null) {
            mc.options.fov().set(savedFov);
            savedFov = null;
        }

        // Fullbright: a client-side night vision effect
        if (mc.player == null) return;
        if (bright && !mc.player.hasEffect(MobEffects.NIGHT_VISION)) {
            ourVision = new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false, false);
            mc.player.addEffect(ourVision);
        } else if (!bright && ourVision != null) {
            if (mc.player.getEffect(MobEffects.NIGHT_VISION) == ourVision) mc.player.removeEffect(MobEffects.NIGHT_VISION);
            ourVision = null;
        }
    }

    private void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        boolean left = mc.options.keyAttack.isDown(), right = mc.options.keyUse.isDown();
        long now = System.currentTimeMillis();
        if (left && !leftWas) leftClicks.add(now);
        if (right && !rightWas) rightClicks.add(now);
        leftWas = left;
        rightWas = right;
        leftClicks.removeIf(t -> now - t > 1000);
        rightClicks.removeIf(t -> now - t > 1000);

        if (!showHud) return;

        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        String[] lines = {
            "FPS: " + mc.getFps(),
            "XYZ: " + mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ(),
            "Facing: " + mc.player.getDirection().getName(),
            "Ping: " + (info == null ? 0 : info.getLatency()) + " ms",
            "CPS: " + leftClicks.size() + " | " + rightClicks.size()
        };
        for (int i = 0; i < lines.length; i++) g.text(mc.font, lines[i], 5, 5 + i * 11, 0xFF7FDBFF);

        var o = mc.options;
        int y = 65;
        box(g, mc, "W", 27, y, 20, o.keyUp.isDown());
        box(g, mc, "A", 5, y + 22, 20, o.keyLeft.isDown());
        box(g, mc, "S", 27, y + 22, 20, o.keyDown.isDown());
        box(g, mc, "D", 49, y + 22, 20, o.keyRight.isDown());
        box(g, mc, "LMB", 5, y + 44, 31, left);
        box(g, mc, "RMB", 38, y + 44, 31, right);
        box(g, mc, "SPACE", 5, y + 66, 64, o.keyJump.isDown());
    }

    private void box(GuiGraphicsExtractor g, Minecraft mc, String label, int x, int y, int w, boolean down) {
        g.fill(x, y, x + w, y + 20, down ? 0xC0FFFFFF : 0x80000000);
        g.text(mc.font, label, x + (w - mc.font.width(label)) / 2, y + 6, down ? 0xFF000000 : 0xFFFFFFFF);
    }
}

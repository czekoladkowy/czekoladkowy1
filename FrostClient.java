package frost;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;

public class FrostClient implements ClientModInitializer {
    private KeyMapping hudKey, zoomKey, brightKey;
    private boolean showHud = true;
    private KeyMapping menuKey;
    private boolean sprintHeld;

    // name, tab (0 = HUD, 1 = camera), enabled
    static final String[] NAMES = {"FPS", "Koordynaty", "Kierunek", "Ping", "CPS", "Klawisze", "Godzina", "Przyblizenie", "Fullbright", "Auto sprint"};
    static final int[] TAB = {0, 0, 0, 0, 0, 0, 0, 1, 1, 1};
    static final boolean[] ON = {true, true, true, true, true, true, false, true, false, false};
    private Integer savedFov;
    private MobEffectInstance ourVision;

    private final ArrayDeque<Long> leftClicks = new ArrayDeque<>(), rightClicks = new ArrayDeque<>();
    private boolean leftWas, rightWas;

    private static KeyMapping key(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, code, KeyMapping.Category.MISC));
    }

    @Override
    public void onInitializeClient() {
        hudKey = key("key.frost.hud", InputConstants.getKey("key.keyboard.h").getValue());
        zoomKey = key("key.frost.zoom", InputConstants.getKey("key.keyboard.c").getValue());
        brightKey = key("key.frost.bright", InputConstants.getKey("key.keyboard.g").getValue());
        menuKey = key("key.frost.menu", InputConstants.getKey("key.keyboard.right.shift").getValue());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("frostclient", "hud"), this::draw);
    }

    private void tick(Minecraft mc) {
        while (hudKey.consumeClick()) showHud = !showHud;
        while (brightKey.consumeClick()) ON[8] = !ON[8];
        while (menuKey.consumeClick()) mc.gui.setScreen(new Menu());
        boolean bright = ON[8];
        boolean sprint = ON[9] && mc.options.keyUp.isDown();
        if (sprint) mc.options.keySprint.setDown(true);
        else if (sprintHeld) mc.options.keySprint.setDown(false);
        sprintHeld = sprint;

        // Zoom: drop FOV to the vanilla minimum while held, then restore it
        if (ON[7] && zoomKey.isDown()) {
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
        String[] all = {
            "FPS: " + mc.getFps(),
            "XYZ: " + mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ(),
            "Kierunek: " + mc.player.getDirection().getName(),
            "Ping: " + (info == null ? 0 : info.getLatency()) + " ms",
            "CPS: " + leftClicks.size() + " | " + rightClicks.size()
        };
        var lines = new ArrayList<String>();
        for (int i = 0; i < all.length; i++) if (ON[i]) lines.add(all[i]);
        if (ON[6]) lines.add(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
        for (int i = 0; i < lines.size(); i++) g.text(mc.font, lines.get(i), 5, 5 + i * 11, 0xFF7FDBFF);
        if (!ON[5]) return;

        var o = mc.options;
        int y = 75;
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

    static class Menu extends Screen {
        private int tab = 0;
        private static final int W = 100, H = 44, GAP = 6;

        Menu() { super(Component.literal("Frost")); }

        @Override
        public boolean isPauseScreen() { return false; }

        private int left() { return width / 2 - (3 * W + 2 * GAP) / 2; }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(0, 0, width, height, 0x90060A14);
            g.text(font, "FROST", left(), 20, 0xFF4DA3FF);
            g.text(font, tab == 0 ? "HUD" : "Kamera", left(), 34, 0xFFFFFFFF);

            int n = 0;
            for (int i = 0; i < NAMES.length; i++) {
                if (TAB[i] != tab) continue;
                int x = left() + n % 3 * (W + GAP), y = 48 + n / 3 * (H + GAP);
                n++;
                g.fill(x, y, x + W, y + H, ON[i] ? 0xF01B3A5E : 0xF0161B26);
                g.fill(x, y, x + W, y + 1, ON[i] ? 0xFF4DA3FF : 0xFF2A3040);
                g.text(font, NAMES[i], x + 8, y + 28, 0xFFFFFFFF);
                int sx = x + W - 30;
                g.fill(sx, y + 8, sx + 22, y + 18, ON[i] ? 0xFF2F86E0 : 0xFF3A4050);
                int knob = ON[i] ? sx + 13 : sx + 1;
                g.fill(knob, y + 9, knob + 8, y + 17, 0xFFFFFFFF);
            }

            String[] tabs = {"HUD", "Kamera"};
            for (int t = 0; t < 2; t++) {
                int x = width / 2 - 72 + t * 74;
                g.fill(x, height - 34, x + 70, height - 12, t == tab ? 0xFF2F86E0 : 0xF0161B26);
                g.text(font, tabs[t], x + (70 - font.width(tabs[t])) / 2, height - 27, 0xFFFFFFFF);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            double mx = event.x(), my = event.y();
            for (int t = 0; t < 2; t++) {
                int x = width / 2 - 72 + t * 74;
                if (mx >= x && mx < x + 70 && my >= height - 34 && my < height - 12) {
                    tab = t;
                    return true;
                }
            }
            int n = 0;
            for (int i = 0; i < NAMES.length; i++) {
                if (TAB[i] != tab) continue;
                int x = left() + n % 3 * (W + GAP), y = 48 + n / 3 * (H + GAP);
                n++;
                if (mx >= x && mx < x + W && my >= y && my < y + H) {
                    ON[i] = !ON[i];
                    return true;
                }
            }
            return super.mouseClicked(event, doubleClick);
        }
    }
}

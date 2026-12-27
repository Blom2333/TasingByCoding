package com.blom2333.gui;

import com.blom2333.TasingByCoding;
import com.blom2333.gui.browser.TasBrowserPanel;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.TranslatableText;
import org.lwjgl.opengl.GL11;

public final class TasEditorScreen extends Screen {
    private static final int BUTTON_HEIGHT = 16;
    private static boolean pending;

    private final Screen previous;
    private TasBrowserPanel browserPanel;
    private boolean hidden;

    private TasEditorScreen(Screen previous) {
        super(new TranslatableText("tbc.gui.title"));
        this.previous = previous;
    }

    public static void open(MinecraftClient client) {
        // Resource loading overlays intercept screen rendering and mouse input.
        pending = client.getOverlay() != null;
        if (pending || client.currentScreen instanceof TasEditorScreen) {
            return;
        }
        TasEditorScreen screen = new TasEditorScreen(client.currentScreen);
        // Calling removed() on the underlying screen would close open containers.
        client.currentScreen = null;
        client.openScreen(screen);
    }

    public static void openIfPending(MinecraftClient client) {
        if (pending && client.getOverlay() == null) {
            open(client);
        }
    }

    @Override
    public void onClose() {
        if (previous == null) {
            client.openScreen(null);
        } else {
            client.currentScreen = previous;
        }
    }

    @Override
    public void removed() {
        // A world change or another screen can discard both screens together.
        if (previous != null) {
            previous.removed();
        }
    }

    @Override
    protected void init() {
        if (previous != null && (previous.width != width || previous.height != height)) {
            previous.resize(client, width, height);
        }
        if (browserPanel == null) {
            browserPanel = new TasBrowserPanel(client.runDirectory.toPath(), textRenderer,
                    path -> TasingByCoding.LOGGER.info("TAS open test: {}", path));
        }
        browserPanel.resize(width, height);
    }

    private int centerX() {
        return width / 2;
    }

    private int buttonHalfWidth() {
        return Math.max(32, textRenderer.getWidth(buttonLabel()) / 2 + 8);
    }

    private String buttonLabel() {
        return I18n.translate(hidden ? "tbc.gui.show" : "tbc.gui.hide");
    }

    private boolean overButton(double x, double y) {
        int half = buttonHalfWidth();
        return y >= 0 && y < BUTTON_HEIGHT && x >= centerX() - half && x < centerX() + half;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!browserPanel.hasDialog() && button == 0 && overButton(x, y)) {
            browserPanel.dismissMenu();
            hidden = !hidden;
            return true;
        }
        return !hidden && browserPanel.click(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        return !hidden && browserPanel.scroll(x, y, amount);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return (!hidden && browserPanel.keyPressed(key, scanCode, modifiers))
                || super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return !hidden && browserPanel.charTyped(character, modifiers);
    }

    @Override
    public void tick() {
        browserPanel.tick();
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (previous != null) {
            matrices.push();
            previous.render(matrices, -1, -1, delta);
            matrices.pop();
        }
        if (!hidden || mouseY < BUTTON_HEIGHT) {
            // Preserve the background color but discard depth from HUD text and item tooltips.
            RenderSystem.depthMask(true);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
        }
        if (!browserPanel.hasDialog() && mouseY < BUTTON_HEIGHT) {
            int half = buttonHalfWidth();
            fill(matrices, centerX() - half, 0, centerX() + half, BUTTON_HEIGHT,
                    overButton(mouseX, mouseY) ? 0xDD36536C : 0xAA000000);
            drawCenteredString(matrices, textRenderer, buttonLabel(), centerX(), 4, 0xFFFFFF);
        }
        if (!hidden) {
            String tooltip = browserPanel.render(matrices, mouseX, mouseY, delta);
            if (tooltip != null) {
                renderTooltip(matrices, textRenderer.wrapLines(new LiteralText(tooltip), width / 2), mouseX, mouseY);
            }
        }
    }
}

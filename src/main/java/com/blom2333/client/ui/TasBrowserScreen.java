package com.blom2333.client.ui;

import com.blom2333.TasingByCoding;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.TranslatableText;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TasBrowserScreen extends Screen {
    private static final int LEFT = 8, TOP = 22, ROW = 14, BUTTON_HEIGHT = 16;
    private static boolean pending;

    private final Screen previous;
    private TasDirectory browser;
    private Path directory;
    private Path selected;
    private List<Path> entries = Collections.emptyList();
    private final List<String> labels = new ArrayList<>();
    private int scroll;
    private boolean hidden;
    private boolean failed;

    private TasBrowserScreen(Screen previous) {
        super(new TranslatableText("tbc.browser.title"));
        this.previous = previous;
    }

    public static void open(MinecraftClient client) {
        // Resource loading overlays intercept screen rendering and mouse input.
        pending = client.getOverlay() != null;
        if (pending || client.currentScreen instanceof TasBrowserScreen) {
            return;
        }
        TasBrowserScreen screen = new TasBrowserScreen(client.currentScreen);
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
        if (browser == null) {
            navigate(null);
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private void navigate(Path target) {
        try {
            if (browser == null) {
                browser = new TasDirectory(client.runDirectory.toPath());
            }
            Path path = target == null ? browser.root() : target;
            if (target != null && !Files.isDirectory(path)) {
                selected = browser.openFile(path);
                TasingByCoding.LOGGER.info("TAS open test: {}", selected);
            } else {
                entries = browser.list(path);
                directory = path;
                labels.clear();
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    labels.add(entry.equals(path.getParent()) ? "../" : Files.isDirectory(entry) ? name + "/" : name);
                }
                scroll = 0;
                selected = null;
            }
            failed = false;
        } catch (IOException | DirectoryIteratorException | SecurityException e) {
            failed = true;
            TasingByCoding.LOGGER.warn("Cannot open TAS path: " + target, e);
        }
    }

    private int rows() {
        return (height - TOP - 8) / ROW - 1;
    }

    private int maxScroll() {
        return Math.max(0, entries.size() - rows());
    }

    private boolean inPanel(double x, double y) {
        return !hidden && x >= LEFT && x < LEFT + width / 5 && y >= TOP && y < TOP + (rows() + 1) * ROW;
    }

    private int buttonHalfWidth() {
        return Math.max(32, textRenderer.getWidth(buttonLabel()) / 2 + 8);
    }

    private String buttonLabel() {
        return I18n.translate(hidden ? "tbc.browser.show" : "tbc.browser.hide");
    }

    private boolean overButton(double x, double y) {
        return y >= 0 && y < BUTTON_HEIGHT && Math.abs(x - width / 2) <= buttonHalfWidth();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && overButton(x, y)) {
            hidden = !hidden;
            return true;
        }
        if (button == 0 && inPanel(x, y)) {
            int row = (int) (y - TOP) / ROW - 1;
            if (row < 0) {
                navigate(directory);
            } else if (scroll + row < entries.size()) {
                navigate(entries.get(scroll + row));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (!inPanel(x, y) || amount == 0) {
            return false;
        }
        scroll = Math.max(0, Math.min(maxScroll(), scroll + (amount > 0 ? -3 : 3)));
        return true;
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (previous != null) {
            previous.render(matrices, -1, -1, delta);
        }
        if (mouseY < BUTTON_HEIGHT) {
            int center = width / 2;
            int half = buttonHalfWidth();
            fill(matrices, center - half, 0, center + half, BUTTON_HEIGHT,
                    overButton(mouseX, mouseY) ? 0xDD36536C : 0xAA000000);
            drawCenteredString(matrices, textRenderer, buttonLabel(), center, 4, 0xFFFFFF);
        }
        if (hidden) {
            return;
        }

        int right = LEFT + width / 5;
        int bottom = TOP + (rows() + 1) * ROW;
        fill(matrices, LEFT, TOP, right, bottom, 0x99000000);
        fill(matrices, LEFT, TOP, right, TOP + ROW, 0x66000000);
        String title = failed ? I18n.translate("tbc.browser.retry") : "tbc/" + browser.root().relativize(directory).toString().replace('\\', '/');
        int available = right - LEFT - 10;
        textRenderer.draw(matrices, textRenderer.trimToWidth(title, available, true), LEFT + 4, TOP + 3,
                failed ? 0xFF8888 : 0xFFE099);
        String tooltip = null;
        if (inPanel(mouseX, mouseY) && mouseY < TOP + ROW) {
            tooltip = title + "  " + I18n.translate("tbc.browser.refresh");
        }
        if (entries.isEmpty() && !failed) {
            textRenderer.draw(matrices, I18n.translate("tbc.browser.empty"), LEFT + 4, TOP + ROW + 3, 0xAAAAAA);
        }
        for (int i = scroll; i < Math.min(entries.size(), scroll + rows()); i++) {
            int y = TOP + (i - scroll + 1) * ROW;
            boolean hover = inPanel(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW;
            boolean active = entries.get(i).equals(selected);
            if (active || hover) {
                fill(matrices, LEFT, y, right, y + ROW, active ? 0x994080AC : 0x33FFFFFF);
            }
            String label = labels.get(i);
            String visible = textRenderer.trimToWidth(label, available);
            if (!visible.equals(label)) {
                visible = textRenderer.trimToWidth(label, available - textRenderer.getWidth("...")) + "...";
                if (hover) {
                    tooltip = label;
                }
            }
            textRenderer.draw(matrices, visible, LEFT + 4, y + 3, label.endsWith("/") ? 0x99DDFF : 0xFFFFFF);
        }
        if (maxScroll() > 0) {
            int track = rows() * ROW;
            int thumb = Math.max(6, track * rows() / entries.size());
            int y = TOP + ROW + (track - thumb) * scroll / maxScroll();
            fill(matrices, right - 2, y, right, y + thumb, 0xAAFFFFFF);
        }
        if (tooltip != null) {
            renderTooltip(matrices, textRenderer.wrapLines(new LiteralText(tooltip), width / 2), mouseX, mouseY);
        }
    }
}

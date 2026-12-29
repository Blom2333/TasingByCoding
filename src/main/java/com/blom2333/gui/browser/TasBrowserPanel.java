package com.blom2333.gui.browser;

import com.blom2333.TasingByCoding;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static com.blom2333.gui.browser.BrowserText.translate;

public final class TasBrowserPanel extends DrawableHelper {
    private static final int LEFT = 8, TOP = 22, ROW = 14, MENU_ROW = 17;
    private static final long DOUBLE_CLICK_MS = 350;
    private final Path gameDirectory;
    private final TextRenderer textRenderer;
    private final Consumer<Path> onOpen;
    private final List<String> labels = new ArrayList<>();
    private final List<String> menu = new ArrayList<>();
    private List<Path> entries = Collections.emptyList();
    private TasDirectory browser;
    private Path directory;
    private Path selected;
    private Path lastClick;
    private long lastTime;
    private int width, height, right, rows, scroll;
    private int menuX, menuY, menuWidth;
    private boolean failed;
    private TasFileDialog dialog;

    public TasBrowserPanel(Path gameDirectory, TextRenderer textRenderer, Consumer<Path> onOpen) {
        this.gameDirectory = gameDirectory;
        this.textRenderer = textRenderer;
        this.onOpen = onOpen;
    }

    public void resize(int width, int height) {
        this.width = width;
        this.height = height;
        right = LEFT + width / 5;
        rows = Math.max(1, (height - TOP - 8) / ROW - 1);
        dismissMenu();
        if (dialog != null) {
            dialog.resize(width, height);
        }
        if (directory == null) {
            navigate(null);
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private void navigate(Path target) {
        lastClick = null;
        try {
            if (browser == null) {
                browser = new TasDirectory(gameDirectory);
            }
            Path path = target == null ? browser.root() : target;
            if (!Files.isDirectory(path)) {
                onOpen.accept(browser.openFile(path));
            } else {
                entries = browser.list(path);
                directory = path;
                labels.clear();
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    labels.add(entry.equals(path.getParent()) ? "../" : Files.isDirectory(entry) ? name + "/" : TasDirectory.displayName(name));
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

    private int maxScroll() {
        return Math.max(0, entries.size() - rows);
    }

    public int right() {
        return right;
    }

    private boolean inPanel(double x, double y) {
        return x >= LEFT && x < right && y >= TOP && y < TOP + (rows + 1) * ROW;
    }

    public void dismissMenu() {
        menu.clear();
        lastClick = null;
    }

    private boolean canDelete() {
        return selected != null && !selected.equals(directory.getParent());
    }

    private void showMenu(int x, int y) {
        dismissMenu();
        if (selected != null) {
            menu.add(Files.isDirectory(selected) ? "open" : "run");
        }
        menu.add("new_file");
        menu.add("new_folder");
        if (canDelete()) {
            menu.add("delete");
        }
        if (selected == null) {
            menu.add("open_folder");
            menu.add("empty_trash");
        }
        menuWidth = 92;
        for (String action : menu) {
            menuWidth = Math.max(menuWidth, textRenderer.getWidth(translate(action)) + 16);
        }
        menuX = Math.min(x, width - menuWidth - 4);
        menuY = Math.min(y, height - menu.size() * MENU_ROW - 4);
    }

    private int menuIndex(double x, double y) {
        if (x < menuX || x >= menuX + menuWidth || y < menuY || y >= menuY + menu.size() * MENU_ROW) {
            return -1;
        }
        return (int) (y - menuY) / MENU_ROW;
    }

    public boolean click(double x, double y, int button) {
        if (dialog != null) {
            if (button == 0) {
                handleDialog(dialog.click(x, y));
            }
            return true;
        }
        if (!menu.isEmpty()) {
            int index = menuIndex(x, y);
            String action = index < 0 ? null : menu.get(index);
            dismissMenu();
            if (button == 0 && action != null) {
                switch (action) {
                    case "run":
                    case "open":
                        navigate(selected);
                        break;
                    case "open_folder":
                        Util.getOperatingSystem().open(browser.root().toFile());
                        break;
                    case "delete":
                        deleteSelected();
                        break;
                    default:
                        dialog = new TasFileDialog(textRenderer, action, width, height);
                        break;
                }
                return true;
            }
            if (button != 1) {
                return true;
            }
        }
        Path prior = lastClick;
        lastClick = null;
        if (!inPanel(x, y) || (button != 0 && button != 1)) {
            return false;
        }
        int row = (int) (y - TOP) / ROW - 1;
        if (directory == null || (row < 0 && button == 0 && x < right - ROW)) {
            navigate(directory);
            return true;
        }
        selected = row >= 0 && scroll + row < entries.size() ? entries.get(scroll + row) : null;
        if (button == 1 || row < 0) {
            showMenu((int) x, (int) y);
        } else if (selected != null) {
            long now = Util.getMeasuringTimeMs();
            if (selected.equals(prior) && now - lastTime <= DOUBLE_CLICK_MS) {
                navigate(selected);
            } else {
                lastClick = selected;
                lastTime = now;
            }
        }
        return true;
    }

    public boolean scroll(double x, double y, double amount) {
        if (!menu.isEmpty() || dialog != null) {
            return true;
        }
        if (!inPanel(x, y) || amount == 0) {
            return false;
        }
        lastClick = null;
        scroll = Math.max(0, Math.min(maxScroll(), scroll + (amount > 0 ? -3 : 3)));
        return true;
    }

    public boolean hasDialog() {
        return dialog != null;
    }

    public void tick() {
        if (dialog != null) {
            dialog.tick();
        }
    }

    public boolean charTyped(char character, int modifiers) {
        return dialog != null && dialog.charTyped(character, modifiers);
    }

    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (dialog != null) {
            handleDialog(dialog.keyPressed(key, scanCode, modifiers));
            return true;
        }
        if (key == GLFW.GLFW_KEY_DELETE && canDelete()) {
            dismissMenu();
            deleteSelected();
            return true;
        }
        if (!menu.isEmpty() && key == GLFW.GLFW_KEY_ESCAPE) {
            dismissMenu();
            return true;
        }
        return false;
    }

    private void deleteSelected() {
        try {
            browser.delete(directory, selected);
            selected = null;
            refreshDirectory();
        } catch (IOException | SecurityException e) {
            failed = true;
            TasingByCoding.LOGGER.warn("Cannot move TAS entry to trash: " + selected, e);
        }
    }

    private void refreshDirectory() {
        int oldScroll = scroll;
        navigate(directory);
        scroll = Math.min(oldScroll, maxScroll());
    }

    private void handleDialog(TasFileDialog.Result result) {
        if (result == TasFileDialog.Result.CANCEL) {
            dialog = null;
        } else if (result == TasFileDialog.Result.CONFIRM) {
            try {
                if (dialog.emptyingTrash()) {
                    browser.emptyTrash();
                    dialog = null;
                    return;
                }
                Path created = browser.create(directory, dialog.name(), dialog.folder());
                dialog = null;
                refreshDirectory();
                int index = entries.indexOf(created);
                if (index >= 0) {
                    selected = created;
                    scroll = Math.max(index - rows + 1, Math.min(index, scroll));
                }
            } catch (FileAlreadyExistsException e) {
                dialog.error("exists");
            } catch (IllegalArgumentException e) {
                dialog.error("invalid");
            } catch (IOException | SecurityException e) {
                dialog.error("io_error");
                TasingByCoding.LOGGER.warn("Cannot modify TAS directory: " + directory, e);
            }
        }
    }

    public String render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        boolean blocked = dialog != null || !menu.isEmpty();
        int bottom = TOP + (rows + 1) * ROW;
        fill(matrices, LEFT, TOP, right, bottom, 0x99000000);
        fill(matrices, LEFT, TOP, right, TOP + ROW, 0x66000000);
        String title = failed ? translate("retry") : "tbc/" + browser.root().relativize(directory).toString().replace('\\', '/');
        int available = right - LEFT - 10;
        textRenderer.draw(matrices, textRenderer.trimToWidth(title, available - ROW, true), LEFT + 4, TOP + 3,
                failed ? 0xFF8888 : 0xFFE099);
        String tooltip = null;
        boolean header = !blocked && inPanel(mouseX, mouseY) && mouseY < TOP + ROW;
        boolean add = header && mouseX >= right - ROW;
        fill(matrices, right - ROW, TOP, right, TOP + ROW, add ? 0xAA4080AC : 0x333C88BC);
        drawCenteredString(matrices, textRenderer, "+", right - ROW / 2, TOP + 3, 0xFFFFFF);
        if (header) {
            tooltip = add ? translate("new") : title + "  " + translate("refresh");
        }
        if (entries.isEmpty() && !failed) {
            textRenderer.draw(matrices, translate("empty"), LEFT + 4, TOP + ROW + 3, 0xAAAAAA);
        }
        for (int i = scroll; i < Math.min(entries.size(), scroll + rows); i++) {
            int y = TOP + (i - scroll + 1) * ROW;
            boolean hover = !blocked && inPanel(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW;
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
            int track = rows * ROW;
            int thumb = Math.max(6, track * rows / entries.size());
            int y = TOP + ROW + (track - thumb) * scroll / maxScroll();
            fill(matrices, right - 2, y, right, y + thumb, 0xAAFFFFFF);
        }
        if (dialog != null) {
            matrices.push();
            matrices.translate(0, 0, 50);
            dialog.render(matrices, mouseX, mouseY, delta);
            matrices.pop();
        } else if (!menu.isEmpty()) {
            matrices.push();
            matrices.translate(0, 0, 50);
            int hover = menuIndex(mouseX, mouseY);
            fill(matrices, menuX - 1, menuY - 1, menuX + menuWidth + 1, menuY + menu.size() * MENU_ROW + 1, 0xFF587185);
            for (int i = 0; i < menu.size(); i++) {
                int y = menuY + i * MENU_ROW;
                String action = menu.get(i);
                fill(matrices, menuX, y, menuX + menuWidth, y + MENU_ROW, hover == i ? 0xFF32526B : 0xFF121A22);
                textRenderer.draw(matrices, translate(action), menuX + 7, y + 4,
                        action.equals("delete") || action.equals("empty_trash") ? 0xFF8888 : 0xFFFFFF);
            }
            matrices.pop();
        }
        return blocked ? null : tooltip;
    }
}

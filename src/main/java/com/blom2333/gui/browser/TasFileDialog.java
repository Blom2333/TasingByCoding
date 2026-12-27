package com.blom2333.gui.browser;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import org.lwjgl.glfw.GLFW;

import static com.blom2333.gui.browser.BrowserText.text;
import static com.blom2333.gui.browser.BrowserText.translate;

final class TasFileDialog extends DrawableHelper {
    enum Result { WAIT, CANCEL, CONFIRM }

    private static final int WIDTH = 244, HEIGHT = 100;
    private final TextRenderer font;
    private final String action;
    private TextFieldWidget input;
    private String error;
    private int left, top, width, height;

    TasFileDialog(TextRenderer font, String action, int width, int height) {
        this.font = font;
        this.action = action;
        resize(width, height);
    }

    void resize(int width, int height) {
        this.width = width;
        this.height = height;
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        if (!emptyingTrash()) {
            String value = input == null ? "" : input.getText();
            input = new TextFieldWidget(font, left + 10, top + 24, WIDTH - 20, 18,
                    text(action));
            input.setMaxLength(255);
            input.setText(value);
            input.setSelected(true);
            input.setFocusUnlocked(false);
            input.setChangedListener(text -> error = null);
        }
    }

    boolean emptyingTrash() {
        return action.equals("empty_trash");
    }

    boolean folder() {
        return action.equals("new_folder");
    }

    String name() {
        return input.getText();
    }

    void error(String key) {
        error = key;
    }

    void tick() {
        if (input != null) {
            input.tick();
        }
    }

    boolean charTyped(char character, int modifiers) {
        return input != null && input.charTyped(character, modifiers);
    }

    Result keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            return Result.CANCEL;
        }
        if (input != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                return Result.CONFIRM;
            }
            input.keyPressed(key, scanCode, modifiers);
        }
        return Result.WAIT;
    }

    private Result buttonAt(double x, double y) {
        if (y >= top + 72 && y < top + 91) {
            if (x >= left + 10 && x < left + 119) {
                return Result.CANCEL;
            }
            if (x >= left + 125 && x < left + WIDTH - 10) {
                return Result.CONFIRM;
            }
        }
        return Result.WAIT;
    }

    Result click(double x, double y) {
        if (input != null) {
            input.mouseClicked(x, y, 0);
        }
        return buttonAt(x, y);
    }

    void render(MatrixStack matrices, int x, int y, float delta) {
        fill(matrices, 0, 0, width, height, 0x66000000);
        fill(matrices, left, top, left + WIDTH, top + HEIGHT, 0xFA111922);
        int accent = emptyingTrash() ? 0xFFFF8888 : 0xFF99DDFF;
        fill(matrices, left, top, left + WIDTH, top + 1, accent);
        font.draw(matrices, translate(action), left + 10, top + 9, accent);
        if (input != null) {
            input.render(matrices, x, y, delta);
        } else {
            font.draw(matrices, "tbc/.trash/", left + 10, top + 28, 0xFFFFFF);
        }
        String hint = emptyingTrash() ? "confirm_empty" : folder() ? "folder_hint" : "file_hint";
        font.drawTrimmed(text(error == null ? hint : error),
                left + 10, top + 47, WIDTH - 20, error == null ? 0xBACADC : 0xFF8888);
        Result hover = buttonAt(x, y);
        fill(matrices, left + 10, top + 72, left + 119, top + 91, hover == Result.CANCEL ? 0xFF526577 : 0xFF2A3845);
        fill(matrices, left + 125, top + 72, left + WIDTH - 10, top + 91,
                emptyingTrash() ? (hover == Result.CONFIRM ? 0xFFB54C4C : 0xFF853838)
                        : (hover == Result.CONFIRM ? 0xFF4080AC : 0xFF305B79));
        drawCenteredString(matrices, font, translate("cancel"), left + 64, top + 78, 0xFFFFFF);
        drawCenteredString(matrices, font, translate(emptyingTrash() ? "purge" : "create"), left + 179, top + 78, 0xFFFFFF);
    }
}

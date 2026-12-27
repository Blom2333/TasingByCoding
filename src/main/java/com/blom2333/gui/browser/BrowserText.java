package com.blom2333.gui.browser;

import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.TranslatableText;

final class BrowserText {
    private static final String PREFIX = "tbc.gui.browser.";

    private BrowserText() {
    }

    static String translate(String key) {
        return I18n.translate(PREFIX + key);
    }

    static TranslatableText text(String key) {
        return new TranslatableText(PREFIX + key);
    }
}

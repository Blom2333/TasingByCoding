package com.blom2333.mixin.client;

import com.blom2333.TasingByCoding;
import net.minecraft.client.resource.language.LanguageDefinition;
import net.minecraft.client.resource.language.TranslationStorage;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Language;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

@Mixin(TranslationStorage.class)
public class MixinTranslationStorage {
    // Seed the mutable map before vanilla applies resource pack overrides.
    @ModifyVariable(
            method = "load(Lnet/minecraft/resource/ResourceManager;Ljava/util/List;)Lnet/minecraft/client/resource/language/TranslationStorage;",
            at = @At("STORE"), ordinal = 0
    )
    private static Map<String, String> loadTBCTranslations(Map<String, String> translations,
            ResourceManager manager, List<LanguageDefinition> languages) {
        // Vanilla supplies English first, then the selected language.
        for (LanguageDefinition language : languages) {
            String path = "/assets/tbc/lang/" + language.getCode() + ".json";
            try (InputStream stream = TasingByCoding.class.getResourceAsStream(path)) {
                if (stream != null) {
                    Language.load(stream, translations::put);
                }
            } catch (IOException | RuntimeException e) {
                TasingByCoding.LOGGER.warn("Failed to load translations from {}", path, e);
            }
        }
        return translations;
    }
}

package dev.zeffut.chunkbasemod.client.seed;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** The mod's language files, read from the classpath, and a way to translate components with one of them (tests). */
final class Languages {

    private Languages() {
    }

    /** The keys and texts of {@code assets/chunkbasemod/lang/<code>.json}, in file order. */
    static Map<String, String> load(String code) {
        String path = "/assets/chunkbasemod/lang/" + code + ".json";
        Map<String, String> texts = new LinkedHashMap<>();
        try (InputStream in = Languages.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing " + path);
            }
            Language.loadFromJson(in, texts::put);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return texts;
    }

    /** Components translate with the mod's {@code code} file until {@link #reset()}. */
    static void use(String code) {
        Map<String, String> texts = load(code);
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String fallback) {
                return texts.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return texts.containsKey(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return Language.DEFAULT_INSTANCE.getVisualOrder(text);
            }
        });
    }

    /** Back to the game's default language. */
    static void reset() {
        Language.inject(Language.DEFAULT_INSTANCE);
    }
}

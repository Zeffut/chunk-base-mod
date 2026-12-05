package dev.zeffut.chunkbasemod.fabric.gametest;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Test only: every line added to the chat, as given to the chat component ({@code ChatLogMixin}), until cleared. */
public final class ChatLog {

    private static final List<Component> LINES = new ArrayList<>();

    private ChatLog() {
    }

    public static synchronized void add(Component line) {
        LINES.add(line);
    }

    public static synchronized List<Component> lines() {
        return List.copyOf(LINES);
    }

    public static synchronized void clear() {
        LINES.clear();
    }
}

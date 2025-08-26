package dev.cbc.region.util;

import net.minecraft.text.Text;

public final class TextCompat {
    private TextCompat() {}

    public static Text of(String s) {
        // 1.20.1+ and 1.21.x: Text.literal exists and is remapped at runtime; avoid reflection.
        return Text.literal(s);
    }
}

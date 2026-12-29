package com.splitscreen;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Replaces the controller player's skin with a PNG file. Both games run this. */
public final class Skins {
    public static final ResourceLocation ID = new ResourceLocation("splitscreen", "guest_skin");
    private static String loadedPath;
    private static boolean loadedOk;

    /** True if this player has a custom skin that loaded correctly. */
    public static boolean applies(String playerName) {
        String guestName = Guest.ACTIVE ? Guest.NAME : Host.guestName();
        String path = Guest.ACTIVE ? Guest.SKIN : Host.guestSkin();
        return guestName != null && path != null && !path.isEmpty()
                && guestName.equalsIgnoreCase(playerName) && load(path);
    }

    public static String model() {
        boolean slim = Guest.ACTIVE ? Guest.SLIM : Host.guestSlim();
        return slim ? "slim" : "default";
    }

    private static boolean load(String path) {
        if (path.equals(loadedPath)) return loadedOk;
        loadedPath = path;
        loadedOk = false;
        try (InputStream in = Files.newInputStream(Path.of(path))) {
            NativeImage image = NativeImage.read(in);
            if (image.getWidth() != 64 || image.getHeight() != 64) {
                image.close();
                SplitscreenMod.LOGGER.warn("Skin must be a 64x64 PNG: {}", path);
                return false;
            }
            Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(image));
            loadedOk = true;
        } catch (IOException | RuntimeException e) {
            SplitscreenMod.LOGGER.warn("Could not load skin {}", path, e);
        }
        return loadedOk;
    }

    public static void reload() {
        loadedPath = null;
    }

    private Skins() {
    }
}

package com.splitscreen;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

/** Puts the two game windows next to each other. */
public final class Windows {
    private static final int TITLE_BAR = 32;
    private static final int TASKBAR = 48;

    public static void leaveFullscreen(Minecraft minecraft) {
        if (minecraft.getWindow().isFullscreen()) {
            minecraft.getWindow().toggleFullScreen();
        }
    }

    /** @param second false for the keyboard player (left/top), true for the controller player */
    public static void place(Minecraft minecraft, boolean second, boolean topBottom) {
        long window = minecraft.getWindow().getWindow();
        GLFWVidMode mode = GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor());
        if (mode == null) return;

        int screenHeight = mode.height() - TASKBAR;
        int width = topBottom ? mode.width() : mode.width() / 2;
        int height = topBottom ? screenHeight / 2 : screenHeight;
        int x = !topBottom && second ? width : 0;
        int y = topBottom && second ? height : 0;

        GLFW.glfwRestoreWindow(window);
        GLFW.glfwSetWindowSize(window, width, height - TITLE_BAR);
        GLFW.glfwSetWindowPos(window, x, y + TITLE_BAR);
    }

    private Windows() {
    }
}

package com.splitscreen;

import com.mojang.blaze3d.platform.InputConstants;
import com.splitscreen.mixin.KeyMappingAccessor;
import com.splitscreen.mixin.MouseHandlerAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

/** Reads the gamepad in the second game and turns it into game input. Runs every frame. */
public final class Controller {
    private static final float DEAD_ZONE = 0.18f;
    private static final float TRIGGER_PRESSED = 0.4f;
    private static final float LOOK_DEGREES_PER_SECOND = 200f;

    /** Read by InputConstantsMixin while a shift click is being made. */
    public static boolean fakeShift;

    private static int pad = -1;
    private static long lastFrame = System.nanoTime();
    private static final GLFWGamepadState state = GLFWGamepadState.create();

    private static final boolean[] down = new boolean[GLFW.GLFW_GAMEPAD_BUTTON_LAST + 1];
    private static final boolean[] before = new boolean[GLFW.GLFW_GAMEPAD_BUTTON_LAST + 1];
    private static boolean rt, lt, rtBefore, ltBefore;

    private static double cursorX, cursorY;
    private static Screen lastScreen;
    private static boolean leftHeld, rightHeld;
    private static boolean sprinting;

    public static void frame(Minecraft minecraft) {
        long now = System.nanoTime();
        float seconds = Math.min((now - lastFrame) / 1_000_000_000f, 0.05f);
        lastFrame = now;

        if (!open()) return;
        read();

        float lx = axis(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X);
        float ly = axis(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y);
        float rx = axis(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X);
        float ry = axis(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y);

        Screen screen = minecraft.screen;
        if (screen != lastScreen) {
            screenChanged(minecraft, screen);
        }

        if (screen != null) {
            menu(minecraft, screen, lx, ly, ry, seconds);
        } else if (minecraft.player != null) {
            game(minecraft, lx, ly, rx, ry, seconds);
        }
    }

    /** Finds a controller and reads its current state. */
    private static boolean open() {
        if (pad >= 0 && GLFW.glfwGetGamepadState(pad, state)) return true;
        if (pad >= 0) {
            pad = -1;
            releaseGameKeys(Minecraft.getInstance());
        }
        for (int id = GLFW.GLFW_JOYSTICK_1; id <= GLFW.GLFW_JOYSTICK_LAST; id++) {
            if (GLFW.glfwJoystickIsGamepad(id) && GLFW.glfwGetGamepadState(id, state)) {
                pad = id;
                return true;
            }
        }
        return false;
    }

    private static void read() {
        System.arraycopy(down, 0, before, 0, down.length);
        for (int i = 0; i < down.length; i++) {
            down[i] = state.buttons(i) == GLFW.GLFW_PRESS;
        }
        rtBefore = rt;
        ltBefore = lt;
        // Triggers rest at -1 and are fully pressed at 1
        rt = state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) > -0.2f;
        lt = state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER) > -0.2f;
    }

    private static float axis(int axis) {
        float value = state.axes(axis);
        if (Math.abs(value) < DEAD_ZONE) return 0;
        return Math.signum(value) * Math.min(1f, (Math.abs(value) - DEAD_ZONE) / (1f - DEAD_ZONE));
    }

    private static boolean pressed(int button) {
        return down[button] && !before[button];
    }

    private static boolean released(int button) {
        return !down[button] && before[button];
    }

    // ---- walking around ----

    private static void game(Minecraft minecraft, float lx, float ly, float rx, float ry, float seconds) {
        Options options = minecraft.options;

        // Squaring the stick gives fine aim near the middle. Entity.turn scales its input by 0.15.
        double scale = LOOK_DEGREES_PER_SECOND * seconds / 0.15;
        minecraft.player.turn(rx * Math.abs(rx) * scale, ry * Math.abs(ry) * scale);

        hold(options.keyUp, ly < -0.2f);
        hold(options.keyDown, ly > 0.2f);
        hold(options.keyLeft, lx < -0.2f);
        hold(options.keyRight, lx > 0.2f);

        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB)) sprinting = true;
        if (ly >= -0.2f) sprinting = false;
        hold(options.keySprint, sprinting);

        hold(options.keyJump, down[GLFW.GLFW_GAMEPAD_BUTTON_A]);
        hold(options.keyShift, down[GLFW.GLFW_GAMEPAD_BUTTON_B]);
        hold(options.keyAttack, rt);
        if (rt && !rtBefore) click(options.keyAttack);
        hold(options.keyUse, lt);
        if (lt && !ltBefore) click(options.keyUse);
        hold(options.keyPlayerList, down[GLFW.GLFW_GAMEPAD_BUTTON_BACK]);

        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_Y)) click(options.keyInventory);
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_X)) click(options.keySwapOffhand);
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN)) click(options.keyDrop);
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP)) click(options.keyTogglePerspective);
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB)) click(options.keyPickItem);

        Inventory inventory = minecraft.player.getInventory();
        int size = Inventory.getSelectionSize();
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)) {
            inventory.selected = (inventory.selected + 1) % size;
        }
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER)) {
            inventory.selected = (inventory.selected + size - 1) % size;
        }

        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_START)) {
            minecraft.setScreen(new PauseScreen(true));
        }
    }

    // ---- inventory and menus: a cursor moved by the controller ----

    private static void screenChanged(Minecraft minecraft, Screen screen) {
        if (screen == null) {
            leftHeld = rightHeld = false;
        } else if (lastScreen == null) {
            releaseGameKeys(minecraft);
            cursorX = minecraft.getWindow().getScreenWidth() / 2.0;
            cursorY = minecraft.getWindow().getScreenHeight() / 2.0;
            move(minecraft);
        }
        lastScreen = screen;
    }

    private static void menu(Minecraft minecraft, Screen screen, float lx, float ly, float scroll, float seconds) {
        double width = minecraft.getWindow().getScreenWidth();
        double height = minecraft.getWindow().getScreenHeight();

        double speed = width * 0.6 * seconds;
        double dx = lx * Math.abs(lx) * speed;
        double dy = ly * Math.abs(ly) * speed;

        // The d-pad jumps exactly one inventory slot (18 GUI pixels).
        double slot = 18.0 * width / minecraft.getWindow().getGuiScaledWidth();
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT)) dx -= slot;
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT)) dx += slot;
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP)) dy -= slot;
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN)) dy += slot;

        if (dx != 0 || dy != 0) {
            double newX = Mth.clamp(cursorX + dx, 0, width - 1);
            double newY = Mth.clamp(cursorY + dy, 0, height - 1);
            cursorX = newX;
            cursorY = newY;
            move(minecraft);
        }

        // A = left click (hold to drag), X = right click, Y = shift click, B = close.
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_A)) {
            leftHeld = true;
            mouse(minecraft, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS, 0);
        }
        if (leftHeld && released(GLFW.GLFW_GAMEPAD_BUTTON_A)) {
            leftHeld = false;
            mouse(minecraft, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE, 0);
        }
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_X)) {
            rightHeld = true;
            mouse(minecraft, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS, 0);
        }
        if (rightHeld && released(GLFW.GLFW_GAMEPAD_BUTTON_X)) {
            rightHeld = false;
            mouse(minecraft, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE, 0);
        }
        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_Y)) {
            fakeShift = true;
            try {
                mouse(minecraft, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS, GLFW.GLFW_MOD_SHIFT);
                mouse(minecraft, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE, GLFW.GLFW_MOD_SHIFT);
            } finally {
                fakeShift = false;
            }
        }

        if (scroll != 0) {
            ((MouseHandlerAccessor) minecraft.mouseHandler)
                    .splitscreen$onScroll(minecraft.getWindow().getWindow(), 0, -scroll * seconds * 8);
        }

        if (pressed(GLFW.GLFW_GAMEPAD_BUTTON_B) || pressed(GLFW.GLFW_GAMEPAD_BUTTON_START)) {
            screen.onClose();
        }
    }

    private static void move(Minecraft minecraft) {
        ((MouseHandlerAccessor) minecraft.mouseHandler)
                .splitscreen$onMove(minecraft.getWindow().getWindow(), cursorX, cursorY);
    }

    private static void mouse(Minecraft minecraft, int button, int action, int modifiers) {
        ((MouseHandlerAccessor) minecraft.mouseHandler)
                .splitscreen$onPress(minecraft.getWindow().getWindow(), button, action, modifiers);
    }

    /** A white arrow drawn over menus. */
    public static void drawCursor(Minecraft minecraft, GuiGraphics graphics) {
        if (pad < 0) return;
        int x = (int) (cursorX * minecraft.getWindow().getGuiScaledWidth() / minecraft.getWindow().getScreenWidth());
        int y = (int) (cursorY * minecraft.getWindow().getGuiScaledHeight() / minecraft.getWindow().getScreenHeight());
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000); // above items and tooltips
        for (int row = 0; row < 9; row++) {
            graphics.fill(x - 1, y + row - 1, x + row + 2, y + row + 2, 0xFF000000);
        }
        for (int row = 0; row < 9; row++) {
            graphics.fill(x, y + row, x + row + 1, y + row + 1, 0xFFFFFFFF);
        }
        graphics.pose().popPose();
    }

    // ---- key helpers ----

    private static void hold(KeyMapping key, boolean isDown) {
        ((KeyMappingAccessor) key).splitscreen$setDown(isDown);
    }

    private static void click(KeyMapping key) {
        KeyMappingAccessor access = (KeyMappingAccessor) key;
        access.splitscreen$setClickCount(access.splitscreen$getClickCount() + 1);
    }

    private static void releaseGameKeys(Minecraft minecraft) {
        Options o = minecraft.options;
        for (KeyMapping key : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift,
                o.keySprint, o.keyAttack, o.keyUse, o.keyPlayerList}) {
            hold(key, false);
        }
        sprinting = false;
    }

    private Controller() {
    }
}

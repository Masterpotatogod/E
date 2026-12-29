package com.splitscreen;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Mod("splitscreen")
public class SplitscreenMod {
    public static final Logger LOGGER = LoggerFactory.getLogger("splitscreen");

    private int guestTicks;
    private boolean guestWasInWorld;

    public SplitscreenMod() {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        if (Guest.ACTIVE) {
            initGuest();
        } else {
            initHost();
        }
    }

    private void initGuest() {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent event) -> {
            if (event.phase == TickEvent.Phase.START) Controller.frame(Minecraft.getInstance());
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.options.pauseOnLostFocus = false;
            if (guestTicks == 40) Windows.place(minecraft, true, Guest.TOP_BOTTOM);
            if (guestTicks <= 40) guestTicks++;

            // When the host leaves the world, close the second game.
            if (minecraft.level != null) {
                guestWasInWorld = true;
            } else if (guestWasInWorld) {
                minecraft.stop();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event) ->
                Controller.drawCursor(Minecraft.getInstance(), event.getGuiGraphics()));
    }

    private void initHost() {
        Config.load();
        try {
            Files.createDirectories(FMLPaths.CONFIGDIR.get().resolve("splitscreen-skins"));
        } catch (IOException e) {
            LOGGER.warn("Could not create the skins folder", e);
        }

        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase != TickEvent.Phase.END) return;
            if (Host.running()) Minecraft.getInstance().options.pauseOnLostFocus = false;
            Host.tick(Minecraft.getInstance());
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> Host.stop());
        MinecraftForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> Host.stop());
        MinecraftForge.EVENT_BUS.addListener(this::registerCommands);
    }

    private void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("splitscreen")
                        .then(Commands.literal("start").executes(c -> {
                            Component message = Host.start(Minecraft.getInstance());
                            c.getSource().sendSuccess(() -> message, false);
                            return 1;
                        }))
                        .then(Commands.literal("stop").executes(c -> {
                            Host.stop();
                            return say(c.getSource(), "Player 2 closed.");
                        }))
                        .then(Commands.literal("name")
                                .then(Commands.argument("name", StringArgumentType.word()).executes(c ->
                                        setName(c.getSource(), StringArgumentType.getString(c, "name")))))
                        .then(Commands.literal("skin")
                                .then(Commands.argument("file", StringArgumentType.greedyString()).executes(c ->
                                        setSkin(c.getSource(), StringArgumentType.getString(c, "file")))))
                        .then(Commands.literal("model")
                                .then(Commands.literal("wide").executes(c -> setSlim(c.getSource(), false)))
                                .then(Commands.literal("slim").executes(c -> setSlim(c.getSource(), true))))
                        .then(Commands.literal("layout")
                                .then(Commands.literal("sidebyside").executes(c -> setLayout(c.getSource(), false)))
                                .then(Commands.literal("topbottom").executes(c -> setLayout(c.getSource(), true))))
                        .then(Commands.literal("guestcommands")
                                .then(Commands.argument("allow", BoolArgumentType.bool()).executes(c -> {
                                    Config.guestCommands = BoolArgumentType.getBool(c, "allow");
                                    Config.save();
                                    return say(c.getSource(), "Saved. Applies the next time the world is opened.");
                                }))));
    }

    private static int say(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int setName(CommandSourceStack source, String name) {
        if (!name.matches("[A-Za-z0-9_]{3,16}")) {
            source.sendFailure(Component.literal("Names are 3 to 16 letters, numbers or _"));
            return 0;
        }
        Config.name = name;
        Config.save();
        return say(source, "Player 2 is now called " + name + restartNote());
    }

    private static int setSkin(CommandSourceStack source, String input) {
        String text = input.trim().replace("\"", "");
        if (text.equalsIgnoreCase("none")) {
            Config.skin = "";
            Config.save();
            return say(source, "Skin removed." + restartNote());
        }
        // A bare file name is looked up in config/splitscreen-skins
        Path folder = FMLPaths.CONFIGDIR.get().resolve("splitscreen-skins");
        Path file = folder.resolve(text);
        if (!Files.isRegularFile(file)) {
            source.sendFailure(Component.literal("File not found: " + file));
            return 0;
        }
        Config.skin = file.toAbsolutePath().toString();
        Config.save();
        return say(source, "Player 2 skin set (needs a 64x64 PNG)." + restartNote());
    }

    private static int setSlim(CommandSourceStack source, boolean slim) {
        Config.slim = slim;
        Config.save();
        return say(source, "Model saved." + restartNote());
    }

    private static int setLayout(CommandSourceStack source, boolean topBottom) {
        Config.topBottom = topBottom;
        Config.save();
        return say(source, "Layout saved." + restartNote());
    }

    private static String restartNote() {
        return Host.running() ? " Use /splitscreen stop, then start, to apply it." : "";
    }
}

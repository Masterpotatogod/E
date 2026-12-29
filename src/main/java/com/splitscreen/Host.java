package com.splitscreen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Runs in the keyboard player's game: opens the world and starts the controller player's game. */
public final class Host {
    private static Process process;
    private static String name;
    private static String skin;
    private static boolean slim;
    private static int placeInTicks = -1;

    public static boolean running() {
        return process != null && process.isAlive();
    }

    /** Null unless a controller player has been started. */
    public static String guestName() {
        return running() ? name : null;
    }

    public static String guestSkin() {
        return skin;
    }

    public static boolean guestSlim() {
        return slim;
    }

    public static Component start(Minecraft minecraft) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null) return Component.literal("Open a singleplayer world first.");
        if (running()) return Component.literal("Player 2 is already running.");
        if (minecraft.player.getGameProfile().getName().equalsIgnoreCase(Config.name)) {
            return Component.literal("Player 2 needs a different name from yours.");
        }

        if (!server.isPublished()) {
            int port;
            try (ServerSocket socket = new ServerSocket(0)) {
                port = socket.getLocalPort();
            } catch (IOException e) {
                return Component.literal("No free network port: " + e.getMessage());
            }
            if (!server.publishServer(null, Config.guestCommands, port)) {
                return Component.literal("Could not open the world to LAN.");
            }
        }

        name = Config.name;
        skin = Config.skin;
        slim = Config.slim;
        Skins.reload();

        try {
            process = launch(minecraft, server.getPort());
        } catch (IOException e) {
            SplitscreenMod.LOGGER.error("Could not start the second game", e);
            return Component.literal("Could not start player 2: " + e.getMessage());
        }

        Windows.leaveFullscreen(minecraft);
        placeInTicks = 20;
        return Component.literal("Starting " + name + ". Loading takes a while. Click back on your own window after it opens.");
    }

    public static void tick(Minecraft minecraft) {
        if (placeInTicks >= 0 && placeInTicks-- == 0) {
            Windows.place(minecraft, false, Config.topBottom);
        }
    }

    public static void stop() {
        if (process != null) {
            process.destroy();
            process = null;
        }
    }

    private static Process launch(Minecraft minecraft, int port) throws IOException {
        Path gameDir = FMLPaths.GAMEDIR.get().toAbsolutePath();
        Path guestDir = gameDir.resolve("splitscreen-guest");
        Files.createDirectories(guestDir);
        writeGuestOptions(gameDir, guestDir);
        copyMods(gameDir.resolve("mods"), guestDir.resolve("mods"));

        List<String> command = new ArrayList<>();
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        command.add(Path.of(System.getProperty("java.home"), "bin", windows ? "javaw.exe" : "java").toString());

        for (String arg : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
            if (!arg.startsWith("-agentlib:jdwp") && !arg.startsWith("-Dsplitscreen.")) command.add(arg);
        }
        command.add("-Dsplitscreen.guest=true");
        command.add("-Dsplitscreen.name=" + name);
        command.add("-Dsplitscreen.skin=" + skin);
        command.add("-Dsplitscreen.slim=" + slim);
        command.add("-Dsplitscreen.topBottom=" + Config.topBottom);
        command.add("cpw.mods.bootstraplauncher.BootstrapLauncher");

        var versions = FMLLoader.versionInfo();
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        command.addAll(List.of(
                "--launchTarget", "forgeclient",
                "--fml.forgeVersion", versions.forgeVersion(),
                "--fml.mcVersion", versions.mcVersion(),
                "--fml.forgeGroup", versions.forgeGroup(),
                "--fml.mcpVersion", versions.mcpVersion(),
                "--version", versions.mcVersion() + "-forge-" + versions.forgeVersion(),
                "--assetsDir", launchArgument("--assetsDir"),
                "--assetIndex", launchArgument("--assetIndex"),
                "--username", name,
                "--uuid", uuid.toString().replace("-", "")));
        command.addAll(List.of(
                "--accessToken", "0",
                "--userType", "legacy",
                "--gameDir", guestDir.toString(),
                "--quickPlayMultiplayer", "127.0.0.1:" + port));

        ProcessBuilder builder = new ProcessBuilder(command);
        // Passed as a variable because the class path can be too long for a Windows command line.
        builder.environment().put("CLASSPATH", absoluteClassPath());
        builder.redirectErrorStream(true);
        builder.redirectOutput(guestDir.resolve("guest-output.log").toFile());
        return builder.start();
    }

    /** Reads one value from this game's own start command. The value may contain spaces. */
    private static String launchArgument(String key) throws IOException {
        Matcher m = Pattern.compile(key + " (.+?)(?= --|$)").matcher(System.getProperty("sun.java.command", ""));
        if (!m.find()) throw new IOException("This launcher hides " + key + ". Use the official Minecraft Launcher.");
        return m.group(1);
    }

    /** The second game has its own folder, so it needs its own copy of the mods. */
    private static void copyMods(Path from, Path to) throws IOException {
        Files.createDirectories(to);
        try (Stream<Path> old = Files.list(to)) {
            for (Path file : old.filter(f -> f.toString().endsWith(".jar")).toList()) Files.delete(file);
        }
        if (!Files.isDirectory(from)) return;
        try (Stream<Path> mods = Files.list(from)) {
            for (Path file : mods.filter(f -> f.toString().endsWith(".jar")).toList()) {
                Files.copy(file, to.resolve(file.getFileName()));
            }
        }
    }

    private static String absoluteClassPath() {
        List<String> entries = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            entries.add(new File(entry).getAbsolutePath());
        }
        return String.join(File.pathSeparator, entries);
    }

    /** Copies your options and changes what the second game needs to differ. */
    private static void writeGuestOptions(Path gameDir, Path guestDir) throws IOException {
        Path source = guestDir.resolve("options.txt");
        if (!Files.exists(source)) source = gameDir.resolve("options.txt");

        List<String> forced = List.of(
                "fullscreen:false",
                "pauseOnLostFocus:false",
                "onboardAccessibility:false",
                "skipMultiplayerWarning:true",
                "soundCategory_master:0.0"); // otherwise every sound plays twice

        List<String> lines = new ArrayList<>(Files.exists(source) ? Files.readAllLines(source) : List.of());
        for (String setting : forced) {
            String key = setting.substring(0, setting.indexOf(':') + 1);
            lines.removeIf(line -> line.startsWith(key));
            lines.add(setting);
        }
        Files.write(guestDir.resolve("options.txt"), lines);
    }

    private Host() {
    }
}

package com.tiertagger.update;

import java.nio.file.Path;

/** Short-lived stand-in for Minecraft: starts the real helper, then exits. */
public final class UpdaterLaunchDriver {
    private UpdaterLaunchDriver() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            throw new IllegalArgumentException("Expected mods directory, current JAR, pending JAR, and target JAR");
        }
        UpdateInstaller.launchDeferredInstaller(
                Path.of(args[0]), Path.of(args[1]), Path.of(args[2]), Path.of(args[3]));
        System.out.println("Updater helper accepted the staged update; simulated Minecraft is exiting");
    }
}


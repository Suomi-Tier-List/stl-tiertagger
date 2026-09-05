package com.tiertagger.update;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

/**
 * Exercises the production helper launch and post-process JAR swap in an
 * isolated mods directory. Nothing under a real Minecraft directory is used.
 */
public final class UpdaterHandoffHarness {
    private UpdaterHandoffHarness() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Expected built mod JAR and test output directory");
        }

        Path builtJar = Path.of(args[0]).toAbsolutePath().normalize();
        Path outputRoot = Path.of(args[1]).toAbsolutePath().normalize();
        if (!Files.isRegularFile(builtJar)) throw new IOException("Built mod JAR is missing: " + builtJar);
        resetDedicatedTestDirectory(outputRoot);

        Path mods = Files.createDirectories(outputRoot.resolve("game/mods"));
        Path current = mods.resolve("suomitiertagger-6.8.0-test.jar");
        Path pending = mods.resolve(".suomitiertagger-update-handoff.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.8.1-test.jar");
        Files.copy(builtJar, current);
        Files.copy(builtJar, pending);

        // The network/checksum path has focused tests; confirm this fixture is
        // still a valid Fabric update before exercising the shutdown handoff.
        UpdateInstaller.validateJarMetadata(pending, "6.8.0", "26.2");

        Process child = new ProcessBuilder(
                javaExecutable().toString(),
                "-cp", System.getProperty("java.class.path"),
                UpdaterLaunchDriver.class.getName(),
                mods.toString(), current.toString(), pending.toString(), target.toString())
                .redirectErrorStream(true)
                .redirectOutput(outputRoot.resolve("launcher-output.log").toFile())
                .start();
        if (!child.waitFor(15, TimeUnit.SECONDS)) {
            child.destroyForcibly();
            throw new IOException("Simulated Minecraft process did not exit");
        }
        if (child.exitValue() != 0) {
            throw new IOException("Simulated Minecraft process failed; see launcher-output.log");
        }

        Path resultMarker = mods.resolve(UpdateFinisher.RESULT_FILE);
        waitForFile(resultMarker, Duration.ofSeconds(15));
        String result = Files.readString(resultMarker, StandardCharsets.UTF_8);
        String diagnostics = Files.readString(mods.resolve(UpdateFinisher.DIAGNOSTIC_FILE), StandardCharsets.UTF_8);
        require(result.startsWith("SUCCESS"), "Helper result was not successful: " + result);
        require(result.contains("Active SuomiTierTagger JARs: 1"), "Single-active-JAR result is missing");
        require(diagnostics.contains("Helper ready"), "Helper readiness diagnostic is missing");
        require(diagnostics.contains("Minecraft exited"), "Shutdown handoff diagnostic is missing");
        require(Files.isRegularFile(target), "Updated target JAR is missing");
        require(!Files.exists(current), "Old active JAR still exists");
        require(!Files.exists(pending), "Pending JAR still exists");
        require(!Files.exists(mods.resolve(UpdateFinisher.PENDING_FILE)), "Pending marker still exists");
        try (var files = Files.list(mods)) {
            long activeNamedJars = files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .count();
            require(activeNamedJars == 1, "Expected exactly one active JAR, found " + activeNamedJars);
        }

        System.out.println("AUTO UPDATE HANDOFF TEST PASSED");
        System.out.println("Test platform: " + outputRoot);
        System.out.println("Result marker: " + resultMarker);
        System.out.println("Diagnostics: " + mods.resolve(UpdateFinisher.DIAGNOSTIC_FILE));
    }

    private static Path javaExecutable() {
        String executable = System.getProperty("os.name", "").toLowerCase().contains("win")
                ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable).toAbsolutePath().normalize();
    }

    private static void waitForFile(Path path, Duration timeout) throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        while (!Files.isRegularFile(path) && Instant.now().isBefore(deadline)) {
            Thread.sleep(100L);
        }
        if (!Files.isRegularFile(path)) throw new IOException("Timed out waiting for " + path);
    }

    private static void resetDedicatedTestDirectory(Path outputRoot) throws IOException {
        Path normalized = outputRoot.toAbsolutePath().normalize();
        if (!normalized.getFileName().toString().equals("updater-handoff-test")) {
            throw new IOException("Refusing to reset unexpected test directory: " + normalized);
        }
        if (Files.exists(normalized)) {
            try (var paths = Files.walk(normalized)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        Files.createDirectories(normalized);
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }
}

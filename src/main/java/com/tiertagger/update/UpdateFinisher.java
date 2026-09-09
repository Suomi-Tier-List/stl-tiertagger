package com.tiertagger.update;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/**
 * Completes a staged update in a separate JVM after Minecraft exits.
 * Windows keeps the running mod JAR locked until then.
 */
public final class UpdateFinisher {
    static final String PENDING_FILE = ".suomitiertagger-update-pending.txt";
    static final String RESULT_FILE = ".suomitiertagger-update-result.txt";
    static final String DIAGNOSTIC_FILE = ".suomitiertagger-update.log";
    private static final long INSTALL_RETRY_TIMEOUT_MILLIS = 120_000L;
    private static final long INSTALL_RETRY_DELAY_MILLIS = 250L;
    private static final Pattern MOD_ID_PATTERN = Pattern.compile(
            "\\\"id\\\"\\s*:\\s*\\\"suomitiertagger\\\"");

    private UpdateFinisher() {}

    public static void main(String[] args) {
        Path helperDirectory = null;
        Path modsDirectory = null;
        try {
            if (args.length != 6) {
                throw new IllegalArgumentException("Expected parent PID, helper directory, mods directory, current JAR, pending JAR, and target JAR");
            }

            long parentPid = Long.parseLong(args[0]);
            helperDirectory = Path.of(args[1]).toAbsolutePath().normalize();
            modsDirectory = Path.of(args[2]).toAbsolutePath().normalize();
            Path currentJar = Path.of(args[3]);
            Path pendingJar = Path.of(args[4]);
            Path targetJar = Path.of(args[5]);

            writePending(modsDirectory, "READY", currentJar, pendingJar, targetJar);
            appendDiagnostic(modsDirectory, "Helper ready; waiting for Minecraft process " + parentPid);
            waitForExit(parentPid);
            appendDiagnostic(modsDirectory, "Minecraft exited; starting deferred install");
            FinishResult result = finishInstallAfterExit(modsDirectory, currentJar, pendingJar, targetJar);
            String success = "SUCCESS\nInstalled: " + result.installedJar()
                    + "\nDisabled: " + result.disabledOldJar()
                    + "\nActive SuomiTierTagger JARs: " + result.activeJarCount()
                    + "\nDiagnostics: " + modsDirectory.resolve(DIAGNOSTIC_FILE);
            try {
                writeResult(modsDirectory, success);
                Files.deleteIfExists(modsDirectory.resolve(PENDING_FILE));
            } catch (IOException markerError) {
                System.err.println("[SuomiTierTagger] Update installed, but status marker failed: "
                        + safeMessage(markerError));
            }
            try {
                appendDiagnostic(modsDirectory,
                        "Install completed and exactly one active SuomiTierTagger JAR was verified");
            } catch (IOException logError) {
                System.err.println("[SuomiTierTagger] Update installed, but diagnostic write failed: "
                        + safeMessage(logError));
            }
        } catch (Throwable error) {
            if (modsDirectory != null) {
                try {
                    appendDiagnostic(modsDirectory, "Install failed: " + describeThrowable(error));
                } catch (IOException ignored) {
                }
                try {
                    writeResult(modsDirectory, "FAILED\n" + describeThrowable(error)
                            + "\nDiagnostics: " + modsDirectory.resolve(DIAGNOSTIC_FILE));
                } catch (IOException ignored) {
                }
            }
        } finally {
            scheduleHelperCleanup(helperDirectory);
        }
    }

    /** Reads helper state for a dismissible next-launch reminder. */
    public static PreviousUpdateStatus readPreviousStatus(Path modsDirectory) {
        if (modsDirectory == null) return null;
        Path normalizedMods = modsDirectory.toAbsolutePath().normalize();
        Path result = normalizedMods.resolve(RESULT_FILE);
        Path pending = normalizedMods.resolve(PENDING_FILE);
        try {
            if (Files.isRegularFile(result)) {
                String message = Files.readString(result);
                PreviousUpdateState state = message.startsWith("SUCCESS")
                        ? PreviousUpdateState.SUCCESS : PreviousUpdateState.FAILED;
                System.out.println("[SuomiTierTagger] Deferred update result:\n" + message);
                return new PreviousUpdateStatus(state, message, normalizedMods.resolve(DIAGNOSTIC_FILE));
            }
            if (Files.isRegularFile(pending)) {
                String message = Files.readString(pending);
                System.err.println("[SuomiTierTagger] A pending update was left behind:\n" + message);
                return new PreviousUpdateStatus(
                        PreviousUpdateState.PENDING, message, normalizedMods.resolve(DIAGNOSTIC_FILE));
            }
        } catch (IOException error) {
            System.err.println("[SuomiTierTagger] Could not read deferred update result: " + safeMessage(error));
        }
        return null;
    }

    public static void dismissPreviousStatus(Path modsDirectory) {
        if (modsDirectory == null) return;
        Path normalizedMods = modsDirectory.toAbsolutePath().normalize();
        try {
            Files.deleteIfExists(normalizedMods.resolve(RESULT_FILE));
            Files.deleteIfExists(normalizedMods.resolve(PENDING_FILE));
        } catch (IOException error) {
            System.err.println("[SuomiTierTagger] Could not dismiss update result: " + safeMessage(error));
        }
    }

    static FinishResult finishInstall(
            Path modsDirectory,
            Path currentJar,
            Path pendingJar,
            Path targetJar
    ) throws IOException {
        Path normalizedMods = modsDirectory.toAbsolutePath().normalize();
        Path normalizedCurrent = requireManagedPath(currentJar, normalizedMods, ".jar");
        Path normalizedPending = requireManagedPath(pendingJar, normalizedMods, ".jar.pending");
        Path normalizedTarget = requireManagedPath(targetJar, normalizedMods, ".jar");

        if (normalizedCurrent.equals(normalizedTarget)) {
            throw new IOException("Current and target update JAR paths are identical");
        }
        boolean pendingExists = Files.isRegularFile(normalizedPending);
        boolean currentExists = Files.isRegularFile(normalizedCurrent);
        boolean targetExists = Files.isRegularFile(normalizedTarget);
        Path previouslyDisabled = findPreviouslyDisabledJar(normalizedCurrent);

        // Recover cleanly if an earlier attempt completed one or both moves but
        // was interrupted before it could write the result marker.
        if (targetExists && !pendingExists && !currentExists && previouslyDisabled != null) {
            return verifyInstalledJar(normalizedMods, normalizedTarget, previouslyDisabled);
        }
        if (!currentExists && pendingExists && !targetExists && previouslyDisabled != null) {
            atomicMove(normalizedPending, normalizedTarget);
            return verifyInstalledJar(normalizedMods, normalizedTarget, previouslyDisabled);
        }
        if (!pendingExists) throw new IOException("Pending update JAR is missing");
        if (!currentExists) throw new IOException("Current mod JAR is missing");
        if (Files.exists(normalizedTarget)) throw new IOException("Update target already exists");

        Path disabledOldJar = uniqueDisabledPath(normalizedCurrent);
        atomicMove(normalizedCurrent, disabledOldJar);
        try {
            atomicMove(normalizedPending, normalizedTarget);
        } catch (IOException installFailure) {
            try {
                if (Files.exists(disabledOldJar) && !Files.exists(normalizedCurrent)) {
                    atomicMove(disabledOldJar, normalizedCurrent);
                }
            } catch (IOException restoreFailure) {
                installFailure.addSuppressed(restoreFailure);
            }
            throw installFailure;
        }

        return verifyInstalledJar(normalizedMods, normalizedTarget, disabledOldJar);
    }

    private static FinishResult verifyInstalledJar(Path modsDirectory, Path targetJar, Path disabledOldJar)
            throws IOException {
        List<Path> activeJars = findActiveModJars(modsDirectory);
        if (activeJars.size() != 1 || !activeJars.getFirst().equals(targetJar)) {
            throw new IOException("Expected exactly the installed SuomiTierTagger JAR to remain active, found "
                    + activeJars.size() + ": " + activeJars);
        }
        return new FinishResult(targetJar, disabledOldJar, activeJars.size());
    }

    private static void waitForExit(long parentPid) throws InterruptedException {
        ProcessHandle parent = ProcessHandle.of(parentPid).orElse(null);
        while (parent != null && parent.isAlive()) {
            Thread.sleep(250L);
        }
    }

    private static FinishResult finishInstallAfterExit(
            Path modsDirectory,
            Path currentJar,
            Path pendingJar,
            Path targetJar
    ) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS
                .toNanos(INSTALL_RETRY_TIMEOUT_MILLIS);
        IOException lastFailure;
        int attempts = 0;
        do {
            try {
                attempts++;
                return finishInstall(modsDirectory, currentJar, pendingJar, targetJar);
            } catch (IOException failure) {
                lastFailure = failure;
                appendDiagnostic(modsDirectory, "Install attempt " + attempts + " failed: "
                        + describeThrowable(failure));
                if (System.nanoTime() >= deadline) break;
                long delay = attempts <= 40 ? INSTALL_RETRY_DELAY_MILLIS : 1_000L;
                Thread.sleep(delay);
            }
        } while (true);
        throw new IOException("Timed out after " + INSTALL_RETRY_TIMEOUT_MILLIS
                + " ms waiting to finish the update (" + attempts + " attempts)", lastFailure);
    }

    static void writePending(Path modsDirectory, String state, Path currentJar, Path pendingJar, Path targetJar)
            throws IOException {
        String content = state + "\nCreated: " + Instant.now()
                + "\nCurrent: " + currentJar.toAbsolutePath().normalize()
                + "\nPending: " + pendingJar.toAbsolutePath().normalize()
                + "\nTarget: " + targetJar.toAbsolutePath().normalize()
                + "\nDiagnostics: " + modsDirectory.toAbsolutePath().normalize().resolve(DIAGNOSTIC_FILE);
        atomicWrite(modsDirectory.toAbsolutePath().normalize().resolve(PENDING_FILE), content);
    }

    static void appendDiagnostic(Path modsDirectory, String message) throws IOException {
        if (modsDirectory == null) return;
        Files.writeString(modsDirectory.toAbsolutePath().normalize().resolve(DIAGNOSTIC_FILE),
                Instant.now() + " " + message + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
    }

    private static List<Path> findActiveModJars(Path modsDirectory) throws IOException {
        List<Path> matches = new ArrayList<>();
        try (var files = Files.list(modsDirectory)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
                try (JarFile jar = new JarFile(file.toFile())) {
                    JarEntry metadata = jar.getJarEntry("fabric.mod.json");
                    if (metadata == null) continue;
                    byte[] metadataBytes;
                    try (var input = jar.getInputStream(metadata)) {
                        metadataBytes = input.readNBytes(1_048_577);
                    }
                    if (metadataBytes.length > 1_048_576) continue;
                    String json = new String(metadataBytes, java.nio.charset.StandardCharsets.UTF_8);
                    if (MOD_ID_PATTERN.matcher(json).find()) matches.add(file.toAbsolutePath().normalize());
                } catch (IOException ignored) {
                    // An unrelated broken JAR is Fabric's concern; it is not an active copy of this mod.
                }
            }
        }
        return matches;
    }

    private static Path findPreviouslyDisabledJar(Path currentJar) throws IOException {
        Path parent = currentJar.getParent();
        if (parent == null || !Files.isDirectory(parent)) return null;
        String prefix = currentJar.getFileName() + ".disabled";
        try (var files = Files.list(parent)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equals(prefix)
                            || path.getFileName().toString().startsWith(prefix + "."))
                    .findFirst().orElse(null);
        }
    }

    private static Path requireManagedPath(Path path, Path modsDirectory, String suffix) throws IOException {
        if (path == null) throw new IOException("Update path is missing");
        Path normalized = path.toAbsolutePath().normalize();
        if (normalized.getParent() == null || !normalized.getParent().equals(modsDirectory)) {
            throw new IOException("Update path escapes mods directory");
        }
        if (!normalized.getFileName().toString().endsWith(suffix)) {
            throw new IOException("Update path has unexpected filename");
        }
        return normalized;
    }

    private static Path uniqueDisabledPath(Path currentJar) {
        String base = currentJar.getFileName() + ".disabled";
        Path candidate = currentJar.resolveSibling(base);
        int suffix = 1;
        while (Files.exists(candidate)) {
            candidate = currentJar.resolveSibling(base + "." + suffix++);
        }
        return candidate;
    }

    private static void atomicMove(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target);
        }
    }

    private static void writeResult(Path modsDirectory, String message) throws IOException {
        Path normalizedMods = modsDirectory.toAbsolutePath().normalize();
        atomicWrite(normalizedMods.resolve(RESULT_FILE), message);
    }

    private static void atomicWrite(Path target, String message) throws IOException {
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temporary, message);
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException error) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static String describeThrowable(Throwable error) {
        StringBuilder description = new StringBuilder(safeMessage(error));
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            description.append(" | Caused by: ").append(safeMessage(cause));
        }
        for (Throwable suppressed : error.getSuppressed()) {
            description.append(" | Suppressed: ").append(safeMessage(suppressed));
        }
        return description.toString();
    }

    private static void scheduleHelperCleanup(Path helperDirectory) {
        if (helperDirectory == null) return;
        try {
            Path normalized = helperDirectory.toAbsolutePath().normalize();
            Path tempRoot = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
            if (normalized.getParent() == null
                    || !normalized.getParent().equals(tempRoot)
                    || !normalized.getFileName().toString().startsWith("suomitiertagger-update-helper-")) {
                return;
            }

            normalized.toFile().deleteOnExit();
            try (var children = Files.list(normalized)) {
                children.forEach(path -> path.toFile().deleteOnExit());
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    public enum PreviousUpdateState { SUCCESS, FAILED, PENDING }

    public record PreviousUpdateStatus(PreviousUpdateState state, String details, Path diagnosticFile) {}

    record FinishResult(Path installedJar, Path disabledOldJar, int activeJarCount) {}
}

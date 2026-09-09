package com.tiertagger.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UpdateInstallerTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void verifiesExpectedHashesAndRejectsMismatch() throws IOException {
        Path file = temporaryDirectory.resolve("update.jar");
        Files.writeString(file, "verified update", StandardCharsets.UTF_8);

        assertDoesNotThrow(() -> UpdateInstaller.verifyHash(file, "SHA-256",
                "59f19f34399b14e5f1628642e9ce341d660094ba76898e4db6b1875f525b6a6a"));
        assertDoesNotThrow(() -> UpdateInstaller.verifyHash(file, "SHA-512",
                "475ce9ffbf5a4de2b7640d459c02c74a7b76c4d1153083b394de8dbf326fa5c3"
                        + "8632d9e3e2cffbcefa7f9f3f19a10ac113a44d896975320a54adb0171a211184"));
        assertThrows(IOException.class, () -> UpdateInstaller.verifyHash(file, "SHA-256",
                "0000000000000000000000000000000000000000000000000000000000000000"));
        assertThrows(IOException.class, () -> UpdateInstaller.verifyHash(file, "SHA-512", null));
    }

    @Test
    void validatesFabricJarIdentityVersionAndMinecraftTarget() throws IOException {
        Path valid = createJar("suomitiertagger", "6.4.0+mc1.21.11", "1.21.11");
        assertDoesNotThrow(() -> UpdateInstaller.validateJarMetadata(valid, "6.4.0", "1.21.11"));

        Path wrongId = createJar("other-mod", "6.4.0+mc1.21.11", "1.21.11");
        Path wrongVersion = createJar("suomitiertagger", "6.5.0+mc1.21.11", "1.21.11");
        Path wrongMinecraft = createJar("suomitiertagger", "6.4.0+mc1.21.12", "1.21.12");
        assertThrows(IOException.class,
                () -> UpdateInstaller.validateJarMetadata(wrongId, "6.4.0", "1.21.11"));
        assertThrows(IOException.class,
                () -> UpdateInstaller.validateJarMetadata(wrongVersion, "6.4.0", "1.21.11"));
        assertThrows(IOException.class,
                () -> UpdateInstaller.validateJarMetadata(wrongMinecraft, "6.4.0", "1.21.11"));
    }

    @Test
    void finisherReplacesJarAfterProcessExit() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("mods"));
        Path current = mods.resolve("suomitiertagger-6.3.0+mc1.21.11.jar");
        Path pending = mods.resolve(".suomitiertagger-update-test.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.4.0+mc1.21.11.jar");
        createJarAt(current, "suomitiertagger", "6.3.0+mc1.21.11", "1.21.11");
        createJarAt(pending, "suomitiertagger", "6.4.0+mc1.21.11", "1.21.11");

        UpdateFinisher.FinishResult result = UpdateFinisher.finishInstall(mods, current, pending, target);

        assertFalse(Files.exists(current));
        assertFalse(Files.exists(pending));
        assertTrue(Files.isRegularFile(target));
        assertTrue(Files.isRegularFile(result.disabledOldJar()));
        assertTrue(result.disabledOldJar().getFileName().toString().endsWith(".jar.disabled"));
        assertEquals(1, result.activeJarCount());
    }

    @Test
    void finisherRejectsTargetCollisionWithoutTouchingCurrentJar() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("collision-mods"));
        Path current = mods.resolve("suomitiertagger-6.3.0.jar");
        Path pending = mods.resolve(".suomitiertagger-update-test.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.4.0.jar");
        Files.writeString(current, "old", StandardCharsets.UTF_8);
        Files.writeString(pending, "new", StandardCharsets.UTF_8);
        Files.writeString(target, "existing", StandardCharsets.UTF_8);

        assertThrows(IOException.class,
                () -> UpdateFinisher.finishInstall(mods, current, pending, target));
        assertEquals("old", Files.readString(current));
        assertEquals("new", Files.readString(pending));
        assertEquals("existing", Files.readString(target));
    }

    @Test
    void finisherRejectsPathsOutsideModsDirectory() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("safe-mods"));
        Path current = mods.resolve("suomitiertagger-6.3.0.jar");
        Path pending = temporaryDirectory.resolve("escaped.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.4.0.jar");
        Files.writeString(current, "old", StandardCharsets.UTF_8);
        Files.writeString(pending, "new", StandardCharsets.UTF_8);

        assertThrows(IOException.class,
                () -> UpdateFinisher.finishInstall(mods, current, pending, target));
        assertEquals("old", Files.readString(current));
    }

    @Test
    void finisherRejectsMultipleActiveSuomiTierTaggerJarsAfterSwap() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("duplicate-mods"));
        Path current = mods.resolve("suomitiertagger-6.3.0.jar");
        Path pending = mods.resolve(".suomitiertagger-update-test.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.4.0.jar");
        Path duplicate = mods.resolve("renamed-copy.jar");
        createJarAt(current, "suomitiertagger", "6.3.0", "1.21.11");
        createJarAt(pending, "suomitiertagger", "6.4.0", "1.21.11");
        createJarAt(duplicate, "suomitiertagger", "6.2.0", "1.21.11");

        IOException error = assertThrows(IOException.class,
                () -> UpdateFinisher.finishInstall(mods, current, pending, target));

        assertTrue(error.getMessage().contains("exactly the installed SuomiTierTagger JAR"));
        assertTrue(Files.isRegularFile(target));
        assertTrue(Files.isRegularFile(duplicate));
    }

    @Test
    void pendingAndResultStatusCanBeShownAndDismissed() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("status-mods"));
        Path current = mods.resolve("old.jar");
        Path pending = mods.resolve("update.jar.pending");
        Path target = mods.resolve("new.jar");
        UpdateFinisher.writePending(mods, "STAGED", current, pending, target);

        UpdateFinisher.PreviousUpdateStatus status = UpdateFinisher.readPreviousStatus(mods);
        assertEquals(UpdateFinisher.PreviousUpdateState.PENDING, status.state());

        UpdateFinisher.dismissPreviousStatus(mods);
        assertFalse(Files.exists(mods.resolve(UpdateFinisher.PENDING_FILE)));
        assertEquals(null, UpdateFinisher.readPreviousStatus(mods));
    }

    @Test
    void finisherRecoversAfterOldJarWasAlreadyDisabled() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("partial-swap-mods"));
        Path current = mods.resolve("suomitiertagger-6.3.0.jar");
        Path disabled = mods.resolve("suomitiertagger-6.3.0.jar.disabled");
        Path pending = mods.resolve(".suomitiertagger-update-test.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.4.0.jar");
        createJarAt(disabled, "suomitiertagger", "6.3.0", "1.21.11");
        createJarAt(pending, "suomitiertagger", "6.4.0", "1.21.11");

        UpdateFinisher.FinishResult result = UpdateFinisher.finishInstall(mods, current, pending, target);

        assertEquals(target.toAbsolutePath().normalize(), result.installedJar());
        assertEquals(disabled.toAbsolutePath().normalize(), result.disabledOldJar());
        assertEquals(1, result.activeJarCount());
    }

    @Test
    void helperWritesPersistentSuccessResultAndDiagnostics() throws IOException {
        Path mods = Files.createDirectory(temporaryDirectory.resolve("helper-main-mods"));
        Path helper = Files.createDirectory(temporaryDirectory.resolve("helper-main-temp"));
        Path current = mods.resolve("suomitiertagger-6.3.0.jar");
        Path pending = mods.resolve(".suomitiertagger-update-test.jar.pending");
        Path target = mods.resolve("suomitiertagger-6.4.0.jar");
        createJarAt(current, "suomitiertagger", "6.3.0", "1.21.11");
        createJarAt(pending, "suomitiertagger", "6.4.0", "1.21.11");

        UpdateFinisher.main(new String[] {
                Long.toString(Long.MAX_VALUE), helper.toString(), mods.toString(),
                current.toString(), pending.toString(), target.toString()
        });

        String result = Files.readString(mods.resolve(UpdateFinisher.RESULT_FILE));
        String diagnostics = Files.readString(mods.resolve(UpdateFinisher.DIAGNOSTIC_FILE));
        assertTrue(result.startsWith("SUCCESS"));
        assertTrue(result.contains("Active SuomiTierTagger JARs: 1"));
        assertTrue(diagnostics.contains("Helper ready"));
        assertTrue(diagnostics.contains("exactly one active SuomiTierTagger JAR"));
        assertFalse(Files.exists(mods.resolve(UpdateFinisher.PENDING_FILE)));
    }

    private Path createJar(String id, String version, String minecraftVersion) throws IOException {
        Path jar = Files.createTempFile(temporaryDirectory, "metadata-", ".jar");
        createJarAt(jar, id, version, minecraftVersion);
        return jar;
    }

    private void createJarAt(Path jar, String id, String version, String minecraftVersion) throws IOException {
        String metadata = """
                {"schemaVersion":1,"id":"%s","version":"%s","depends":{"minecraft":"%s"}}
                """.formatted(id, version, minecraftVersion);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("fabric.mod.json"));
            output.write(metadata.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
    }
}

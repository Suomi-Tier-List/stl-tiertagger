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
import static org.junit.jupiter.api.Assertions.assertThrows;

class UpdateInstallerTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void verifiesExpectedSha256AndRejectsMismatch() throws IOException {
        Path file = temporaryDirectory.resolve("update.jar");
        Files.writeString(file, "verified update", StandardCharsets.UTF_8);

        assertDoesNotThrow(() -> UpdateInstaller.verifySha256(
                file, "59f19f34399b14e5f1628642e9ce341d660094ba76898e4db6b1875f525b6a6a"));
        assertThrows(IOException.class, () -> UpdateInstaller.verifySha256(
                file, "0000000000000000000000000000000000000000000000000000000000000000"));
        assertThrows(IOException.class, () -> UpdateInstaller.verifySha256(file, null));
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

    private Path createJar(String id, String version, String minecraftVersion) throws IOException {
        Path jar = Files.createTempFile(temporaryDirectory, "metadata-", ".jar");
        String metadata = """
                {"schemaVersion":1,"id":"%s","version":"%s","depends":{"minecraft":"%s"}}
                """.formatted(id, version, minecraftVersion);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("fabric.mod.json"));
            output.write(metadata.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return jar;
    }
}

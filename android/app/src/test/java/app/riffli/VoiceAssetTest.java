package app.riffli;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Compares the exact assets unpacked from an APK with the checksum-pinned model used by Gradle. */
public final class VoiceAssetTest {
    public static void main(String[] args) throws Exception {
        int count = 0;
        String prefix = "assets/voice-model/";
        Path temp = Files.createTempFile("riffli-check", ".model");
        try (ZipFile apk = new ZipFile(args[0])) {
            for (ZipEntry z : Collections.list(apk.entries())) {
                String name = z.getName();
                if (z.isDirectory() || !name.startsWith(prefix)) continue;
                String path = name.substring(prefix.length());
                try (InputStream in = apk.getInputStream(z)) {
                    if (path.endsWith(".rfl")) {
                        path = path.substring(0, path.length() - 4);
                        VoiceAsset.unpack(in, temp.toFile());
                        count++;
                    } else Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
                    if (Files.mismatch(temp, Path.of(args[1], path)) != -1)
                        throw new AssertionError("Model differs in " + path);
                    System.out.println("Match " + path);
                }
            }
            if (count != 4) throw new AssertionError("Unexpected packed asset count " + count);
            try {
                VoiceAsset.unpack(new ByteArrayInputStream(new byte[75]), temp.toFile());
                throw new AssertionError("Invalid asset accepted");
            } catch (IOException expected) {
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}

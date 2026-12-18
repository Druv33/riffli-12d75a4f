import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/**
 * Lossless preconditioning for the pinned Vosk 0.15 assets. DEFLATE compresses the high bytes of
 * adjacent floats/indices much better when they are together. Gr.fst contains the very same symbol
 * table twice. Encode the second as a copy.
 */
class PackVoice {
    public static void main(String[] args) throws Exception {
        Path voice = Path.of(args[0]);
        for (String name :
                List.of("graph/Gr.fst", "graph/HCLr.fst", "am/final.mdl", "ivector/final.ie")) {
            Path source = voice.resolve(name);
            int stride = name.endsWith(".ie") ? 8 : 4;
            byte[] original = Files.readAllBytes(source);
            int skip = 0, repeat = 0;
            if (name.equals("graph/Gr.fst")) {
                skip = 65;
                repeat = 2983113;
                if (!Arrays.equals(
                        original, skip, skip + repeat, original, skip + repeat, skip + 2 * repeat))
                    throw new IOException("Unexpected Vosk symbol table");
            }
            try (DataOutputStream out =
                    new DataOutputStream(
                            new BufferedOutputStream(
                                    Files.newOutputStream(Path.of(source + ".rfl"))))) {
                out.writeInt(0x52464c31);
                out.write(MessageDigest.getInstance("SHA-256").digest(original));
                out.writeInt(original.length);
                out.writeByte(stride);
                out.writeInt(skip);
                out.writeInt(repeat);
                out.write(original, 0, skip + repeat);
                byte[] block = new byte[262144];
                for (int base = skip + repeat * 2; base < original.length; base += block.length) {
                    int size = Math.min(original.length - base, block.length);
                    int pos = 0;
                    for (int i = 0; i < stride; ++i)
                        for (int k = i; k < size; k += stride) block[pos++] = original[base + k];
                    out.write(block, 0, size);
                }
            }
            Files.delete(source);
        }
    }
}

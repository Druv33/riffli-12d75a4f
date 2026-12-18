package app.riffli;

import java.io.*;
import java.security.*;
import java.util.Arrays;

/**
 * Inverse of scripts/PackVoice.java. Uses bounded memory, no network or new native dependencies.
 */
final class VoiceAsset {
    static void unpack(InputStream stream, File output) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(stream, 65536));
        if (in.readInt() != 0x52464c31) throw new IOException("Unknown voice asset");
        byte[] expected = new byte[32];
        in.readFully(expected);
        int size = in.readInt(),
                stride = in.readUnsignedByte(),
                prefix = in.readInt(),
                repeated = in.readInt();
        if (size <= 0
                || size > 32000000
                || (stride != 4 && stride != 8)
                || prefix < 0
                || prefix > 100
                || repeated < 0
                || repeated > 3200000
                || prefix + 2 * repeated > size) throw new IOException("Invalid voice asset");
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] block = new byte[262144], plain = new byte[block.length];
        try (DigestOutputStream out =
                new DigestOutputStream(new FileOutputStream(output), digest)) {
            if (repeated > 0) {
                transfer(in, out, prefix + repeated, block);
                try (DataInputStream copy = new DataInputStream(new FileInputStream(output))) {
                    copy.readFully(block, 0, prefix);
                    transfer(copy, out, repeated, block);
                }
            }
            for (int remaining = size - prefix - 2 * repeated;
                    remaining > 0;
                    remaining -= block.length) {
                int count = Math.min(remaining, block.length);
                in.readFully(block, 0, count);
                int pos = 0;
                for (int i = 0; i < stride; ++i)
                    for (int j = i; j < count; j += stride) plain[j] = block[pos++];
                out.write(plain, 0, count);
            }
        }
        if (in.read() != -1 || !Arrays.equals(expected, digest.digest())) {
            output.delete();
            throw new IOException("Voice model verification failed");
        }
    }

    private static void transfer(DataInputStream source, OutputStream out, int n, byte[] block)
            throws IOException {
        while (n > 0) {
            int count = Math.min(n, block.length);
            source.readFully(block, 0, count);
            out.write(block, 0, count);
            n -= count;
        }
    }
}

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Offline staging only. Accept the Gradle generator's four fields and two public DER files. */
class PrepareSignedPilot {
    private static final String ID = "([A-Za-z0-9][A-Za-z0-9._-]{0,127})(?<!\\.)";
    private static final Pattern GENERATED = Pattern.compile(
        "project=" + ID + "\nmission=" + ID + "\nverificationContract=" + ID +
        "\nruntimeDirectory=/var/lib/breed/state/\\1/\\2\n");

    private static byte[] publicKey(String file) throws Exception {
        Path path = Path.of(file);
        if (Files.size(path) > 1024) throw new IllegalArgumentException("Expected a public Ed25519 key");
        byte[] bytes = Files.readAllBytes(path);
        var key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(bytes));
        if (!Arrays.equals(bytes, key.getEncoded())) throw new IllegalArgumentException("Noncanonical public key");
        return bytes;
    }

    private static String fingerprint(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) throw new IllegalArgumentException(
            "Expected generated.properties human-public.der verifier-public.der NEW_OUTPUT");
        String base = Files.readString(Path.of(args[0])).replace("\r\n", "\n");
        if (!GENERATED.matcher(base).matches())
            throw new IllegalArgumentException("Expected the unmodified Gradle mission layout");
        byte[] human = publicKey(args[1]);
        byte[] verifier = publicKey(args[2]);
        if (Arrays.equals(human, verifier)) throw new IllegalArgumentException("Distinct signers required");
        var encoder = Base64.getEncoder();
        String candidate = base + "authorityMode=ED25519_V1\n" +
            "authorityHumanKey=" + encoder.encodeToString(human) + "\n" +
            "authorityVerifierKey=" + encoder.encodeToString(verifier) + "\n";
        Files.writeString(Path.of(args[3]), candidate, StandardOpenOption.CREATE_NEW);
        System.out.println("Human public key SHA-256 " + fingerprint(human));
        System.out.println("Verifier public key SHA-256 " + fingerprint(verifier));
    }
}

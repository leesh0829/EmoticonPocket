package app.conpocket;

import org.junit.Test;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class UpdatePackageVerifierTest {
    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private UpdateManifest manifest() {
        return new UpdateManifest(14, "0.14", "app.conpocket", "https://github.com/leesh0829/EmoticonPocket/releases/download/v0.14/EmoticonPocket-0.14.apk", HASH, 3,
                "https://github.com/leesh0829/EmoticonPocket/releases/tag/v0.14");
    }
    @Test public void verifiesKnownDigestAndRejectsModifiedOrTruncatedDownloads() throws Exception {
        File file = File.createTempFile("conpocket-update", ".apk");
        try {
            Files.write(file.toPath(), new byte[]{'a', 'b', 'c'});
            UpdatePackageVerifier.verifyFile(file, manifest());
            Files.write(file.toPath(), new byte[]{'a', 'b', 'd'});
            assertThrows(IOException.class, () -> UpdatePackageVerifier.verifyFile(file, manifest()));
            Files.write(file.toPath(), new byte[]{'a', 'b'});
            assertThrows(IOException.class, () -> UpdatePackageVerifier.verifyFile(file, manifest()));
        } finally { file.delete(); }
    }
    @Test public void acceptsOnlyExactSignerSetRegardlessOfOrdering() {
        byte[][] first = {{1, 2}, {3, 4}};
        assertTrue(UpdatePackageVerifier.sameCertificates(first, new byte[][]{{3, 4}, {1, 2}}));
        assertFalse(UpdatePackageVerifier.sameCertificates(first, new byte[][]{{1, 2}}));
        assertFalse(UpdatePackageVerifier.sameCertificates(first, new byte[][]{{1, 2}, {8, 9}}));
        assertFalse(UpdatePackageVerifier.sameCertificates(new byte[0][], new byte[0][]));
        assertFalse(UpdatePackageVerifier.sameCertificates(null, first));
    }
    @Test public void rejectsWrongPackageVersionDowngradeAndSigningKey() throws Exception {
        byte[][] signer = {{1, 2, 3}};
        UpdatePackageVerifier.verifyIdentity(manifest(), "app.conpocket", 13, "app.conpocket", 14, signer, signer);
        assertThrows(IOException.class, () -> UpdatePackageVerifier.verifyIdentity(manifest(), "app.conpocket", 13, "evil.package", 14, signer, signer));
        assertThrows(IOException.class, () -> UpdatePackageVerifier.verifyIdentity(manifest(), "app.conpocket", 13, "app.conpocket", 15, signer, signer));
        assertThrows(IOException.class, () -> UpdatePackageVerifier.verifyIdentity(manifest(), "app.conpocket", 14, "app.conpocket", 14, signer, signer));
        assertThrows(IOException.class, () -> UpdatePackageVerifier.verifyIdentity(manifest(), "app.conpocket", 13, "app.conpocket", 14, signer, new byte[][]{{4}}));
    }
}

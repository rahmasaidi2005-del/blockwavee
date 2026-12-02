package tn.fss.blockwave.client;

import tn.fss.blockwave.common.CryptoUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.util.List;

/** Stocke la paire de cles du wallet sur le disque du client (~/.blockwave/<user>.key). La cle privee ne quitte JAMAIS le client. */
final class KeyStoreFile {
    final String publicB64;
    final PrivateKey privateKey;

    private KeyStoreFile(String pub, PrivateKey priv) { this.publicB64 = pub; this.privateKey = priv; }

    private static Path file(String user) {
        return Path.of(System.getProperty("user.home"), ".blockwave", user.replaceAll("[^A-Za-z0-9_-]", "_") + ".key");
    }

    static boolean exists(String user) { return Files.exists(file(user)); }

    static KeyStoreFile create(String user) throws IOException {
        var kp = CryptoUtil.generateKeyPair();
        String pub = CryptoUtil.encodePublic(kp.getPublic());
        String priv = CryptoUtil.encodePrivate(kp.getPrivate());
        Files.createDirectories(file(user).getParent());
        Files.write(file(user), List.of(pub, priv));
        return new KeyStoreFile(pub, kp.getPrivate());
    }

    static KeyStoreFile load(String user) throws IOException {
        List<String> l = Files.readAllLines(file(user));
        return new KeyStoreFile(l.get(0), CryptoUtil.decodePrivate(l.get(1)));
    }
}

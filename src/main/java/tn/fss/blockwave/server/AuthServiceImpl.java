package tn.fss.blockwave.server;

import tn.fss.blockwave.common.AuthService;
import tn.fss.blockwave.common.ServiceException;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

/** Comptes utilisateurs : mot de passe hache avec PBKDF2 + sel (jamais stocke en clair). */
public class AuthServiceImpl extends UnicastRemoteObject implements AuthService {
    private static final double START_USD = 100_000.0;
    private final ServerContext ctx;

    public AuthServiceImpl(ServerContext ctx) throws RemoteException { super(1100); this.ctx = ctx; }

    @Override
    public void register(String username, String password, String address) throws ServiceException {
        if (username == null || username.isBlank() || password == null || password.length() < 4)
            throw new ServiceException("Nom requis et mot de passe d'au moins 4 caracteres");
        if (address == null || address.length() != 40) throw new ServiceException("Adresse invalide");
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String s = Base64.getEncoder().encodeToString(salt);
        ServerContext.User u = new ServerContext.User(username, s, hash(password, salt), address);
        if (ctx.users.putIfAbsent(username, u) != null) throw new ServiceException("Ce nom d'utilisateur existe deja");
        ctx.usd.put(address, START_USD);
        System.out.println("[auth] compte cree : " + username);
    }

    @Override
    public String login(String username, String password) throws ServiceException {
        ServerContext.User u = ctx.users.get(username);
        if (u == null || !u.hash().equals(hash(password, Base64.getDecoder().decode(u.salt()))))
            throw new ServiceException("Identifiants incorrects");
        String token = UUID.randomUUID().toString();
        ctx.sessions.put(token, username);
        return token;
    }

    @Override
    public String addressOf(String token) throws ServiceException { return ctx.requireAddress(token); }

    private static String hash(String password, byte[] salt) throws IllegalStateException {
        try {
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] h = f.generateSecret(new PBEKeySpec(password.toCharArray(), salt, 65_536, 256)).getEncoded();
            return Base64.getEncoder().encodeToString(h);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

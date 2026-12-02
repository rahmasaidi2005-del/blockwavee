package tn.fss.blockwave.common;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Service d'authentification (RMI). */
public interface AuthService extends Remote {
    /** Cree un compte lie a une adresse (la cle privee reste chez le client). */
    void register(String username, String password, String address) throws RemoteException, ServiceException;
    /** Retourne un jeton de session. */
    String login(String username, String password) throws RemoteException, ServiceException;
    String addressOf(String token) throws RemoteException, ServiceException;
}

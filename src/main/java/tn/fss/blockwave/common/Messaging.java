package tn.fss.blockwave.common;

import org.apache.activemq.jndi.ActiveMQInitialContextFactory;

import javax.jms.*;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import java.util.Hashtable;
import java.util.function.Consumer;

/**
 * Acces JMS (ActiveMQ). La ConnectionFactory et les destinations sont retrouvees par JNDI :
 *   txPending     (Queue) : transactions a miner  -> UN seul mineur recoit chaque message
 *   prixBtc       (Topic) : prix en direct        -> TOUS les abonnes le recoivent
 *   notifications (Topic) : confirmations/alertes -> filtre par adresse (selecteur JMS)
 * Les messages sont des TextMessage (simples, sans probleme de serialisation).
 */
public class Messaging implements AutoCloseable {
    private final Context jndi;
    private final Connection connection;
    private final Session sendSession;

    public Messaging(String brokerUrl) throws NamingException, JMSException {
        Hashtable<String, String> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, ActiveMQInitialContextFactory.class.getName());
        env.put(Context.PROVIDER_URL, brokerUrl);
        env.put("connectionFactoryNames", "ConnectionFactory");
        env.put("queue.txPending", "tx.pending");
        env.put("topic.prixBtc", "prix.btc");
        env.put("topic.notifications", "notifications");
        this.jndi = new InitialContext(env);
        ConnectionFactory cf = (ConnectionFactory) jndi.lookup("ConnectionFactory");
        this.connection = cf.createConnection();
        this.connection.start();
        this.sendSession = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
    }

    /** Envoie un texte vers une destination JNDI. 'user' = adresse destinataire (ou null = tous). */
    public synchronized void send(String jndiName, String text, String user) throws NamingException, JMSException {
        Destination d = (Destination) jndi.lookup(jndiName);
        try (MessageProducer p = sendSession.createProducer(d)) {
            TextMessage m = sendSession.createTextMessage(text);
            m.setStringProperty("user", user == null ? "ALL" : user);
            p.send(m);
        }
    }

    /** Consommateur bloquant (Queue) : une session dediee, a utiliser dans UN seul thread. */
    public Poller openQueue(String jndiName) throws NamingException, JMSException {
        Session s = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
        return new Poller(s, s.createConsumer((Destination) jndi.lookup(jndiName)));
    }

    public static class Poller implements AutoCloseable {
        private final Session session;
        private final MessageConsumer consumer;
        Poller(Session s, MessageConsumer c) { this.session = s; this.consumer = c; }

        /** Retourne le texte du prochain message, ou null apres 'timeoutMs'. */
        public String receive(long timeoutMs) throws JMSException {
            Message m = consumer.receive(timeoutMs);
            return m == null ? null : ((TextMessage) m).getText();
        }

        @Override public void close() throws JMSException { consumer.close(); session.close(); }
    }

    /** Abonnement (Topic) avec ecouteur asynchrone. 'address' filtre les messages qui nous concernent. */
    public void subscribe(String jndiName, String address, Consumer<String> handler) throws NamingException, JMSException {
        Session s = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
        String selector = address == null ? null : "user = '" + address + "' OR user = 'ALL'";
        MessageConsumer c = s.createConsumer((Destination) jndi.lookup(jndiName), selector);
        c.setMessageListener(m -> {
            try { handler.accept(((TextMessage) m).getText()); } catch (JMSException ignored) { }
        });
    }

    @Override public void close() {
        try { connection.close(); } catch (JMSException ignored) { }
    }
}

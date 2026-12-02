# GUIDE BlockWave : comprendre, lancer, presenter

Ce guide sert a **comprendre chaque morceau du projet** avant l'entretien. Le code est commente ; lisez-le dans l'ordre indique en section 5.

---
## 1. Ce que fait le projet

BlockWave est un mini systeme de trading/paiement Bitcoin **simule** :
- des utilisateurs achetent/vendent des BTC fictifs et s'en envoient ;
- chaque paiement est **signe** (ECDSA), valide, **mine** (preuve de travail) puis **replique** sur plusieurs noeuds ;
- l'utilisateur recoit une **notification** quand c'est confirme ;
- un tableau de bord montre quels composants sont en vie.

Le but n'est pas la finance : c'est de montrer que RMI, JMS, JNDI, TCP et UDP **cooperent** dans un systeme reparti.

## 2. Installation

1. Installer **JDK 17** (ou plus) et **Maven**. Verifier : `java -version`, `mvn -v`.
2. Dans le dossier du projet : `mvn clean package`. Les tests JUnit tournent automatiquement. Les dependances (ActiveMQ...) sont copiees dans `target/lib`.
3. Ouvrir le dossier dans IntelliJ/Eclipse/VS Code comme **projet Maven** si vous voulez lire/modifier le code.

## 3. Lancement pas a pas (5 terminaux)

| Terminal | Commande | Ce qu'on doit voir |
|---|---|---|
| 1 | `./run-server.sh` | `[jms] broker demarre`, `[rmi] services publies`, `serveur pret` |
| 2 | `./run-node.sh 9002 localhost:9001,localhost:9003` | `Noeud 9002 demarre` |
| 3 | `./run-node.sh 9003 localhost:9001,localhost:9002` | idem |
| 4 | `./run-monitor.sh` | tableau : server, node-9002, node-9003 EN LIGNE |
| 5 | `./run-client.sh` (x2) | fenetre de connexion |

Depannage : "Serveur injoignable" = le serveur n'est pas lance ou `rmi.url` est faux dans `blockwave.properties`. Port deja utilise (1099, 61616, 9001, 9999) = un ancien processus tourne encore.

## 4. Scenario de demonstration (reutilisable pour la video)

1. **Client A** : creer le compte `alice`. Onglet Trading : acheter 1 BTC. Dans le terminal serveur : `[mineur] bloc #1 mine en ... ms`. Une notification apparait chez Alice, le solde passe a 1.0000.
2. **Client B** : creer `bob`, copier son adresse (onglet Portefeuille).
3. **Alice** : onglet Paiement, coller l'adresse de Bob, 0.25 BTC, Signer et envoyer. Statut "en attente" puis "confirmee" (JMS). **Bob** recoit la notification.
4. Montrer le **moniteur UDP** et les terminaux des noeuds 9002/9003 : `bloc #2 recu et valide`.
5. **Tolerance aux pannes** : arreter le noeud 9003 (Ctrl+C), refaire un paiement, observer le moniteur (HORS LIGNE), puis relancer le noeud 9003 : il affiche `chaine remplacee par celle de ...` et rattrape son retard.
6. **Ordre limite** : mettre un prix limite juste sous le prix affiche ; il s'execute quand le prix baisse.

## 5. Carte du code (ordre de lecture conseille)

| # | Fichier | Role | Techno |
|---|---|---|---|
| 1 | `common/CryptoUtil` | SHA-256, cles ECDSA, signature, adresse | crypto |
| 2 | `common/Transaction` | une transaction signee, format texte JMS | crypto |
| 3 | `blockchain/Block` | bloc, Merkle, preuve de travail | blockchain |
| 4 | `blockchain/Blockchain` | regles de validation, soldes, consensus (chaine la plus longue) | blockchain |
| 5 | `common/*Service` | les 4 interfaces distantes | **RMI** |
| 6 | `common/Config` | lecture de la config et `lookup()` des services | **JNDI** |
| 7 | `server/*Impl` | logique metier des services | RMI |
| 8 | `common/Messaging` | ConnectionFactory/destinations par JNDI, envoi, reception | **JMS + JNDI** |
| 9 | `server/Miner` | consomme la Queue, mine, diffuse, notifie | JMS + TCP |
| 10 | `server/PriceFeed` | prix (CoinGecko ou simulation) publie sur le Topic | JMS, API externe |
| 11 | `node/PeerNode` | serveur/clients TCP entre noeuds, synchronisation | **TCP** |
| 12 | `monitoring/*` | heartbeats et tableau de bord | **UDP** |
| 13 | `client/ClientApp` | interface Swing, signature locale | GUI |

## 6. Concepts expliques simplement

- **Hash SHA-256** : empreinte d'une donnee ; le moindre changement donne un hash totalement different.
- **Bloc** : lot de transactions + hash du bloc precedent. Modifier un vieux bloc change son hash et casse tous les suivants.
- **Preuve de travail** : trouver un `nonce` tel que le hash du bloc commence par 4 zeros. Long a trouver, instantane a verifier (`Block.mine`).
- **Merkle root** : un seul hash qui resume toutes les transactions du bloc.
- **Signature ECDSA** : la cle privee (restee chez le client) signe l'id de la transaction ; tout le monde verifie avec la cle publique. L'adresse est le hash de la cle publique, donc personne ne peut depenser les fonds d'une adresse sans sa cle.
- **Double depense** : (1) `PaymentService` retire du solde disponible les envois deja en attente ; (2) `Blockchain` refuse un solde insuffisant et un id de transaction deja vu (rejeu).
- **Consensus** : en cas de desaccord, un noeud adopte la chaine **valide la plus longue** (`replaceIfLonger`).
- **Queue vs Topic** : Queue = chaque message est traite par **un seul** consommateur (le mineur) ; Topic = **tous** les abonnes le recoivent (prix, notifications).
- **JNDI** : un annuaire. Le code demande `lookup("WalletService")` ou `lookup("txPending")` au lieu de connaitre une adresse. Deux annuaires ici : le registre RMI et l'annuaire JMS d'ActiveMQ.
- **TCP vs UDP** : TCP (fiable, ordonne) pour les blocs, ou une perte serait grave ; UDP (rapide, sans garantie) pour les heartbeats, ou un message perdu est remplace une seconde apres.

## 7. Le chemin d'un paiement (a savoir par coeur)

1. Le client cree la `Transaction`, la **signe** avec sa cle privee locale.
2. Appel **RMI** `PaymentService.send` (service trouve par **JNDI**).
3. Le service verifie proprietaire, signature, rejeu, solde disponible.
4. La transaction est mise dans le mempool et envoyee dans la **Queue JMS** `tx.pending`.
5. Le `Miner` la lit, groupe jusqu'a 5 transactions, ajoute la recompense, fait la **preuve de travail**.
6. Le bloc est ajoute a la chaine locale puis envoye aux noeuds par **TCP** ; chaque noeud le **revalide** et le relaie.
7. Le mineur publie sur le **Topic JMS** `notifications` ; le client (abonne avec un selecteur sur son adresse) l'affiche.
8. Pendant ce temps, serveur et noeuds envoient des **heartbeats UDP**.

## 8. Limites assumees (a dire honnetement en entretien)

- **BTC fictifs**, blockchain privee : aucun lien avec le vrai reseau Bitcoin.
- **Modele "compte"** (soldes) et non UTXO ; il est facile de l'expliquer comme une simplification.
- L'emetteur special **EXCHANGE** cree des BTC a l'achat : un noeud malveillant pourrait en abuser. Dans une version plus sure, l'exchange aurait une cle publique connue de tous les noeuds et signerait ses transactions.
- Pas de SSL/TLS, pas de CORBA, pas de client mobile dans cette version.
- Les comptes et sessions sont en memoire : ils disparaissent a l'arret du serveur. La chaine aussi (les noeuds se la reprennent entre eux tant qu'au moins un tourne).
- Le prix CoinGecko est optionnel : sans internet, simulation automatique.

## 9. Questions d'entretien probables

- **Pourquoi RMI et pas REST ?** RMI est au programme, les appels sont types, pas de JSON a ecrire ; REST servirait un client web/mobile via une passerelle.
- **Pourquoi JMS plutot qu'un appel RMI vers le mineur ?** Decouplage : le service n'attend pas le minage, et si le mineur est lent ou arrete, les transactions restent en file.
- **Queue ou Topic ici, et pourquoi ?** Voir section 6.
- **A quoi sert JNDI ?** Aucune adresse/nom de ressource en dur ; on change `blockwave.properties` sans recompiler.
- **Que se passe-t-il si un noeud tombe ?** Les autres continuent ; au retour, `syncFromPeers` (aussi periodique toutes les 8 s) recupere la chaine la plus longue valide.
- **Comment evitez-vous la double depense ?** Section 6.
- **Pourquoi `synchronized` dans `Blockchain` ?** Plusieurs threads y accedent (mineur, reseau, RMI) ; sans cela l'etat (soldes) pourrait etre incoherent.
- **Pourquoi `ObjectInputFilter` dans `PeerNode` ?** Deserialiser des donnees reseau est dangereux ; on n'accepte que nos classes et quelques classes Java.
- **Pourquoi la cle privee reste chez le client ?** Le serveur ne peut jamais depenser vos fonds, il ne voit que des transactions deja signees.
- **Comment le mot de passe est-il protege ?** PBKDF2 + sel aleatoire (`AuthServiceImpl`).
- **Qu'est-ce qui est a vous ?** Tout le code metier, blockchain, reseau et GUI ; externes : ActiveMQ, JDK.

**Conseil** : changez au moins un comportement vous-memes (par ex. la difficulte, la taille des lots, un nouvel ordre) pour bien maitriser le code. Si vous ne pouvez pas expliquer une classe, relisez-la avant l'entretien.

## 10. Git et binome

Repartition suggeree (a adapter, et surtout a respecter dans les commits) :
- **Etudiant A** : `blockchain/`, `node/`, `server/Miner`, tests JUnit.
- **Etudiant B** : `common/Messaging`, `server/*Impl`, `PriceFeed`, `client/`, `monitoring/`, Docker.

Regles : une branche par fonctionnalite (`feature/...`), pull request relue par l'autre, `main` toujours compilable. Faites des commits **petits et reguliers** (c'est note) : ne poussez pas tout le projet en un seul commit. Ajoutez vos noms dans README.md.

## 11. Script de la capsule video (2 a 3 min)

- 0:00-0:20 Probleme et idee : plateforme repartie trading/paiement avec blockchain.
- 0:20-1:10 Schema d'architecture (celui du README) et **pourquoi chaque techno** (RMI appels synchrones, JMS decouplage, JNDI annuaire, TCP blocs, UDP heartbeats).
- 1:10-2:30 Demo : section 4, points 1, 3, 4, 5.
- 2:30-3:00 Repartition des roles et pistes d'amelioration.

## 12. Pistes pour les points d'excellence (si le temps le permet)

- **Docker** : `Dockerfile` et `docker-compose.yml` fournis.
- **API externe** : CoinGecko deja integre.
- **SSL/TLS** : `SslRMIClientSocketFactory` / `SslRMIServerSocketFactory` pour RMI, `SSLServerSocket` pour `PeerNode`.
- **CORBA + Python** : necessite JDK 8 (CORBA retire du JDK 11) ; a faire dans un module separe, par exemple un service de score de risque.
- **Mobile** : passerelle REST/WebSocket (Javalin) devant les services RMI + page web responsive.

## 13. Ce qui a ete verifie

- Compilation complete et execution d'un test de fumee : regles de la blockchain (signatures, solde, rejeu, bloc falsifie), consensus, reseau TCP a 3 noeuds avec panne et rattrapage, services RMI avec lookup JNDI, hachage des mots de passe.
- **Non execute dans l'environnement de creation** : la partie ActiveMQ/JMS (`Messaging`, broker, mineur, flux de prix), l'interface Swing et le Docker, faute de dependances Maven et d'ecran. Le code correspondant est ecrit avec soin mais **testez-le tout de suite** (`mvn clean package` puis section 3). Si une erreur apparait, envoyez-la-moi avec le message complet.

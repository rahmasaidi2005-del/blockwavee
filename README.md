# BlockWave

Plateforme **repartie** de trading et de paiement Bitcoin (BTC **fictifs**, blockchain ecrite en Java).
Projet DAR (LSI 3, Faculte des Sciences de Sfax) : RMI, JMS, JNDI, Sockets TCP/UDP.

## Architecture

```
Client Swing ──JNDI+RMI──► Auth / Wallet / Payment / Trading ──► Queue JMS "tx.pending" ──► Mineur
     ▲                                                                                      │ bloc
     └── Topics JMS : "prix.btc" (prix en direct), "notifications" (filtre par adresse)      ▼
                                                                         Noeud 1 ◄─TCP─► Noeud 2 ◄─TCP─► Noeud 3
Tous les composants ──UDP heartbeat──► Moniteur (console)
```

| Technologie | Role |
|---|---|
| RMI | appels du client vers les 4 services metier |
| JNDI | lookup des services RMI (registre) et de la ConnectionFactory / destinations JMS |
| JMS Queue | transactions a miner (un seul mineur par message) |
| JMS Topic | prix en direct, notifications de confirmation |
| Socket TCP | propagation des blocs et synchronisation de chaine entre noeuds |
| Socket UDP | heartbeats de supervision |

Details complets, explications et reponses d'entretien : voir **GUIDE.md**.

## Prerequis
JDK 17+ et Maven 3.8+.

## Compilation
```
mvn clean package
```
(compile, lance les tests JUnit, copie les dependances dans `target/lib`).

## Lancement (un terminal par ligne)
```
./run-server.sh                                  # serveur : JMS + RMI + mineur + noeud 9001
./run-node.sh 9002 localhost:9001,localhost:9003 # noeud 2
./run-node.sh 9003 localhost:9001,localhost:9002 # noeud 3
./run-monitor.sh                                 # supervision UDP
./run-client.sh                                  # client (lancer 2 fois pour 2 utilisateurs)
```
Sous Windows : `run-server.bat`, `run-node.bat 9002 localhost:9001,localhost:9003`, etc.

Docker : `docker compose up --build` demarre serveur, 2 noeuds et moniteur ; le client se lance ensuite sur la machine hote.

## Utilisation
1. Creer un compte (une paire de cles ECDSA est generee **localement** dans `~/.blockwave/`).
2. Onglet Trading : acheter des BTC (100 000 USD fictifs au depart), vendre, ordre limite.
3. Onglet Paiement : coller l'adresse d'un autre utilisateur, signer et envoyer.
4. Les notifications arrivent par JMS quand le bloc est mine.

## Repartition du travail
Voir GUIDE.md (section Git et binome). A completer avec vos noms.

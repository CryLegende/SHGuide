<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHGuide

*Jake, le guide du joueur : objectif du moment, tâches du jour, récompenses et série, nouveautés, retour guidé, accueil des nouveaux.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Jake, le guide du joueur : objectif du moment, tâches du jour, récompenses et série, nouveautés, retour guidé, accueil des nouveaux.

À tout moment, le joueur voit une seule chose à faire et a une raison de revenir le lendemain. Jake (`/guide`, ou un clic sur Jake avec SHIslandJake) ouvre un accueil court, et chaque sujet a son écran :

```
accueil ─┬─ objectif du moment (un clic y emmène)
         ├─ taches          les tâches du jour et leur avancement
         ├─ recompenses     cadeau du jour, série, paliers, cadeaux des nouveaux joueurs
         ├─ nouveautes      ce qui a changé, signalé tant que le joueur ne l'a pas vu
         ├─ premiers-pas    les étapes du tutoriel (nouveaux joueurs)
         ├─ aide            « Comment faire ? »
         └─ poser ma question   une fenêtre où écrire à Jake, qui répond en privé
```

Chaque écran s'ouvre aussi directement (`/guide taches`, `/guide recompenses`…), depuis le chat, un dialogue ou un autre menu. Les écrans, leurs cases, leurs textes et leurs clics sont tous dans `menus.yml`.

Utilisé sur : **Opale**.

## Fonctionnement

| Partie | Effet |
|---|---|
| Objectif du moment | Le premier objectif de `objectifs` dont les conditions sont vraies : event qui commence bientôt, récompense à prendre, tâche presque finie, quête en cours… Un clic y emmène. |
| Tâches du jour | Les tâches de `programme.taches` et une tâche tournante (`programme.tournantes`, une par jour pour tout le serveur), remises à zéro à minuit. Une tâche avance de ce que ses compteurs gagnent depuis le début de la journée, compte des valeurs égales à un texte, ou lit un nombre tel quel (`valeur`, par exemple les votes du jour faits avant la connexion). Les départs sont pris `depart-apres-connexion-secondes` après la connexion. Un joueur sans ligne dans le guide reprend la dernière venue gardée par le serveur. Quantités par palier (1 à 5). Une tâche, fixe ou tournante, peut avoir sa propre récompense (`recompense`, une liste de commandes écrite comme `programme.recompense`) : elle part une seule fois par jour, au moment où la tâche est faite, même si c'est la dernière du jour, avec `{joueur}` et les placeholders du joueur. Ce qu'elle donne s'écrit dans la `description` de la tâche. |
| Récompense et série | Un jour complet donne `programme.recompense` et fait avancer la série. Un jour raté par semaine est pardonné (joker, rendu chaque lundi). Les paliers de `serie.paliers` reviennent tous les `serie.cycle` jours. |
| Récompenses | Chaque cadeau se prend seul, ou tous d'un coup : cadeau du jour, palier de série, cadeau de bienvenue, cadeau du lendemain. Un clic répété ne redonne rien. |
| Série au cadeau du jour | En récupérant le cadeau du jour, le joueur lit le prochain palier de sa série (« Série de 9 jours, plus que 5 pour le palier de 14 jours. ») et, si ce jour bat son record de série alors que l'ancien valait au moins `serie.record-minimum` jours (5 par défaut), « Nouveau record de série ! 12 jours de suite. ». Quand `chat.recompense` est vide (le cadeau s'écrit en bloc par les commandes de `config.yml`), le palier tient sur sa propre ligne (`chat.palier-suivant`). Textes : `recompense`, `recompense-palier-suivant`, `palier-suivant` et `record-serie` de `messages.yml`. Le record d'avant (`recordBefore`) est gardé avec l'état du joueur. |
| Nouveautés | Une entrée par nouveauté dans `nouveautes.yml` : `date` et `titre` suffisent, `texte` (une phrase simple, coupée et habillée par `phrase` de `menus.yml`), `commande`, `icone` et `clic` sont facultatifs. Les plus récentes d'abord, et le même jour la dernière ajoutée (la plus bas dans le fichier). Elle brille tant que le joueur ne l'a pas vue (`nouveautes-recentes-jours`) : ouvrir l'écran suffit, toutes les pages comptent, et le dialogue de retour cite celles sorties depuis la dernière venue. |
| Liens | Un bouton lance une commande, une commande ouvre un écran, et le Retour d'un menu ouvert par Jake ramène à l'écran d'où vient le joueur (`/guide retour <commande>`). Les messages du chat se cliquent (`clics` de `messages.yml`). |
| Retour guidé | Après `retour.jours` jours d'absence, un dialogue (ou le chat pour les anciennes versions) donne le cadeau qui attend, les nouveautés sorties depuis la dernière venue et l'objectif du moment (`retour.lignes` de `messages.yml`, `%shguide_retour%`). |
| Pendant votre absence | À la connexion, un seul bloc de chat (section `absence` de `config.yml`) dit ce qui s'est passé sans le joueur : ventes, argent reçu, cadeaux… Chaque ligne est un texte libre avec les placeholders d'autres plugins ; une ligne dont les placeholders sont vides, ou d'un plugin absent, n'est pas affichée, et rien ne s'affiche si aucune n'a rien à dire. Les lignes sont lues à partir de `delai-ticks` après la connexion, puis relues tant qu'elles sont vides, jusqu'à `limite-ticks`. Une commande écrite entre crochets dans une ligne (`[/hdv]`) se clique ; ce qu'apportent les placeholders ne se clique jamais. Un joueur qui a droit au retour guidé lit ces lignes dedans (`{absence_liste}` dans `retour.lignes`) et pas une deuxième fois. |
| Poser une question | Le bouton « Poser ma question » (action `[question]` de `menus.yml`, sur l'accueil et l'écran d'aide, ou `/guide question`) ouvre une fenêtre où le joueur écrit ; un jeu trop ancien pour les fenêtres passe par le chat, qui ne montre rien aux autres. Le guide ne répond pas lui-même : il lance `question.commande` avec `{question}`, et le plugin qui prend cette commande répond au joueur (sur SkyHand, SHGuard). Le texte du joueur est toujours un argument, jamais une commande. Tant qu'une condition de `question.si` est fausse (par exemple `%shguard_question% == oui`), le jeton `{question}` vaut « non » et le bouton disparaît. |
| Flèche vers l'objectif | Un objectif peut dire où il se passe (`lieux`, la première entrée dont les conditions sont vraies) : la flèche du tutoriel y mène quand le joueur est dans le même monde et à moins de `fleche-objectif.distance-max` blocs. Une cible de `fleches` et l'étape du tutoriel passent avant, il n'y a jamais deux flèches. `/guide fleche`, ou l'interrupteur de l'accueil montré quand l'objectif a un lieu, la coupe. |
| Où s'arrêtent les nouveaux | `/shguide newcomers [jours]` montre au staff, pour les 7 derniers jours (60 au plus), combien de nouveaux joueurs sont venus, combien ont fini le tutoriel, combien sont revenus un autre jour, et à chaque étape combien l'ont faite et combien s'y sont arrêtés, dont ceux partis après moins d'une minute de jeu. Avec `premier-geste`, il dit aussi combien ont fait le geste appris en premier (ouvrir le menu avec la touche), et en combien de temps. L'étape qui perd le plus de monde brille en rouge. Les joueurs venus avant que le guide mesure ce geste sont laissés de côté. Un joueur connecté n'est compté arrêté nulle part. Tout vient de la table du guide, lue hors du fil principal ; la console reçoit la même chose en texte. |
| Barre d'event | Un event annoncé par `/shguide annonce` (par exemple dans les commandes de rappel du bot des évènements : `shguide annonce {heure} {nom} \| events`) affiche à tout le serveur une barre violette avec son compte à rebours, `annonce-barre.minutes-avant` minutes avant son début. |
| Moments | À chaque moment du guide (tâche faite, cadeau pris, étape du tutoriel…), une liste de commandes de `moments` est lancée pour le joueur concerné, voir [Moments](#moments). |
| Accueil des nouveaux | Pour un joueur dont la toute première connexion a lieu avec le guide (section `accueil`), voir le tableau ci-dessous. |

L'accueil ne concerne que les nouveaux joueurs, les anciens ne voient rien de tout cela :

| Partie | Effet |
|---|---|
| Cadeau pour être resté (`accueil.rester`) | Donné après `minutes` minutes de jeu, comptées seulement quand `compte-si` est vrai (pas pendant l'AFK), avec une barre jaune et son compte à rebours en haut de l'écran. Il attend dans les récompenses de Jake. |
| Cadeau de demain (`accueil.demain`) | Annoncé le premier jour (menu de Jake, barre « Revenez demain », dialogue SHDialogs facultatif), puis mis dans les récompenses de Jake à la première connexion d'un autre jour, jusqu'à `jours` jours après l'arrivée. |
| Tutoriel (`accueil.tutoriel`) | Des étapes, chacune finie quand ses conditions `fait-si` sont vraies (passée tout de suite si le joueur l'a déjà faite). Une étape a un `clic` (menu de Jake, `/guide aller`), une `cible` (`monde x y z`) vers laquelle va la flèche, des commandes `debut` et `recompense`. La barre verte « Étape n/N » se remplit à chaque action (`progres` sur `sur`, ou `progres-si`), reste pleine un moment quand l'étape est faite (`barre-pleine-ticks`) et repart de 0 à la suivante. Objectif du moment avec les jetons `{tuto}`, `{tuto_texte}`, `{tuto_clic}`, `{tuto_description}`, `{tuto_n}` et `{tuto_total}`. |
| Aide pendant une étape (`accueil.tutoriel.etapes`) | `titre` et `sous-titre` s'écrivent en grand quand l'étape commence, et attendent qu'une fenêtre ouverte se ferme. `ici-si` et `sous-titre-ailleurs` : hors de l'endroit où elle se fait, le joueur lit comment y aller. `relances` : ce qui aide un joueur qui n'avance plus (« 20 titre », « 45 barre texte », « 90 [console] commande »), sans compter l'AFK ni le temps passé dans une fenêtre. `passe-si` : étape passée sans un mot (joueur Bedrock, sans clavier). `compteur: true` : la barre écrit « 8/16 ». `pause-apres` : secondes avant le titre suivant, quand l'étape finit par quelque chose à regarder. `{touche:key.swapOffhand}` écrit la touche réglée par le joueur |
| Calme pendant le tutoriel (`accueil.tutoriel`) | `messages-caches` : rappels et annonces que le joueur ne reçoit pas. `heure` : il voit son île en plein jour, lui seul. `rester.barre-pendant-tutoriel` : une seule barre à la fois. `rester.des-l-etape` : le cadeau vient à cette étape, sans attendre. `titre-attente-ticks` : un panneau qui lit `%shguide_titre%` s'efface avant un titre. `tant-que` : le tutoriel se ferme tout seul pour un habitué (le premier jour, une variable illisible ne le ferme pas). `touches-bedrock` (hors de `accueil`) : ce qui s'écrit à la place d'une touche pour un joueur sans clavier. Les bulles « Nouvelle(s) recette(s) » du jeu ne s'affichent pas (les recettes sont apprises). |
| Fin du tutoriel (`accueil.tutoriel`) | `fin` donne le cadeau, `fin-titre` et `fin-sous-titre` se montrent en grand dès que l'écran est libre. Rien d'autre ne vient pendant `fin-calme` secondes, puis tant qu'une fenêtre ou un menu est ouvert : pour les autres plugins, le joueur est encore dans le tutoriel (`%shguide_tutoriel%`, `%shguide_titre%`). `fin-ensuite` et l'annonce du cadeau de demain viennent après |
| Arrivée (`accueil.arrivee`) | À sa première entrée dans le monde des îles le premier jour, le joueur est envoyé `hauteur` blocs plus haut, assis, et redescend à `vitesse-descente` blocs par seconde sous un grand titre, avec des commandes à des ticks précis. S'il part en pleine descente, il retombe doucement à son retour. Avec `titre-seul`, les titres des autres plugins ne s'affichent pas jusqu'à la fin de la descente (demande packetevents). `barre` remplace le « Appuyez sur Maj » du jeu. `attente-si` et `attente` : ce qu'il lit tant que son île n'est pas prête, les titres du tutoriel patientent. |
| Flèche (`accueil.fleche`) | Une flèche (item display) à `devant` blocs du joueur, du côté de la cible, vers le haut ou le bas quand la cible est surtout au-dessus ou au-dessous, et la distance au-dessus (▲ ou ▼ quand elle est nettement plus haute ou plus basse), montrées à lui seul, tant que l'étape en cours a une `cible`. Elle est fixe dans le monde : tourner la tête, sauter ou se baisser ne la bouge pas, et un élan donné par le serveur (double saut) est compté dès son départ, elle n'est donc jamais rattrapée. Un mur la rapproche du joueur, une marche la relève. Rien n'est envoyé tant qu'elle ne change pas. `/guide fleche` la coupe ou la remet. |

La flèche sert aussi en dehors de l'accueil, à tous les joueurs, vers le lieu de l'objectif du moment (tableau du haut) et vers d'autres cibles : chaque entrée de la section `fleches` donne une `cible` (`monde x y z`, ou un placeholder qui le donne) et un `nom` ou un `texte`. Une cible de plusieurs points (`monde x y z x y z …`) est un chemin : la flèche avance dessus avec le joueur et montre toujours un endroit devant lui, sans se retourner quand il dépasse un point. `fin` est le texte laissé un moment quand la cible disparaît, pendant que la flèche s'efface. La première cible lisible passe avant celle du tutoriel : un joueur n'a jamais deux flèches. Le mouvement, l'inclinaison et les envois se règlent dans `accueil.fleche.reglages`.

Le plugin ne connaît aucun autre plugin : tout passe par des placeholders PlaceholderAPI et des commandes écrits dans `config.yml`. Les joueurs sont vérifiés un par un, chacun une fois par `verification-secondes`, et les placeholders du guide lisent seulement le dernier calcul. Une tâche faite n'est plus relue jusqu'à minuit, et les placeholders coûteux (`placeholders-lents`) sont lus moins souvent. Les quatre totaux de l'expansion `statistic` (`%statistic_mine_block%`, `%statistic_use_item%`, `%statistic_break_item%`, `%statistic_craft_item%`) sont additionnés par le guide lui-même : même total, lu beaucoup plus vite, et sans que l'expansion soit installée. Un total sert encore pendant `placeholders-lents.totaux-secondes` secondes (5 par défaut) pour le même joueur, et il est oublié à son départ.

Une tâche faite, le bouton des tâches quand il n'en reste plus et le dernier palier atteint se voilent de blanc et gardent leur icône, comme une perle de l'End qui se recharge. Réglage par objet dans `menus.yml` : `voile`, `voile-si`, et `sans-voile` pour l'objet que voit un jeu qui ne dessine pas le voile (Java avant la 1.21.2, Bedrock).

## Placeholders

| Placeholder | Valeur |
|---|---|
| `%shguide_objectif%` | Objectif du moment, court : ce qu'il faut faire s'il tient en `objectif-longueur-max` caractères, sinon son nom |
| `%shguide_objectif_nom%` / `%shguide_objectif_faire%` | Son nom / ce qu'il faut faire, en entier |
| `%shguide_objectif_detail%` | Première ligne de sa description |
| `%shguide_ligne%` | Ligne du scoreboard : étape du tutoriel, cadeau prêt, ou tâches et série (`scoreboard` de `messages.yml`) |
| `%shguide_programme%` / `%shguide_programme_total%` | Tâches faites / tâches du jour |
| `%shguide_serie%` / `%shguide_record%` | Série actuelle / meilleure série |
| `%shguide_joker%` | oui si le joker de la semaine est encore là |
| `%shguide_recompense_prete%` / `%shguide_cadeaux%` | oui si un cadeau attend / nombre de cadeaux |
| `%shguide_alerte%` / `%shguide_alerte_texte%` | oui si Jake a quelque chose pour le joueur / ce que c'est (cadeau, nouveautés, tâches du jour pas encore vues) |
| `%shguide_fin_jour%` | Temps avant les nouvelles tâches |
| `%shguide_nouveautes_non_lues%` | Nouveautés que le joueur n'a pas encore vues |
| `%shguide_nouveautes_nombre%` / `%shguide_nouveaute_<n>%` | Nouveautés sorties depuis la dernière venue / titre de la n-ième |
| `%shguide_retour%` | Texte du retour guidé, sur plusieurs lignes |
| `%shguide_menu_vu%` | oui si le joueur a ouvert le menu de Jake aujourd'hui |
| `%shguide_nouveau%` | oui pour un joueur arrivé depuis l'accueil (premier jour connu), non pour un ancien |
| `%shguide_accueil_temps%` | Temps de jeu restant avant le cadeau « rester » (m:ss), vide une fois le cadeau donné |
| `%shguide_tutoriel%` / `%shguide_tutoriel_fini%` | oui tant que le tutoriel est en cours, et que le joueur en lit la fin / oui quand il est terminé |
| `%shguide_tutoriel_etape%` / `%shguide_tutoriel_total%` | Numéro de l'étape en cours (0 hors du tutoriel) / nombre d'étapes |
| `%shguide_titre%` | oui pendant qu'un titre du tutoriel est à l'écran, et un peu avant (`titre-attente-ticks`), sinon non |
| `%shguide_objectif_clic%` | Ce que lance l'objectif du moment (`is go`, `vendre`...) |
| `%shguide_accueil_pris%` | oui quand le cadeau « rester » est pris |
| `%shguide_tutoriel_texte%` | Texte de l'étape en cours, vide si le tutoriel est fini |

## Moments

La section `moments` de `config.yml` donne, pour chaque moment du guide, une liste de commandes lancées pour le joueur concerné, sur le fil principal. Elles s'écrivent comme les autres listes de commandes du fichier : `[console] …`, ou une commande que le joueur lance lui-même. `{joueur}` et les jetons du moment sont remplacés d'abord, puis les placeholders PlaceholderAPI, lus pour ce joueur. Les jetons de texte libre (`{tache}`, `{etape}`, `{nom}`) sont donnés sans le caractère `%`, pour qu'un texte ne devienne jamais un placeholder ; les jetons numériques peuvent servir dans un placeholder (`%x_{palier}%`). Une liste vide ou absente ne fait rien, et le plugin ne sait pas ce que font ces commandes : un autre plugin peut s'y brancher sans que le guide le connaisse.

```yaml
moments:
  tache-faite:
    - "[console] say {joueur} a fini une tâche, {faites} sur {total} : {tache}"
```

| Moment | Quand | Jetons |
|---|---|---|
| `tache-faite` | Une tâche du jour vient d'être faite, pas la dernière | `{tache}` son texte, `{faites}` `{total}` `{restantes}` |
| `programme-complet` | La dernière tâche du jour vient d'être faite | `{serie}` |
| `palier` | Un palier de série vient d'être atteint | `{palier}` le jour du palier |
| `cadeau-pret` | Un cadeau vient d'arriver dans les récompenses (jour complet, palier, cadeau de bienvenue, cadeau du lendemain) | `{cadeaux}` ceux qui attendent |
| `cadeau-pris` | Le joueur vient de récupérer un cadeau, un lancement par cadeau (« tout récupérer » en lance plusieurs) | `{sorte}` : `jour`, `palier`, `bienvenue` ou `demain` |
| `etape-faite` | Une étape du tutoriel vient d'être faite | `{etape}` son identifiant, `{numero}` `{total}` |
| `tutoriel-fini` | Le tutoriel est fini | |
| `retour` | Le joueur revient après l'absence qui déclenche le retour guidé, en même temps que son dialogue | `{jours}` |
| `annonce` | Une annonce d'event devient visible pour le joueur (barre ou objectif du moment), une fois par annonce et par joueur, même s'il se reconnecte. Elle part pour `moments-par-seconde` joueurs au plus à chaque seconde | `{nom}` l'event, `{minutes}` avant son début |

Un jour complet lance `programme-complet`, puis `palier` si la série atteint un palier, puis `cadeau-pret`. La récompense propre à une tâche (`recompense`, voir Tâches du jour) n'est pas un moment : elle part aussi pour la dernière tâche du jour, avant `programme-complet`. Une annonce est un nom et une minute de début : les rappels du bot (`shguide annonce HH:MM …`) d'un même event restent la même annonce. Un redémarrage du serveur ou un rechargement du plugin oublie ce qui a été dit : l'annonce repart pour tous les joueurs au rappel suivant du bot. Un moment inconnu ou une valeur qui n'est pas une liste est refusé par `/shguide reload`, qui nomme la clé ; au démarrage, la section `moments` invalide est ignorée (la console nomme la clé, aucun moment ne part) et le guide démarre quand même.

## Dépendances

- Obligatoires : `PlaceholderAPI`
- Optionnelles : `SHSkins` (base commune des têtes), `packetevents` (la flèche, envoyée en paquets ; sans lui, pas de flèche)

Le guide garde l'état des joueurs dans une base MariaDB (table `shguide_joueurs`, créée toute seule). Une base qui ne répond pas, au démarrage ou à une connexion, est réessayée tant que le joueur est là. Les placeholders des cibles (`fleches`) sont lus hors du fil principal, et celui d'un plugin en panne laisse son texte tel quel : la console le dit, le guide continue.

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/guide [écran]` | — | Accueil de Jake, ou un de ses écrans (`taches`, `recompenses`, `nouveautes`, `aide`, `premiers-pas`, accents facultatifs) | `shguide.use` |
| `/guide retour [commande]` | — | Bouton Retour d'un menu que Jake peut ouvrir : revient à l'écran de Jake d'où vient le joueur, sinon lance la commande | `shguide.use` |
| `/guide aller` | — | Lance le clic de l'objectif du moment | `shguide.use` |
| `/guide fleche` | — | Coupe ou remet la flèche (tutoriel, objectif du moment) | `shguide.use` |
| `/guide question` | — | Pose une question à Jake, quand la section `question` est réglée | `shguide.use` |
| `/shguide reload` | — | Recharge les quatre fichiers ; si l'un est invalide, rien ne change et le message donne le fichier et la clé. Au démarrage, une nouveauté illisible est laissée de côté et un `menus.yml` illisible est remplacé par celui du jar : le guide marche, la console le dit | `shguide.admin.reload` |
| `/shguide info <joueur>` | — | Programme, série et dates d'un joueur | `shguide.admin.info` |
| `/shguide newcomers [jours]` | `nouveaux` | Où s'arrêtent les nouveaux joueurs dans le tutoriel, sur 7 jours si rien n'est précisé | `shguide.admin.newcomers` |
| `/shguide annonce <minutes\|HH:MM> <texte> \| <commande>` | — | Event qui commence dans `<minutes>` ou à `HH:MM` : il devient l'objectif du moment de tout le serveur `annonce-avant-minutes` avant son début, et sa barre de compte à rebours s'affiche `annonce-barre.minutes-avant` avant. L'annoncer plusieurs fois remplace l'annonce. | `shguide.admin.annonce` |
| `/shguide set <joueur> <serie\|jour\|derniere-venue\|dernier-complet\|premier-jour> <valeur>` | — | Corrige un joueur (dates au format 2026-11-23, `aucun` efface `dernier-complet` et `premier-jour`) | `shguide.admin.set` |
| `/shguide accueil <joueur> <nouveau\|fin\|arrivee>` | — | Refait du joueur un nouveau joueur (cadeaux, tutoriel et arrivée remis à zéro), finit son tutoriel, ou rejoue son arrivée là où il est | `shguide.admin.accueil` |
| `/shguide reset <joueur>` | — | Remet le guide du joueur à zéro | `shguide.admin.reset` |

`shguide.admin` donne toutes les sous-commandes de `/shguide`. `shguide.use` est `op` par défaut : les joueurs le reçoivent par leur groupe.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shguide.use` | Ouvrir le menu de Jake (`/guide`). | `op` |
| `shguide.admin` | Toutes les sous-commandes de `/shguide`. | `op` |
| `shguide.admin.reload` | Recharger les quatre fichiers de configuration. | `op` |
| `shguide.admin.info` | Voir l'état du guide d'un joueur. | `op` |
| `shguide.admin.newcomers` | Voir où s'arrêtent les nouveaux joueurs dans le tutoriel. | `op` |
| `shguide.admin.annonce` | Annoncer un event qui commence bientôt. | `op` |
| `shguide.admin.set` | Corriger la série ou les dates d'un joueur. | `op` |
| `shguide.admin.reset` | Remettre à zéro le guide d'un joueur. | `op` |
| `shguide.admin.accueil` | Refaire d'un joueur un nouveau joueur, finir son tutoriel ou rejouer son arrivée (essais). | `op` |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHGuide/
├── <a href="src/main/resources/config.yml">config.yml</a>       base de données, tâches, récompenses, série, objectifs et leurs lieux, question à Jake, retour, sons, moments, exemple d'accueil (commenté)
├── <a href="src/main/resources/menus.yml">menus.yml</a>        les écrans de Jake : cases, icônes, textes, conditions, clics
├── <a href="src/main/resources/nouveautes.yml">nouveautes.yml</a>   une entrée par nouveauté
└── <a href="src/main/resources/messages.yml">messages.yml</a>     messages du chat, objectif, scoreboard, alerte, retour
</pre>

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>

package org.Cry_Legende.sHGuide;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** État du guide d'un joueur, enregistré en JSON dans shguide_joueurs. Dates au format 2026-11-23. */
public final class PlayerState {

    /** Pseudo, pour lire la table à la main. */
    public String name;
    /** Jour du programme en cours. */
    public String day;
    /** Palier du jour (1 à 5), 0 tant qu'il n'est pas lu. */
    public int palier;
    /** Tâche tournante du jour. */
    public String rotating;
    /** Valeur de chaque compteur au début de la journée (tâche#numéro du compteur). */
    public Map<String, Double> baselines = new HashMap<>();
    /** Tâches à condition, décidées une fois par jour : « garde » ou l'id de la tournante qui la remplace. */
    public Map<String, String> choices = new HashMap<>();
    /** Tâches faites aujourd'hui. */
    public Set<String> done = new HashSet<>();
    /** Programme du jour complet. */
    public boolean completed;
    /** Dernier jour complet. */
    public String lastComplete;
    public int streak;
    public int best;
    /** Meilleure série juste avant le dernier jour complet : sert à dire, au cadeau, que ce jour a battu le record. */
    public int recordBefore;
    /** Semaines dont le joker est utilisé (2026-W48). */
    public Set<String> jokerWeeks = new HashSet<>();
    /** Cadeaux à récupérer dans le menu : « jour:<id> », « palier:7 », « accueil:rester » ou « accueil:demain ». */
    public List<String> pending = new ArrayList<>();
    /** Dernier jour de connexion. */
    public String lastSeen;
    /** Nouveautés déjà vues dans l'écran des nouveautés (clés de nouveautes.yml). */
    public Set<String> newsRead = new HashSet<>();
    /** Dernier jour où le menu a été ouvert. */
    public String alertSeen;
    /** Premier jour d'un nouveau joueur (accueil) ; null pour un joueur venu avant l'accueil. */
    public String firstDay;
    /** Secondes de jeu comptées pour le cadeau « rester » (premier jour seulement). */
    public int staySeconds;
    /** Cadeaux d'accueil déjà mis dans les récompenses : « rester », « demain ». */
    public Set<String> welcome = new HashSet<>();
    /** Étapes du tutoriel faites. */
    public Set<String> tutoDone = new HashSet<>();
    /** Étape dont les commandes « debut » ont été lancées. */
    public String tutoStarted;
    /** Avancée brute (0 à 1) de cette étape quand elle a commencé : sa barre part de là. Null si elle n'a pas pu être lue. */
    public Double tutoBase;
    /** Tutoriel fini (ou jamais commencé pour un ancien joueur). */
    public boolean tutoFinished;
    /** Secondes de jeu dans le tutoriel, comptées jusqu'au premier geste (« premier-geste », la touche du menu). */
    public int tutoSeconds;
    /** Ces secondes au moment du premier geste ; null tant qu'il ne l'a pas fait. */
    public Integer firstMove;
    /** « tant-que » est faux : ce joueur n'a plus besoin du tutoriel. Relu à chaque connexion, jamais enregistré. */
    public transient boolean tutoOver;
    /** Séquence d'arrivée sur l'île déjà jouée. */
    public boolean arrived;
    /** Flèche (tutoriel, objectif du moment) coupée par le joueur (/guide fleche). */
    public boolean arrowOff;

    static PlayerState fresh(String name) {
        PlayerState s = new PlayerState();
        s.name = name;
        return s;
    }

    /** Gson laisse null les collections absentes d'un ancien JSON. */
    PlayerState normalize() {
        if (baselines == null) {
            baselines = new HashMap<>();
        }
        if (choices == null) {
            choices = new HashMap<>();
        }
        if (done == null) {
            done = new HashSet<>();
        }
        if (jokerWeeks == null) {
            jokerWeeks = new HashSet<>();
        }
        if (pending == null) {
            pending = new ArrayList<>();
        }
        if (welcome == null) {
            welcome = new HashSet<>();
        }
        if (newsRead == null) {
            newsRead = new HashSet<>();
        }
        if (tutoDone == null) {
            tutoDone = new HashSet<>();
        }
        return this;
    }
}

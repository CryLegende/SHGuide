package org.Cry_Legende.sHGuide;

import com.google.gson.Gson;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Table shguide_joueurs : une ligne par joueur, son état en JSON. Méthodes bloquantes, hors du fil principal. */
final class GuideStore {

    private static final Gson GSON = new Gson();

    private final DataSource source;
    private volatile boolean table;

    GuideStore(DataSource source) {
        this.source = source;
    }

    /**
     * Une connexion, la table créée avec la première : une base qui répond après le démarrage du serveur sert dès qu'elle est là.
     */
    private Connection open() throws SQLException {
        Connection c = source.getConnection();
        if (!table) {
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE IF NOT EXISTS shguide_joueurs ("
                        + "uuid CHAR(36) NOT NULL PRIMARY KEY, "
                        + "name VARCHAR(16) NOT NULL, "
                        + "data MEDIUMTEXT NOT NULL, "
                        + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP"
                        + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
                table = true;
            } catch (SQLException e) {
                c.close();
                throw e;
            }
        }
        return c;
    }

    /** Vérifie que la base répond ; crée la table si elle manque. */
    void check() throws SQLException {
        open().close();
    }

    PlayerState load(UUID id) throws SQLException {
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement("SELECT data FROM shguide_joueurs WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? fromJson(rs.getString(1)) : null;
            }
        }
    }

    /** L'état des joueurs dont le premier jour est « since » ou après. */
    Map<UUID, PlayerState> newcomers(LocalDate since) throws SQLException {
        Map<UUID, PlayerState> out = new HashMap<>();
        // une ligne pas touchée depuis ne peut pas être celle d'un nouveau : son JSON n'est pas ouvert
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, data FROM shguide_joueurs WHERE updated_at >= ? "
                     + "AND JSON_VALUE(data, '$.firstDay') >= ?")) {
            ps.setString(1, since.minusDays(1) + " 00:00:00");
            ps.setString(2, since.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(UUID.fromString(rs.getString(1)), fromJson(rs.getString(2)));
                }
            }
        }
        return out;
    }

    static PlayerState fromJson(String json) {
        return GSON.fromJson(json, PlayerState.class).normalize();
    }

    static String toJson(PlayerState s) {
        return GSON.toJson(s);
    }

    void save(UUID id, PlayerState s) throws SQLException {
        save(id, s.name, toJson(s));
    }

    void save(UUID id, String name, String json) throws SQLException {
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO shguide_joueurs (uuid, name, data) VALUES (?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE name = VALUES(name), data = VALUES(data)")) {
            ps.setString(1, id.toString());
            ps.setString(2, name);
            ps.setString(3, json);
            ps.executeUpdate();
        }
    }
}

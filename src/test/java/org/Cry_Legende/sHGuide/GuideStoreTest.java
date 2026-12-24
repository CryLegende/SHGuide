package org.Cry_Legende.sHGuide;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lecture et écriture d'un joueur, sur une base en mémoire. */
class GuideStoreTest {

    private static DataSource base() {
        JdbcDataSource base = new JdbcDataSource();
        base.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DB_CLOSE_DELAY=-1");
        return base;
    }

    @Test
    void roundTrip() throws Exception {
        GuideStore store = new GuideStore(base());
        UUID id = UUID.randomUUID();
        assertNull(store.load(id));
        PlayerState s = PlayerState.fresh("Bot");
        s.streak = 5;
        s.pending.add("jour");
        s.baselines.put("vote#0", 12.0);
        s.jokerWeeks.add("2026-W48");
        store.save(id, s);
        s.streak = 6;
        store.save(id, s);
        PlayerState back = store.load(id);
        assertEquals(6, back.streak);
        assertEquals(12.0, back.baselines.get("vote#0"));
        assertTrue(back.jokerWeeks.contains("2026-W48"));
    }

    @Test
    void uneBaseAbsenteAuDemarrageSertDesQuElleRepond() throws Exception {
        DataSource real = base();
        AtomicInteger refused = new AtomicInteger(2);
        DataSource late = (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{DataSource.class}, (proxy, m, args) -> {
            if (m.getName().equals("getConnection") && refused.getAndDecrement() > 0) {
                throw new SQLException("base éteinte");
            }
            try {
                return m.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        });
        GuideStore store = new GuideStore(late);
        UUID id = UUID.randomUUID();
        assertThrows(SQLException.class, store::check);
        assertThrows(SQLException.class, () -> store.load(id));
        assertNull(store.load(id));
        store.save(id, PlayerState.fresh("Bot"));
        assertEquals("Bot", store.load(id).name);
    }
}

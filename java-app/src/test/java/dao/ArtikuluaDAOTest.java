package dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import utils.DBKonexioa;

/**
 * ArtikuluaDAO-ren kode-sorrera probatzen du (G-NNN-AA).
 *
 * <p>
 * 2099 urtea erabiltzen du (atzizkia "99"), benetako datuak ez ukitzeko.
 * </p>
 *
 * @author Yeray Garrido Parra
 */
public class ArtikuluaDAOTest {

    private static final Date DATA_2099 = Date.valueOf("2099-01-15");

    @AfterEach
    public void garbitu() throws Exception {
        try (Connection con = DBKonexioa.getKonexioa();
                PreparedStatement ps = con.prepareStatement("DELETE FROM ARTIKULUA WHERE id_artikulua LIKE 'G-%-99'")) {
            ps.executeUpdate();
        }
    }

    @Test
    @DisplayName("Kodea sarrera-dataren urtearekin eta 001etik sortzen da")
    public void testLehenKodea() {
        String kodea = ArtikuluaDAO.gehitu("JUNIT lehena", "Proba", false, 0, 0, DATA_2099, null);
        assertEquals("G-001-99", kodea);
    }

    @Test
    @DisplayName("Artikulu bat ezabatu ondoren ez da kode bat errepikatzen")
    public void testEzabatuOndorenEzDaErrepikatzen() {
        String lehena = ArtikuluaDAO.gehitu("JUNIT A", "Proba", false, 0, 0, DATA_2099, null);
        String bigarrena = ArtikuluaDAO.gehitu("JUNIT B", "Proba", false, 0, 0, DATA_2099, null);
        assertEquals("G-001-99", lehena);
        assertEquals("G-002-99", bigarrena);

        assertTrue(ArtikuluaDAO.ezabatu(lehena), "Lehen artikulua ezabatu behar da");

        // COUNT(*) + 1-ekin hemen G-002-99 aterako litzateke berriro eta INSERTak huts egingo luke
        String hirugarrena = ArtikuluaDAO.gehitu("JUNIT C", "Proba", false, 0, 0, DATA_2099, null);
        assertNotNull(hirugarrena, "Artikulua gorde behar da");
        assertEquals("G-003-99", hirugarrena);
    }
}

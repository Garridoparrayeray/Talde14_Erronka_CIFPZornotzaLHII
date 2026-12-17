package utils;

import java.io.File;
import java.io.InputStream;
import java.util.Properties;

/**
 * Konfigurazioaren irakurketa zentralizatzen duen klasea. Lehentasuna:
 * ingurune-aldagaiak > application.properties > balioak lehenetsiak.
 *
 * @author Yeray Garrido
 */
public class AppConfig {

    private static final Properties PROPS = new Properties();

    static {
        try (InputStream is = AppConfig.class.getResourceAsStream("/application.properties")) {
            if (is != null) {
                PROPS.load(is);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Ingurune-aldagaietatik, proiektuaren errotik (docker-compose.yml dagoen
     * karpetatik) edo application.properties fitxategitik karpeta baten bide
     * absolutua ebazten du.
     *
     * @param envKey       Ingurune-aldagaiaren eta propietatearen gakoa
     * @param karpetaIzena Karpeta-izen lehenetsia
     * @return Karpeta horren bide absolutua
     */
    private static String ebatziBidea(String envKey, String karpetaIzena) {
        String env = System.getenv(envKey);
        if (env != null && !env.isEmpty()) {
            return new File(env).getAbsolutePath();
        }
        File erroa = aurkituProiektuErroa();
        if (erroa != null) {
            return new File(erroa, karpetaIzena).getAbsolutePath();
        }
        String val = PROPS.getProperty(envKey, karpetaIzena);
        File f = new File(val);
        if (!f.isAbsolute()) {
            f = new File(System.getProperty("user.dir"), val);
        }
        return f.getAbsolutePath();
    }

    private static File aurkituProiektuErroa() {
        File dir = bilatuCompose(new File(System.getProperty("user.dir")));
        if (dir != null) {
            return dir;
        }
        try {
            File jarFile = new File(AppConfig.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return bilatuCompose(jarFile.getParentFile());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static File bilatuCompose(File hasiera) {
        File dir = hasiera;
        for (int i = 0; i < 6 && dir != null; i++) {
            if (new File(dir, "docker-compose.yml").isFile()) {
                return dir;
            }
            dir = dir.getParentFile();
        }
        return null;
    }

    /**
     * Partekatutako datuak karpetaren bide absolutua itzultzen du.
     *
     * @return Partekatutako datuak karpetaren bide absolutua
     */
    public static String getExportBidea() {
        return ebatziBidea("EXPORT_BIDEA", "partekatutako_datuak");
    }

    /**
     * Irudien azpikarpeta (exportBidea/irudiak) XML/web biderako itzultzen du.
     *
     * @return Irudien azpikarpetaren bide osoa
     */
    public static String getIrudiakBidea() {
        return getExportBidea() + File.separator + "irudiak";
    }

    /**
     * XML fitxategiaren bide osoa itzultzen du.
     *
     * @return artikuluak.xml fitxategiaren bide absolutua
     */
    public static String getXmlBidea() {
        return getExportBidea() + File.separator + "artikuluak.xml";
    }

    /**
     * Artikulu-irudiak karpetaren bide absolutua itzultzen du; aplikazioak
     * erabiltzen duen argazki-biltegi nagusia.
     *
     * @return artikulu_irudiak/ karpetaren bide absolutua
     */
    public static String getArtikuluIrudiakBidea() {
        return ebatziBidea("IRUDIAK_BIDEA", "artikulu_irudiak");
    }

    /**
     * Sinadura-dokumentuen karpetaren bide absolutua itzultzen du.
     *
     * @return sinadurak/ azpikarpetaren bide absolutua
     */
    public static String getSinaduraBidea() {
        return getExportBidea() + File.separator + "sinadurak";
    }
}

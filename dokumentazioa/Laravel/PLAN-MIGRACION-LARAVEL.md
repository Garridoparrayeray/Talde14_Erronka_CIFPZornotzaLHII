# Plan de migración: de JavaFX a Laravel 13 (con PWA offline)

> Documento autocontenido para ejecutarlo en cualquier sesión nueva.
> Estado: 21-12-2026 · commit `79b149d`.
> Las decisiones de la sección 2 ya están tomadas: no se vuelven a preguntar salvo que el equipo las cambie.

---

## 1. Objetivo

Migrar el back-office de **Galdutakoak** (Bermeoko Udala) desde la aplicación de escritorio JavaFX (`java-app/`) a una aplicación web Laravel, **casi 1:1**: mismas pantallas, mismos campos, mismos textos en euskera, mismas validaciones y mismas reglas de negocio. La app Java funciona de punta a punta y es la referencia: si una pantalla de Laravel hace algo distinto, es un fallo, salvo que esté en la sección 9 («Diferencias deliberadas»).

- **Backend:** Laravel 13 sobre PHP 8.4-FPM en Docker (las mismas versiones que noteplus). Nada de PHP ni Composer en Windows: todo `composer`, `php artisan` y `phpunit` se ejecuta dentro del contenedor `laravel-app`.
- **Vistas:** Blade + CSS nativo piramidal (sección 6) + JS vanilla con ES modules (sin Node, sin Alpine, sin CDN).
- **Idioma:** interfaz en euskera, con los textos sacados tal cual de los FXML y controladores Java a `lang/eu/`; `lang/es/` con las mismas claves.
- **Offline:** PWA instalable + Service Worker + IndexedDB + cola de sincronización FIFO. Es el equivalente web de `BiltegiLokala.java`, que ya guarda una copia local (`store.dat`) y una cola de operaciones pendientes que reenvía a la BD al reconectar.
- **Base de datos:** MariaDB 11 con `db/init/*.sql` **sin tocar**: 13 tablas, 5 triggers, 2 procedimientos, 3 roles y hashes BCrypt `$2a$10$`. Laravel no añade tablas: `SESSION_DRIVER=file` y `CACHE_STORE=file`, y no hay migraciones de Laravel.
- **Portal ciudadano (`frontend/`):** intacto en Nginx (`:8000`). Laravel regenera `partekatutako_datuak/artikuluak.xml` igual que Java, cumpliendo `frontend/xsd/artikuluak.xsd`.

---

## 2. Decisiones tomadas (21-12-2026)

| Tema | Decisión | Porqué |
|---|---|---|
| Versión | Laravel 13 + PHP 8.4 | Las mismas que noteplus: un solo stack que mantener. |
| Java | **Convive** con Laravel hasta que la checklist de paridad (sección 11) esté entera en verde | La erronka se entrega y evalúa con Java (rúbrica de Programazioa: clase abstracta, herencia, excepción propia, JavaFX). Además, la guía `Abiarazte-gida.pdf` y el ZIP explican el `.exe`. |
| Nombres en el código | **Euskera**, como el Java y la BD (`Artikulua`, `ErreklamazioaService`, `kodeaSortu()`) | La BD está en euskera y no se toca; traducir a inglés obligaría a mapear cada columna. |
| CSS | **CSS piramidal** con solo `>` y sangría por tabulaciones (sección 6), como en horion | Decisión del equipo. |
| JS | Vanilla con ES modules en `public/js/` | Norma de noteplus: nada que compilar, funciona offline sin descargar nada. |
| Normas de código | Las de noteplus, adaptadas (sección 7) | Mismo estilo en todos los proyectos del equipo. |
| Autoría | Commits y PR a nombre de quien los firma, sin `Co-Authored-By` ni firma de IA | Norma de noteplus (regla 24). |

---

## 3. Arquitectura

```mermaid
flowchart LR
    subgraph Browser["Navegador (back-office PWA)"]
        UI["Blade + CSS piramidal + JS vanilla"]
        SW["Service Worker (sw.js)"]
        IDB["IndexedDB (snapshot + cola)"]
        UI <--> SW
        UI <--> IDB
    end

    subgraph Citizen["Navegador (portal ciudadano)"]
        Portal["frontend/ (intacto)"]
    end

    subgraph Docker["Docker Compose (erronka-net)"]
        NginxBO["laravel-web Nginx :8080"]
        PHP["laravel-app PHP 8.4-FPM"]
        Java["java-app noVNC :6080 (hasta la paridad)"]
        NginxPub["web Nginx :8000"]
        DB["erronka_db MariaDB 11 :3306"]
        Adm["erronka_adminer :8081"]
        VolShared["partekatutako_datuak/"]
        VolImg["artikulu_irudiak/"]
    end

    UI -->|":8080"| NginxBO
    NginxBO -->|"FastCGI :9000"| PHP
    PHP -->|"PDO + triggers + SP"| DB
    Java --> DB
    PHP -->|"XML, backups, firmas"| VolShared
    PHP -->|"fotos"| VolImg
    Portal -->|":8000"| NginxPub
    NginxPub -->|"/datuak (ro)"| VolShared
    NginxPub -->|"/irudiak (ro)"| VolImg
    Adm --> DB
```

| Servicio | Contenedor | Puerto | Papel |
|---|---|---|---|
| `db` | `erronka_db` | `3306` | MariaDB 11 (`erronka_galduak`) |
| `laravel-app` | `erronka_laravel` | interno `9000` | PHP 8.4-FPM + Composer + Artisan |
| `laravel-web` | `erronka_backoffice` | `8080` | Nginx para Laravel y `/irudiak` |
| `java-app` | `erronka_desktop` | `6080` | JavaFX por noVNC. **Se queda** hasta la paridad |
| `web` | `erronka_web` | `8000` | Portal ciudadano (`frontend/`, intacto) |
| `adminer` | `erronka_adminer` | `8081` | Administración de la BD |

Volúmenes de `laravel-app`:
- `./partekatutako_datuak:/var/www/shared/partekatutako_datuak` (XML, backups SQL, `azken_kopia.txt`, `sinadurak/`)
- `./artikulu_irudiak:/var/www/shared/artikulu_irudiak` (fotos)
- `./logs:/var/www/shared/logs`
- `./frontend/xsd:/var/www/shared/xsd:ro` (validar el XML en los tests)

Java y Laravel escriben el mismo `artikuluak.xml` a partir de la misma BD. Mientras convivan, los dos deben generar el mismo contenido (sección 5.6).

---

## 4. Base de datos (referencia exacta)

> MariaDB en Linux distingue mayúsculas en los nombres de tabla. Cada modelo declara `$table` en MAYÚSCULAS, `$primaryKey` exacto y `public $timestamps = false;`.

### 4.1 Tablas y modelos (`db/init/01-schema.sql`)

| Modelo | Tabla | Clave | Detalles |
|---|---|---|---|
| `Rola` | `ROLA` | `id_rola` | `deskribapena`: `Administratzailea`, `Langilea`, `Ikuslea` |
| `Langilea` | `LANGILEA` | `id_langile` | Extiende `Authenticatable`. `izena`, `abizena`, `erabiltzailea` (único), `pasahitza_hash`, `id_rola`. `getAuthPassword()` devuelve `pasahitza_hash`; `getRememberTokenName()` devuelve `''` |
| `Kategoria` | `KATEGORIA` | `id_kategoria` | `izena` |
| `Kokalekua` | `KOKALEKUA` | `id_kokalekua` | `armairua`, `apala` (anulable), `bha_da` (bool). Texto, como `Kokalekua.getKokalekuOsoa()`: `armairua - apala` (o solo `armairua` si no hay `apala`) y, si `bha_da`, se añade ` [BHA]` |
| `Hartzailea` | `HARTZAILEA` | `id_hartzailea` | Base 1:1: `helbidea`, `telefonoa`, `emaila` |
| `Jabea` | `JABEA` | `id_hartzailea` | `$incrementing = false`. `nan` (único), `izena`, `abizena`, `herria`, `pk`, `probintzia` |
| `Erakundea` | `ERAKUNDEA` | `id_hartzailea` | `$incrementing = false`. `ift` (único), `izen_ofiziala` |
| `Artikulua` | `ARTIKULUA` | `id_artikulua` | `$incrementing = false`, `$keyType = 'string'` (`G-NNN-AA`). `a_izena`, `a_deskribapena`, `egoera`, `iragankorra`, `sarrera_data`, `iraungitze_data`, `argazkia`, `id_kategoria`, `id_kokalekua` |
| `Aurkitzailea` | `AURKITZAILEA` | `id_aurkitzailea` | `izena`, `abizena`, `telefonoa`, `emaila`, `aurkipen_lekua`, `id_artikulua` |
| `Erreklamazioa` | `ERREKLAMAZIOA` | `id_erreklamazio` | `erreklamazio_data`, `errek_egoera`, `deskribapen_bilatua`, `id_hartzailea`, `id_langile`, `id_kategoria` |
| `Emanaldia` | `EMANALDIA` | `id_emanaldia` | `emate_data`, `oharrak`, `dokumentu_bidea`, `id_artikulua` (único), `id_hartzailea`, `id_langile` |
| `Mugimendua` | `MUGIMENDUA` | `id_mugimendua` | `data` (DATETIME), `mota`, `deskribapena`, `id_artikulua`, `id_langile` |
| `Jakinarazpena` | `JAKINARAZPENA` | `id_jakinarazpena` | `bidaltze_data`, `kanala`, `mezua`, `irakurrita`, `id_erreklamazio`, `id_artikulua` |

### 4.2 Triggers y procedimientos (no repetir su efecto en PHP)

`db/init/04-trigger.sql`:
1. `trg_emanaldia_eguneratu_artikulua` (`AFTER INSERT ON EMANALDIA`): pone `ARTIKULUA.egoera = 'bueltatua'`. No hacer ese `UPDATE` a mano al formalizar una entrega.
2. `trg_historial_estado_artikulua` (`AFTER UPDATE ON ARTIKULUA`): si cambia `egoera`, inserta en `MUGIMENDUA` con `mota` `irteera_jabea`, `iraungitze_alerta` o `barne_mugimendua`.
3. `trg_blokeatu_bueltatuak` (`BEFORE UPDATE ON ARTIKULUA`): `SQLSTATE '45000'` si se cambia el estado de un artículo ya `bueltatua`. Se captura la `QueryException` y se enseña un mensaje en euskera.
4. `trg_validar_fechas_ins` y `trg_validar_fechas_upd`: `SQLSTATE '45000'` si `iraungitze_data < sarrera_data`.

`db/init/05-procedures.sql`:
- `sp_iraungitakoak_kudeatu(OUT p_eguneratutako_kopurua INT)`: pasa a `iraungita` los `aurkitua` con `iraungitze_data < CURDATE()`. Se llama al cargar `/panela`, tras un alta en `/erregistroa` y en `/admin/iraungitakoak`.
- `sp_erreklamazioa_ebatzi(...)`: existe en la BD, pero `EmanaldiaService` hace la transacción completa (con `dokumentu_bidea` y `id_langile`) y después marca la reclamación como `ebatzita`.

### 4.3 Usuarios de prueba (`db/init/03-seed.sql`)

Contraseña `1234` para los tres, hash jBCrypt `$2a$10$...`. `Hash::check()` lo verifica sin migrar nada.
- `admin` → `Administratzailea` (`id_rola = 1`)
- `langile1` → `Langilea` (`id_rola = 2`)
- `ikusle1` → `Ikuslea` (`id_rola = 3`)

Laravel se conecta a MariaDB con un único usuario (`admin`), igual que la app Java. Los permisos los aplica la aplicación (sección 4.4). Los 3 roles de MariaDB se quedan como parte del diseño de la BD.

### 4.4 Permisos por rol

Igual que `MainController.java` e `InbentarioController.java` tras las correcciones del 21-12-2026.

| Ruta / función | Administratzailea | Langilea | Ikuslea |
|---|:---:|:---:|:---:|
| `/panela` | Sí | Sí | Sí |
| `/inbentarioa`: ver, filtrar, foto | Sí | Sí | Sí |
| `/inbentarioa`: editar, borrar, importar/exportar XML | Sí | Sí | No (403 y oculto) |
| `/erregistroa` | Sí | Sí | Sí |
| `/erreklamazioak` | Sí | Sí | No (403 y oculto) |
| `/emanaldia` | Sí | Sí | No (403 y oculto) |
| `/galdu-dabenak` | Sí | Sí | No (403 y oculto) |
| `/babes-kopia` y `/sinadurak/{fitxategia}` | Sí | Sí | No (403 y oculto) |
| `/admin/*` | Sí | No (403) | No (403) |

La matriz vive en un solo sitio: `Gate::define()` en `AppServiceProvider`, usada en las rutas (`->can('...')`) y en Blade (`@can`). El administrador puede cambiar a la vista de Langilea y volver, como el botón «Langilera aldatu» de Java.

---

## 5. Reglas de negocio

1. **Código `G-NNN-AA`** (`ArtikuluaService::kodeaSortu()`): `AA` son los dos últimos dígitos del año de `sarrera_data`. Secuencia: `SELECT COALESCE(MAX(CAST(SUBSTRING(id_artikulua, 3, 3) AS UNSIGNED)), 0) + 1 FROM ARTIKULUA WHERE id_artikulua LIKE 'G-%-AA'`, dentro de `DB::transaction()` con `lockForUpdate`. Java ya lo hace así desde el commit `cc61014` (antes usaba `COUNT(*) + 1` y repetía códigos tras borrar).
2. **Caducidad:** `iraungitze_data = sarrera_data + 730 días`.
3. **KPI «Iraungitzear (30 egun)»:** `egoera = 'aurkitua'` y `iraungitze_data BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY)`.
4. **Estados de `ARTIKULUA`** (`App\Enums\EgoeraArtikulua`), igual que `ArtikuluaDAO` y `Artikulua.getEgoeraTestua()`:

   | BD | UI | XML |
   |---|---|---|
   | `aurkitua` | Biltegian | `BILTEGIAN` |
   | `bueltatua` | Itzulita | `ITZULITA` |
   | `iraungita` | Iraungita | `IRAUNGITA` |
   | `artxibatua` | Iraungita | `IRAUNGITA` |

   El filtro de estado del inventario ofrece «Egoera guztiak», «Biltegian», «Itzulita» e «Iraungita», como en Java.
5. **Matching** (`ErreklamazioaMatchingService`, copia de `Erreklamazioa.bilatuBateragarriak`):
   - Solo artículos `aurkitua`.
   - Texto del artículo: `mb_strtolower(a_izena . ' ' . a_deskribapena)`; si la descripción es exactamente «—», no cuenta.
   - `deskribapen_bilatua` a minúsculas, `[^\p{L}\p{N}\s]` → espacio (con `/u`), se parte por espacios y se toman las palabras de **4 letras o más**.
   - Si alguna está contenida en el texto del artículo, es compatible.
   - Se usa en `/erreklamazioak` (panel de «Bat-etortze posibleak») y al registrar en `/erregistroa` (aviso si coincide con alguna reclamación `irekita`).
6. **XML** (`XmlExportService`, copia de `XMLExportazioa.java`):
   - Destino: `/var/www/shared/partekatutako_datuak/artikuluak.xml`. Se escribe en un fichero temporal y después `rename`, para que el portal nunca lea un XML a medias.
   - Orden: `ORDER BY id_artikulua`, como `ArtikuluaDAO.getGuztiak()` desde el commit `79b149d`.
   - Estructura exacta: `<artikuluak><artikulua><id/><izena/><deskribapena/><kategoria/><egoera/><sarreraData/><argazkia/></artikulua></artikuluak>`.
   - Validación con `XmlPatroiException` (se salta el artículo y se registra un aviso en el log):
     - `id`: `/^G-\d{3}-\d{2}$/`
     - `izena`: `/^[^\x00-\x1F]{1,200}$/u`
     - `sarreraData`: `YYYY-MM-DD` o vacío
     - `argazkia`: `.*\.(jpg|jpeg|png|gif|webp)` o vacío
   - Se regenera tras cada alta, edición, borrado y entrega, como en Java.
   - Importación (`XmlImportService`, copia de `XMLInportazioa.java`): `DOMDocument` con `LIBXML_NONET` y se rechaza cualquier `DOCTYPE` (Java ya lo hace con `disallow-doctype-decl`). Mapea `BILTEGIAN→aurkitua`, `ITZULITA→bueltatua` e `IRAUNGITA→iraungita`, solo para códigos que existen en la BD, y devuelve `{ eguneratuak, saltaturak, mezuak }`. El mensaje es el de Java: «XML: N eguneratu, M saltatuta.»
7. **Entregas** (`EmanaldiaService`):
   - Dos modos. **Pertsona:** `Jabea` por `nan`; busca o crea `HARTZAILEA` + `JABEA`. **Erakundea:** `Erakundea` por `ift`; busca o crea `HARTZAILEA` + `ERAKUNDEA`.
   - Firma **obligatoria** (`.pdf`, `.jpg`, `.jpeg`, `.png`). Se guarda en `partekatutako_datuak/sinadurak/sinadura_{milisegundos}.{ext}` y en la BD solo va el nombre. Mensaje si falta: «Sinadura fitxategia derrigorrezkoa da. Hautatu dokumentu bat.»
   - Prerrelleno desde `/erreklamazioak` (`?erreklamazio_id=X`; al terminar, la reclamación pasa a `ebatzita`) y desde `/admin/iraungitakoak` (`?iraungitakoa=G-XXX-XX&mota=pertsona|erakundea`; si es persona, con los datos del `Aurkitzailea`).
8. **CSV de auditoría** (`/admin/auditoria/csv`): separador `;`, UTF-8, cabecera `DATA;LANGILEA;EKINTZA;XEHETASUNAK`, cada campo entre comillas dobles y las comillas internas duplicadas. Nombre por defecto `auditoria.csv`.
9. **Backup SQL** (`BackupService`, copia de `BackupDAO.java`): recorre las 13 tablas en este orden: `ROLA`, `LANGILEA`, `KATEGORIA`, `KOKALEKUA`, `HARTZAILEA`, `JABEA`, `ERAKUNDEA`, `ARTIKULUA`, `AURKITZAILEA`, `ERREKLAMAZIOA`, `EMANALDIA`, `MUGIMENDUA`, `JAKINARAZPENA`. Va entre `SET FOREIGN_KEY_CHECKS=0;` y `=1;` y escapa los valores con `PDO::quote()`. Guarda `backup_yyyyMMdd_HHmm.sql` en `partekatutako_datuak/`, escribe `azken_kopia.txt` con `dd/MM/yyyy HH:mm` y ofrece la descarga.
10. **Logo:** `java-app/src/main/resources/bermeoko_udala_logotipoa.jpeg` y su versión blanca `bermeoko_udala_logotipoa_zuria.png` (para fondos azules), copiados a `public/img/`. Los iconos de la PWA salen del logo.

---

## 6. CSS piramidal (obligatorio)

> CSS nativo puro: sin Tailwind ni Bootstrap.

1. **Ficheros:**
   - `public/css/variables.css`: variables `:root` y reset mínimo. Paleta de Bermeo, la misma de `java-app/src/main/java/view/style.css`:
     - `--primary: #00365A` (azul de Bermeo, sacado del logo)
     - `--primary-dark: #002640` (hover)
     - `--primary-mid: #1D5C8A` (fila seleccionada)
     - `--primary-soft: #E3EDF5` (menú activo, etiquetas)
     - `--primary-faint: #F0F5FA` (hover de fila)
     - Neutros: `#F4F6F9` (fondo), `#FFFFFF`, `#E5E7EB` (bordes), `#111827` (texto), `#4B5563` (texto suave)
     - Estados: éxito `#DEF7EC` / `#03543F`, aviso `#FEF3C7` / `#92400E`, error `#FDE8E8` / `#9B1C1C`
   - `public/css/layout.css`: estructura (`body > aside`, `body > main`, cabecera, barra offline, menú en móvil).
   - `public/css/components.css`: tarjetas KPI, tablas, formularios, `<dialog>`, toasts y etiquetas con atributos `data-*`.
   - `public/css/pages/login.css`, `panela.css`, `inbentarioa.css`, `erreklamazioak.css`, `emanaldia.css`, `admin.css`.
2. **HTML5 semántico** con pocas clases e IDs: `aside`, `header`, `nav`, `main`, `section`, `article`, `form`, `fieldset`, `legend`, `table`, `dialog`, `dl`, `figure`, `footer`, y estados con atributos (`aria-current="page"`, `data-egoera="biltegian"`, `data-mota="arrakasta"`, `data-orria="panela"`).
3. **Solo combinadores hijo (`>`).** Prohibido el selector descendiente con espacio (`a b`).
4. **Sangría piramidal con tabulaciones reales:** padre 0, hijo 1, nieto 2, y así.
5. Las variables solo se declaran en `variables.css`.

```css
/* =========================================================================
 * BARRA LATERAL
 * ========================================================================= */
body > aside {
	width: 260px;
	background-color: var(--surface);
	border-right: 1px solid var(--border);
}

	body > aside > header {
		padding: 1.25rem;
		border-bottom: 1px solid var(--border);
	}

		body > aside > header > img {
			width: 180px;
		}

	body > aside > nav {
		display: flex;
		flex-direction: column;
		gap: 0.25rem;
	}

		body > aside > nav > a {
			display: flex;
			align-items: center;
			padding: 0.65rem 1rem;
			color: var(--text-muted);
		}

		body > aside > nav > a[aria-current="page"] {
			background-color: var(--primary-soft);
			color: var(--primary);
			font-weight: 700;
		}
```

Un test (`CssPiramidalTest`, sección 7.5) lo comprueba: ningún selector con espacio entre compuestos, la sangría de cada regla igual al número de `>` y ninguna variable fuera de `variables.css`.

---

## 7. Normas de código (las de noteplus, adaptadas)

Cada norma tiene un test que la vigila. Una norma sin test se va perdiendo.

### 7.1 Escritura

1. **Cero operadores con `?`** en PHP, Blade y JS: nada de `? :`, `?:`, `??`, `??=`, `?->` ni `?.`. Se usa `if / elseif / else` con llaves o `match`. Solo vale `?` en tipos anulables (`?int`), cadenas y regex.
2. `declare(strict_types=1);` en todo PHP propio. Tipos en parámetros, retornos y propiedades. PHPStan nivel 8 (Larastan) sin `@phpstan-ignore` ni baseline. Clases `final` (y `readonly` si no cambian) salvo que algo herede de ellas.
3. **Nombres en euskera**, como el Java: `Artikulua`, `ArtikuluaService::kodeaSortu()`, `ErreklamazioaMatchingService::bilatuBateragarriak()`.
   - En PHP y Blade, cada variable, parámetro y propiedad lleva el **prefijo de su tipo**: `$a` array, `$s` texto, `$i` entero, `$d` decimal, `$b` booleano, y PascalCase si es objeto, enum, `Collection` o función (`$Artikulua`, `$Request`, `$Artikuluak`).
   - Sin prefijo solo: `$i`, `$j`, `$k` de contador, `$this`, las de Blade (`$loop`, `$errors`, `$slot`, `$attributes`, `$message`) y las propiedades que Laravel lee por su nombre (`$table`, `$primaryKey`, `$keyType`, `$incrementing`, `$timestamps`, `$fillable`, `$casts`…).
   - Las columnas no cambian: `$Artikulua->a_izena`.
   - Segmentos de ruta en `snake_case` (`{artikulua}`), para que el enlace de modelos encaje.
   - El JS no lleva prefijo.
4. **Tamaño:** función de 50 líneas como mucho, fichero de 500 (CSS 800; `lang/` no cuenta), 6 niveles de sangría.
5. **Sin duplicados:** dos funciones con el mismo cuerpo fallan; se deja una y se llama.
6. **Nada muerto:** función, clase de CSS, clave de traducción o fichero que nadie usa, se borra.
7. **Comentarios** de 1 a 3 líneas, en euskera (como el Java), que dicen el porqué. Cada fichero abre con una o dos líneas de qué es.
8. **Errores:** nunca un `catch` vacío ni un `return null` que esconda un fallo. Al usuario, un mensaje traducido; al log, el detalle. Los `45000` de los triggers se traducen a un mensaje claro.

### 7.2 Capas

9. `app/Http/Controllers/App`: **solo páginas** (GET que pinta una vista) y formularios clásicos (POST que guarda y redirige). `app/Http/Controllers/Api`: **solo JSON** (offline). `Auth` (entrar y salir) aparte. Un controlador no tiene consultas ni lógica de negocio: recibe la petición validada, llama a un servicio y devuelve vista, Resource o redirección.
10. Validación en `FormRequest` (`app/Http/Requests/<Recurso>/`), con mensajes que son claves de traducción. Nada de `$Request->validate()` ni `Validator::make()` en el controlador.
11. El JSON lo da un `JsonResource` (`app/Http/Resources/`).
12. La lógica va en `app/Services/<Dominio>/`. Lo que escribe en más de una tabla, en `DB::transaction`.
13. Valores cerrados en `app/Enums/` (`EgoeraArtikulua`, `EgoeraErreklamazioa`, `RolaMota`), con `match` y como cast de Eloquent.
14. **MariaDB siempre**, también en los tests. Nunca SQLite. La base de tests `erronka_galduak_test` se crea con los mismos `db/init/*.sql`, cambiando el nombre de la base (los scripts llevan `erronka_galduak` escrito). Cada test va en `DatabaseTransactions`.
15. No hay migraciones de Laravel: el esquema manda en `db/init/` y no se toca.

### 7.3 Interfaz

16. CSS piramidal (sección 6).
17. Un único `public/index.php`. Cada vista con nombre propio y único (`inbentarioa-page.blade.php`, nunca `index.blade.php`).
18. Sin Node ni npm: JS vanilla en ES modules en `public/js/`. CSS antes que JS.
19. Sin datos falsos: si no hay dato, «—» (Java ya lo hace así).
20. Dos idiomas, `eu` y `es`, con las mismas claves. Los textos en euskera se copian de los FXML y de los `erakutsiToast(...)` de Java, sin reescribirlos.

### 7.4 Trabajo

21. Primero el plan, después el código: un cambio grande se explica y se aprueba antes.
22. PR de menos de 800 líneas sobre el `main` actual, con squash. El esqueleto que genera `composer create-project` no cuenta. Commits `Área: qué cambia` y, si hace falta, el porqué. A nombre de quien firma, sin `Co-Authored-By` ni firma de IA.
23. Cada decisión de arquitectura nueva (dependencia, patrón, cambio de norma) va en `dokumentazioa/Laravel/DECISIONES.md` con fecha, contexto, decisión y alternativas descartadas.
24. Antes de cada PR: `composer check` (Pint + PHPStan + PHPUnit sobre MariaDB). Los tests pasan porque el código funciona: nunca se saltan ni se amañan.

### 7.5 Tests de normas

Se copian de noteplus y se adaptan:
- `tests/Unit/CodeConventionsTest.php`
- `tests/Unit/Conventions/`: `TypePrefixTest`, `PhpStrictnessTest`, `LayersTest`, `SizeTest`, `DuplicatesTest`, `DeadCodeTest`, `EntryAndViewsTest`, `TranslationParityTest`

Adaptaciones:
- Paridad de 2 idiomas en vez de 7.
- Sin módulos.
- `CodeConventionsTest` sin la regla de flexbox.
- `CssTest` se sustituye por `CssPiramidalTest` (sección 6).

`composer.json` lleva el script `check` igual que noteplus:

```json
"check": [
    "@php vendor/bin/pint --test",
    "@php vendor/bin/phpstan analyse --memory-limit=1G --no-progress",
    "@php artisan test"
]
```

---

## 8. Modo offline (PWA + IndexedDB + cola)

```mermaid
sequenceDiagram
    participant U as Langilea (navegador)
    participant App as offline-sync.js
    participant IDB as IndexedDB
    participant SW as Service Worker
    participant API as Laravel /api/offline/*

    Note over U,API: Con conexión
    U->>App: Entra o navega
    App->>API: GET /api/offline/snapshot
    API-->>App: JSON (artikuluak, kategoriak, kokalekuak, erreklamazioak, mugimenduak)
    App->>IDB: Actualiza la copia local

    Note over U,API: Sin conexión
    U->>SW: Abre /inbentarioa o /erregistroa
    SW-->>U: Sirve HTML, CSS y JS desde la caché
    U->>App: Registra un artículo (con foto) o una entrega (con firma)
    App->>IDB: Guarda la operación y el fichero en sync_queue (pending)
    App->>IDB: Aplica el cambio en la copia local
    App-->>U: Toast «Offline moduan gordeta (sinkronizatzeko zain)»

    Note over U,API: Vuelve la conexión
    App->>API: POST /api/offline/sync (client_uuid + ficheros, en orden)
    API->>API: Idempotencia, Services en transacción, regenera el XML
    API-->>App: Resultado por client_uuid (synced / failed + código G-NNN-AA)
    App->>IDB: Borra lo sincronizado, enseña conflictos, refresca la copia
```

- `public/manifest.json`: nombre «Galdutakoak · Bermeoko Udala», `start_url: "/panela"`, `display: "standalone"`, `theme_color: "#00365A"`.
- `public/sw.js`: precarga los CSS, `js/offline-db.js`, `js/offline-sync.js`, el logo y los iconos. *Cache-first* para estáticos y *network-first con caché de respaldo* para las vistas.
- `public/js/offline-db.js`: base `galdutakoak_offline_v1` con los almacenes `snapshot` y `sync_queue` (`{ id, client_uuid, entity, action, payload, files: Blob[], created_at, status, error }`).
- `public/js/offline-sync.js`:
  - Detecta `online` / `offline`, refresca la copia al volver la red, intercepta los formularios sin conexión y sincroniza sola al reconectar. También hay un botón «Sinkronizatu orain».
  - Con `401` o `419` (sesión caducada) **no toca la cola** y pide volver a entrar.
  - Sin red desactiva lo que solo funciona online: backup SQL, importar XML y gestión de langileak.
- `app/Http/Controllers/Api/OfflineSyncController.php`:
  - `GET /api/offline/snapshot`: datos según el rol, con `JsonResource`.
  - `POST /api/offline/sync`: orden FIFO, idempotencia por `client_uuid` (guardada en la caché de fichero), los mismos `Services` que la web, conflictos por operación sin parar el lote, y el XML se regenera una sola vez al final.
- `http://localhost:8080` cuenta como contexto seguro. En otra IP o dominio hará falta HTTPS con un proxy inverso para que funcione el Service Worker.

---

## 9. Diferencias deliberadas con la app Java

Todo lo demás es 1:1. Estas diferencias están decididas y no son fallos:

| Java | Laravel | Porqué |
|---|---|---|
| Escritorio (`.exe`) o noVNC en `:6080` | Navegador en `:8080`, instalable como PWA | Es el objetivo de la migración. |
| Se puede entrar sin red (`BiltegiLokala` guarda los hashes en `store.dat`) | Sin red solo se trabaja si la sesión ya estaba abierta | Un navegador no puede comprobar una contraseña sin el servidor sin guardar los hashes en el aparato. |
| Sin red se pueden crear y editar langileak | Sin red, la gestión de langileak se desactiva | La contraseña nueva no debe quedarse en IndexedDB en claro. |
| El CSV se escribe en UTF-8 sin BOM | UTF-8 **con** BOM (`\xEF\xBB\xBF`) | Para que Excel lea bien los acentos al abrirlo. |
| `artikuluak.xml` se escribe directamente | Fichero temporal + `rename` | El portal nunca lee un XML a medias. Contenido idéntico. |

---

## 10. Fases y PR

Cada línea es una PR (menos de 800 líneas) que se cierra con `composer check` en verde. Antes de cada pantalla, se hace un inventario de su FXML y su controlador Java: campos, etiquetas, validaciones y mensajes. La PR copia ese inventario a su descripción y lo marca punto por punto.

| # | PR | Contenido | Referencia Java |
|---|---|---|---|
| 0 | Corrección previa | **Hecho (`cc61014`, `79b149d`):** código `MAX + 1`; Ikuslea solo lectura en inventario; un administrador no puede borrarse a sí mismo; artículos ordenados por código | `ArtikuluaDAO`, `BiltegiLokala`, `InbentarioController`, `LangileakController` |
| 1 | Docker y esqueleto | `laravel-app/Dockerfile` (`php:8.4-fpm-alpine` + `pdo_mysql`, `mbstring`, `xml`, `dom`, `fileinfo`, `gd`, `opcache`, `zip`, Composer 2), `docker/nginx/backoffice.conf` (`/irudiak` del volumen; `sinadurak/` bloqueado, solo por Laravel con sesión), `laravel-app` y `laravel-web` en `docker-compose.yml` **junto a** `java-app`, `.env` con `SESSION_DRIVER=file`, `CACHE_STORE=file`, `APP_LOCALE=eu` | — |
| 2 | Normas | Pint, Larastan nivel 8, `composer check`, tests de normas (7.5), BD `erronka_galduak_test` | — |
| 3 | Dominio | Enums, 13 modelos, `XmlPatroiException` | `model/*.java` |
| 4 | Entrar | Login con `Langilea` y BCrypt `$2a$`, Gates (4.4), `layouts/app` y `layouts/guest`, CSS base, logo | `LoginController`, `login.fxml`, `Sesio` |
| 5 | Panela | 4 KPI, últimos movimientos, categorías, `sp_iraungitakoak_kudeatu` | `PanelaController`, `EstadistikaDAO` |
| 6 | Inventario: ver | Lista, búsqueda, filtros, foto en `<dialog>` | `InbentarioController`, `IrudiaPopupController` |
| 7 | Inventario: editar | Editar, borrar, `XmlExportService` | `ArtikuluaEditatuController`, `XMLExportazioa` |
| 8 | XML: importar | `XmlImportService` (anti-XXE) | `XMLInportazioa` |
| 9 | Registro | `ArtikuluaService`, alta con foto y `Aurkitzailea`, aviso de coincidencia | `ErregistroaController` |
| 10 | Reclamaciones | Lista, alta, resolver, rechazar, reabrir, panel de coincidencias | `ErreklamazioakController`, `ErreklamazioaBerriController`, `Erreklamazioa` |
| 11 | Entregas | `EmanaldiaService`, Pertsona / Erakundea, firma, prerrelleno, `/sinadurak/{fitxategia}` | `EmanaldiaController`, `EmanaldiaDAO` |
| 12 | Galdu dabenak y backup | Historial, `BackupService` | `GalduDabenakController`, `BackupDAO` |
| 13 | Admin: panel y langileak | 4 KPI, estado de la BD, último backup; CRUD de langileak (nadie se borra a sí mismo: «Ezin duzu zeure burua ezabatu.») | `AdminPanelaController`, `LangileakController` |
| 14 | Admin: kategoriak y kokalekuak | CRUD con recuentos, `bha_da`, sin duplicados de kokalekua | `KategoriakController`, `KokalekuakController` |
| 15 | Admin: auditoría e iraungitakoak | Historial, CSV, caducados con enlace a `/emanaldia` | `AuditoriaController`, `IraungitakoakController` |
| 16 | PWA (I) | `manifest.json`, iconos, `sw.js`, snapshot | `BiltegiLokala` (copia local) |
| 17 | PWA (II) | `sync_queue`, `OfflineSyncController`, barra de estado | `BiltegiLokala` (cola) |
| 18 | Paridad | Checklist de la sección 11 entera, en verde | Toda la app |
| 19 | Cambio | Solo después de la evaluación de la erronka y con la PR 18 aprobada: quitar `java-app` de `docker-compose.yml`, actualizar `Abiarazte-gida.pdf`, el tríptico y `Sortu-ZIP.bat` (el back-office pasa a `:8080`) | — |

### Tests de comportamiento (PHPUnit, en `tests/Feature` y `tests/Unit`)

1. `AuthAndRolesTest`: login con `$2a$` y matriz 200/403 de los 3 roles.
2. `ArtikuluaFlowTest`: código `G-NNN-AA` (también tras borrar), +730 días, `AURKITZAILEA`, `MUGIMENDUA`, foto, trigger `trg_blokeatu_bueltatuak`.
3. `ErreklamazioaMatchingTest`: `bilatuBateragarriak` con Unicode, palabras de menos de 4 letras ignoradas, ciclo de estados.
4. `EmanaldiaFlowTest`: `Jabea` por NAN y `Erakundea` por IFT, firma obligatoria, triggers, cierre de la reclamación.
5. `XmlAndBackupTest`: `artikuluak.xml` contra el XSD, mismo contenido que el de Java para la misma BD, importación anti-XXE, CSV, backup SQL.
6. `OfflineSyncApiTest`: snapshot, lote con ficheros, idempotencia por `client_uuid`, conflictos.

---

## 11. Verificación y paridad

### Automática

```powershell
docker compose up -d --build
docker compose exec laravel-app composer check
docker compose exec laravel-app php -r '$d=new DOMDocument(); $d->load("/var/www/shared/partekatutako_datuak/artikuluak.xml"); var_dump($d->schemaValidate("/var/www/shared/xsd/artikuluak.xsd"));'
```

### Checklist de paridad (Java en `:6080` y Laravel en `:8080` abiertos a la vez)

1. Entrar con `admin`, `langile1` e `ikusle1` (contraseña `1234`): mismo menú y mismos botones que en Java para cada rol.
2. Registrar un artículo con foto y una descripción que coincida con una reclamación abierta (por ejemplo «Kartera»): aparece el aviso y el código es el siguiente libre.
3. Borrar un artículo y registrar otro: el código no se repite.
4. Abrir `http://localhost:8000/html/objektu-zerrenda.html`: aparece el artículo nuevo con su foto.
5. Resolver una reclamación, hacer la entrega con firma: el estado pasa a Itzulita, sale en la auditoría y en el CSV.
6. `/admin/iraungitakoak`: el enlace rellena `/emanaldia` (persona y entidad). Backup SQL desde `/admin`.
7. Mismos textos: cada etiqueta, botón y mensaje de Laravel está en el FXML o en un `erakutsiToast` de Java.
8. Offline: en DevTools, modo *Offline*, registrar un artículo con foto; volver a *Online*: se sincroniza, recibe su código y el XML se actualiza.
9. CSS: todas las hojas de `public/css/` pasan `CssPiramidalTest`.

---

## 12. Mapa de referencia en `java-app/`

- Navegación y roles: `controller/MainController.java`, `controller/AdminController.java`, `utils/Sesio.java`
- Estilos y paleta: `view/style.css` (cabecera con la paleta de Bermeo)
- Vistas (23 FXML): `view/*.fxml`
- Matching: `model/Erreklamazioa.java` (`bilatuBateragarriak`)
- XML: `utils/XMLExportazioa.java`, `utils/XMLInportazioa.java`
- Entregas: `dao/EmanaldiaDAO.java`, `controller/EmanaldiaController.java`
- Offline: `utils/BiltegiLokala.java`, `utils/ModoKudeatzailea.java`
- Backup: `dao/BackupDAO.java`, `controller/AdminPanelaController.java`
- Tests: `src/test/java/dao/` (`ArtikuluaDAOTest` reproduce el fallo del código repetido)

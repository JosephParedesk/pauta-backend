package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Fragmentos;
import co.pauta.consultas.domain.Articulo;
import co.pauta.consultas.domain.Coleccion;
import co.pauta.consultas.domain.Fragmento;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** Fragmentos en Postgres: pgvector para la búsqueda por significado y tsvector en español para la de palabras. */
public class JdbcFragmentos implements Fragmentos {

    private static final Pattern ART = Pattern.compile("(?iu)\\barts?\\.");
    private static final String COLUMNAS =
            "id, articulo_id, coleccion, laboral, norma, numero, titulo, nota, url, parte, texto, articulo_texto";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcFragmentos(JdbcTemplate jdbc, PlatformTransactionManager tx) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(tx);
    }

    @Override
    public Optional<String> huella() {
        return jdbc.queryForList("select huella from corpus", String.class).stream().findFirst();
    }

    @Override
    public void reemplazar(List<Fragmento> fs, List<float[]> vectores, String huella) {
        if (vectores != null && vectores.size() != fs.size()) {
            throw new IllegalArgumentException(vectores.size() + " vectores para " + fs.size() + " fragmentos");
        }
        tx.executeWithoutResult(estado -> {
            jdbc.update("delete from fragmentos");
            jdbc.batchUpdate("insert into fragmentos (" + COLUMNAS + ", embedding) values (?,?,?,?,?,?,?,?,?,?,?,?,?::vector)",
                    IntStream.range(0, fs.size()).boxed().toList(), 100, (ps, i) -> {
                        Fragmento f = fs.get(i);
                        Articulo a = f.articulo();
                        ps.setString(1, f.id());
                        ps.setString(2, a.id());
                        ps.setString(3, a.coleccion().name());
                        ps.setBoolean(4, a.laboral());
                        ps.setString(5, a.norma());
                        ps.setString(6, a.numero());
                        ps.setString(7, a.titulo());
                        ps.setString(8, a.nota());
                        ps.setString(9, a.url());
                        ps.setInt(10, f.parte());
                        ps.setString(11, f.texto());
                        ps.setString(12, a.texto());
                        ps.setString(13, vectores == null ? null : literal(vectores.get(i)));
                    });
            jdbc.update("delete from corpus");
            jdbc.update("insert into corpus (huella) values (?)", huella);
        });
    }

    @Override
    public List<String> porSignificado(float[] v, Coleccion c, int n) {
        return jdbc.queryForList("select id from fragmentos where embedding is not null and " + filtro(c)
                + " order by embedding <=> ?::vector limit ?", String.class, literal(v), n);
    }

    @Override
    public List<String> porPalabras(String pregunta, Coleccion c, int n) {
        String q = ART.matcher(pregunta).replaceAll("artículo");
        String y = jdbc.queryForObject("select plainto_tsquery('spanish', ?)::text", String.class, q);
        if (y == null || y.isBlank()) {
            return List.of();
        }
        return jdbc.queryForList("select id from fragmentos, to_tsquery('spanish', replace(?, '&', '|')) consulta"
                + " where busqueda @@ consulta and " + filtro(c)
                + " order by ts_rank(busqueda, consulta) desc, id limit ?", String.class, y, n);
    }

    @Override
    public List<Fragmento> cargar(List<String> ids) {
        Map<String, Fragmento> porId = new HashMap<>();
        jdbc.query("select " + COLUMNAS + " from fragmentos where id = any(?)",
                rs -> {
                    Fragmento f = fragmento(rs);
                    porId.put(f.id(), f);
                }, (Object) ids.toArray(String[]::new));
        List<Fragmento> r = new ArrayList<>();
        for (String id : ids) {
            if (porId.containsKey(id)) {
                r.add(porId.get(id));
            }
        }
        return r;
    }

    /** El alcance «Reglamento» incluye las normas laborales. */
    private static String filtro(Coleccion c) {
        return c == Coleccion.NORMAS ? "coleccion = 'NORMAS'" : "(coleccion = 'REGLAMENTO' or laboral)";
    }

    private static Fragmento fragmento(ResultSet rs) throws SQLException {
        Articulo a = new Articulo(rs.getString("articulo_id"), Coleccion.valueOf(rs.getString("coleccion")),
                rs.getString("norma"), rs.getString("numero"), rs.getString("titulo"), rs.getString("nota"),
                rs.getString("articulo_texto"), rs.getString("url"), rs.getBoolean("laboral"));
        return new Fragmento(rs.getString("id"), a, rs.getInt("parte"), rs.getString("texto"));
    }

    /** Formato de texto de pgvector: {@code [0.1,0.2,...]}. */
    private static String literal(float[] v) {
        StringBuilder s = new StringBuilder(v.length * 12).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                s.append(',');
            }
            s.append(v[i]);
        }
        return s.append(']').toString();
    }
}

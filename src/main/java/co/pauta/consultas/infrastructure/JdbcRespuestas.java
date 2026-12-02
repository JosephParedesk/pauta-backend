package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Respuestas;
import co.pauta.consultas.application.Respuestas.Respuesta;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Coleccion;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Trozos como jsonb ({@code [{"texto":"..."},{"fuente":2,"citado":"..."}]}) y fuentes como text[]. */
public class JdbcRespuestas implements Respuestas {

    private final ObjectMapper json = new ObjectMapper();
    private final JdbcTemplate jdbc;

    public JdbcRespuestas(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Respuesta> buscar(Coleccion c, String clave) {
        return jdbc.query("select fuentes, trozos::text from respuestas where coleccion = ? and clave = ?",
                (rs, i) -> new Respuesta(ids(rs.getArray(1)), leer(rs.getString(2))), c.name(), clave).stream().findFirst();
    }

    @Override
    public void guardar(Coleccion c, String clave, Respuesta r) {
        List<Map<String, Object>> filas = r.trozos().stream().map(t -> switch (t) {
            case Trozo.Texto x -> Map.<String, Object>of("texto", Objects.toString(x.texto(), ""));
            case Trozo.Cita x -> Map.<String, Object>of("fuente", x.fuente(), "citado", Objects.toString(x.citado(), ""));
        }).toList();
        try {
            jdbc.update("insert into respuestas (coleccion, clave, fuentes, trozos) values (?, ?, ?, ?::jsonb) "
                            + "on conflict (coleccion, clave) do update set fuentes = excluded.fuentes, trozos = excluded.trozos",
                    c.name(), clave, r.fuentes().toArray(String[]::new), json.writeValueAsString(filas));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> ids(Array a) throws SQLException {
        return List.of((String[]) a.getArray());
    }

    private List<Trozo> leer(String texto) {
        try {
            List<Trozo> trozos = new ArrayList<>();
            for (JsonNode n : json.readTree(texto)) {
                trozos.add(n.has("texto") ? new Trozo.Texto(n.get("texto").asText())
                        : new Trozo.Cita(n.get("fuente").asInt(), n.get("citado").asText()));
            }
            return trozos;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
